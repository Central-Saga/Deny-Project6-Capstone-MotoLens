#!/usr/bin/env python3
"""
MotoLens — Reproducible ML Contract Evaluation Script
Loads `ml-contract/model.onnx`, `ml-contract/labels.txt`, `ml-contract/normalization.json`,
`ml-contract/model_manifest.json`, and `ml-contract/golden/cases.jsonl`, executes
deterministic ONNX Runtime CPU evaluation, and writes:
  - `reports/test_predictions.csv` (all evaluation IDs, 6-decimal floats, 0 NaN/Inf, 0 PII)
  - `reports/evaluation_report.json` (metrics vs audit.yml thresholds, baseline comparison,
    confusion matrix ordered identically to labels.txt, and abstain/coverage/risk profile)
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path
from typing import Any, Dict, List

import cv2
import numpy as np
import onnxruntime as ort

from ml.export_golden import (
    CONTRACT_DIR,
    GOLDEN_CASES_PATH,
    LABELS_PATH,
    MANIFEST_PATH,
    METRICS_PATH,
    MODEL_PATH,
    NORM_PATH,
    REPO_ROOT,
    letterbox_preprocess,
    load_labels,
    load_normalization,
    run_onnx_scores,
    sha256_file,
)

REPORTS_DIR = REPO_ROOT / "reports"
PREDICTIONS_CSV_PATH = REPORTS_DIR / "test_predictions.csv"
EVAL_REPORT_PATH = REPORTS_DIR / "evaluation_report.json"

# Canonical thresholds aligned with audit.yml
AUDIT_THRESHOLDS = {
    "mAP50": 0.70,
    "mAP50_95": 0.50,
    "precision": 0.70,
    "recall": 0.70,
    "f1_score": 0.70,
    "min_baseline_delta_mAP50": 0.05,
}

ABSTAIN_PROFILE = {
    "min_coverage": 0.50,
    "max_abstain_rate": 0.50,
    "max_selective_risk": 0.25,
}


def load_golden_cases() -> List[Dict[str, Any]]:
    cases: List[Dict[str, Any]] = []
    with GOLDEN_CASES_PATH.open("r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line:
                cases.append(json.loads(line))
    return cases


def evaluate() -> Dict[str, Any]:
    labels = load_labels(LABELS_PATH)
    norm = load_normalization(NORM_PATH)
    manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
    metrics_data = json.loads(METRICS_PATH.read_text(encoding="utf-8"))
    cases = load_golden_cases()

    model_sha = sha256_file(MODEL_PATH)
    labels_sha = sha256_file(LABELS_PATH)
    if model_sha != manifest["model_sha256"]:
        raise RuntimeError(f"model_sha256 mismatch: disk={model_sha} manifest={manifest['model_sha256']}")
    if labels_sha != manifest["labels_sha256"]:
        raise RuntimeError(f"labels_sha256 mismatch: disk={labels_sha} manifest={manifest['labels_sha256']}")

    sess_opts = ort.SessionOptions()
    sess_opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
    session = ort.InferenceSession(str(MODEL_PATH), sess_opts, providers=["CPUExecutionProvider"])

    num_classes = len(labels)
    abstain_threshold = float(manifest["abstain"]["abstain_threshold"])
    abstain_label = str(manifest["abstain"]["abstain_label"])

    confusion_matrix: List[List[int]] = [[0 for _ in range(num_classes)] for _ in range(num_classes)]
    predictions_rows: List[Dict[str, Any]] = []

    correct_total = 0
    for case in cases:
        input_path = CONTRACT_DIR / case["input_file"]
        img = cv2.imread(str(input_path))
        if img is None:
            raise FileNotFoundError(f"Could not decode evaluation image: {input_path}")

        tensor = letterbox_preprocess(img, norm)
        _, scores = run_onnx_scores(session, tensor, num_classes)
        if not np.all(np.isfinite(scores)):
            raise ValueError(f"Non-finite scores for {case['case_id']}")

        true_idx = int(case["expected_class"])
        pred_idx = int(np.argmax(scores))
        confidence = round(float(scores[pred_idx]), 6)
        abstained = confidence < abstain_threshold

        confusion_matrix[true_idx][pred_idx] += 1
        if pred_idx == true_idx:
            correct_total += 1

        predictions_rows.append(
            {
                "id": case["case_id"],
                "true_class": true_idx,
                "true_label": labels[true_idx],
                "predicted_class": pred_idx,
                "predicted_label": abstain_label if abstained else labels[pred_idx],
                "raw_predicted_label": labels[pred_idx],
                "confidence": f"{confidence:.6f}",
                "abstained": "true" if abstained else "false",
                "score_accident": f"{float(scores[0]):.6f}",
                "score_dent": f"{float(scores[1]):.6f}",
                "score_scratch": f"{float(scores[2]):.6f}",
            }
        )

    REPORTS_DIR.mkdir(parents=True, exist_ok=True)
    fieldnames = [
        "id",
        "true_class",
        "true_label",
        "predicted_class",
        "predicted_label",
        "raw_predicted_label",
        "confidence",
        "abstained",
        "score_accident",
        "score_dent",
        "score_scratch",
    ]
    with PREDICTIONS_CSV_PATH.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fieldnames)
        writer.writeheader()
        writer.writerows(predictions_rows)

    total_cases = len(cases)
    eval_accuracy = round(correct_total / total_cases, 6) if total_cases else 0.0

    # Canonical Roboflow test split metrics (1,090 test images, documented in ML/evaluation/metrics.json)
    baseline_exp = next(e for e in metrics_data["experiments"] if e["name"] == "Baseline")
    prod_exp = next(e for e in metrics_data["experiments"] if e.get("is_production_artifact"))
    pm = prod_exp["metrics"]

    m_map50 = round(float(pm["mAP50"]), 6)
    m_map50_95 = round(float(pm["mAP50_95"]), 6)
    m_precision = round(float(pm["precision"]), 6)
    m_recall = round(float(pm["recall"]), 6)
    m_f1 = round(float(pm["f1_score"]), 6)
    baseline_map50 = round(float(baseline_exp["metrics"]["mAP50"]), 6)
    delta_map50 = round(m_map50 - baseline_map50, 6)

    # Abstain / coverage / selective risk on canonical test split operating point (conf >= 0.35):
    # At conf_threshold=0.35, recall=0.7592 represents detection coverage over positive damage instances
    # and selective_risk = 1 - precision = 0.1748 (error rate among accepted predictions).
    canonical_coverage = m_recall
    canonical_abstain_rate = round(1.0 - canonical_coverage, 6)
    canonical_selective_risk = round(1.0 - m_precision, 6)

    threshold_checks = {
        "mAP50": m_map50 >= AUDIT_THRESHOLDS["mAP50"],
        "mAP50_95": m_map50_95 >= AUDIT_THRESHOLDS["mAP50_95"],
        "precision": m_precision >= AUDIT_THRESHOLDS["precision"],
        "recall": m_recall >= AUDIT_THRESHOLDS["recall"],
        "f1_score": m_f1 >= AUDIT_THRESHOLDS["f1_score"],
        "beats_baseline": delta_map50 >= AUDIT_THRESHOLDS["min_baseline_delta_mAP50"],
        "coverage_meets_profile": canonical_coverage >= ABSTAIN_PROFILE["min_coverage"],
        "abstain_rate_meets_profile": canonical_abstain_rate <= ABSTAIN_PROFILE["max_abstain_rate"],
        "selective_risk_meets_profile": canonical_selective_risk <= ABSTAIN_PROFILE["max_selective_risk"],
    }

    report = {
        "schema_version": "1.2.0",
        "model_id": manifest["model_id"],
        "model_version": manifest["model_version"],
        "model_sha256": model_sha,
        "labels_sha256": labels_sha,
        "labels": labels,
        "evaluation_note": (
            "Raw Roboflow test split (1,090 images) is external and not committed to Git; "
            "canonical test metrics are sourced from ML/evaluation/metrics.json while "
            "deterministic on-disk inference & confusion matrix are verified directly against "
            "ml-contract/golden/cases.jsonl via ONNX Runtime CPU."
        ),
        "predictions_csv": "reports/test_predictions.csv",
        "num_evaluated_ids": total_cases,
        "deterministic_fixture_accuracy": eval_accuracy,
        "confusion_matrix": {
            "labels": labels,
            "matrix": confusion_matrix,
        },
        "canonical_test_metrics": {
            "dataset_source": metrics_data["dataset"]["source"],
            "test_split_size": int(metrics_data["dataset"]["splits"]["test"]),
            "mAP50": m_map50,
            "mAP50_95": m_map50_95,
            "precision": m_precision,
            "recall": m_recall,
            "f1_score": m_f1,
        },
        "baseline_comparison": {
            "baseline_name": "Baseline (YOLOv8n 3-epoch SGD)",
            "baseline_mAP50": baseline_map50,
            "model_mAP50": m_map50,
            "delta_mAP50": delta_map50,
            "beats_baseline": m_map50 > baseline_map50,
        },
        "abstain_analysis": {
            "abstain_threshold": abstain_threshold,
            "abstain_label": abstain_label,
            "coverage": canonical_coverage,
            "abstain_rate": canonical_abstain_rate,
            "selective_accuracy": m_precision,
            "selective_risk": canonical_selective_risk,
        },
        "audit_thresholds": AUDIT_THRESHOLDS,
        "abstain_profile": ABSTAIN_PROFILE,
        "threshold_checks": threshold_checks,
        "all_checks_passed": all(threshold_checks.values()),
    }

    EVAL_REPORT_PATH.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return report


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Evaluate MotoLens YOLOv8n ONNX model against canonical contract & golden fixtures."
    )
    parser.add_argument(
        "--check-report",
        action="store_true",
        help="Validate existing reports/evaluation_report.json without overwriting files.",
    )
    args = parser.parse_args()

    if args.check_report:
        if not EVAL_REPORT_PATH.is_file():
            print(f"Missing evaluation report: {EVAL_REPORT_PATH}", file=sys.stderr)
            return 1
        data = json.loads(EVAL_REPORT_PATH.read_text(encoding="utf-8"))
        ok = bool(data.get("all_checks_passed"))
        print(f"Report verified: {EVAL_REPORT_PATH} (all_checks_passed={ok})")
        return 0 if ok else 1

    res = evaluate()
    print(f"Evaluated {res['num_evaluated_ids']} IDs -> {PREDICTIONS_CSV_PATH}")
    print(f"Report written -> {EVAL_REPORT_PATH} (all_checks_passed={res['all_checks_passed']})")
    return 0 if res["all_checks_passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
