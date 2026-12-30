#!/usr/bin/env python3
"""
MotoLens — Deterministic Golden Case & ML Contract Manifest Exporter
Generates safe, synthetic, PII-free golden inputs in `ml-contract/golden/inputs/`,
runs `ml-contract/model.onnx` twice per input via ONNX Runtime CPU to verify
determinism and finiteness, writes `ml-contract/golden/cases.jsonl`, and writes
the verified `ml-contract/model_manifest.json`.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path
from typing import Any, Dict, List, Tuple

import cv2
import numpy as np
import onnxruntime as ort

REPO_ROOT = Path(__file__).resolve().parent.parent
CONTRACT_DIR = REPO_ROOT / "ml-contract"
GOLDEN_DIR = CONTRACT_DIR / "golden"
GOLDEN_INPUTS_DIR = GOLDEN_DIR / "inputs"
MODEL_PATH = CONTRACT_DIR / "model.onnx"
LABELS_PATH = CONTRACT_DIR / "labels.txt"
NORM_PATH = CONTRACT_DIR / "normalization.json"
MANIFEST_PATH = CONTRACT_DIR / "model_manifest.json"
GOLDEN_CASES_PATH = GOLDEN_DIR / "cases.jsonl"
METRICS_PATH = REPO_ROOT / "ml" / "evaluation" / "metrics.json"

GOLDEN_VERSION = "1.0.0"
ATOL = 0.0001
RTOL = 0.0001


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def load_labels(path: Path = LABELS_PATH) -> List[str]:
    return [line.strip() for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def load_normalization(path: Path = NORM_PATH) -> Dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def letterbox_preprocess(image_bgr: np.ndarray, norm: Dict[str, Any]) -> np.ndarray:
    """Applies exact MotoLens letterbox + RGB + 1/255 + NCHW float32 preprocessing."""
    target_w = int(norm["input_width"])
    target_h = int(norm["input_height"])
    pad_val = int(norm.get("letterbox_pad_value", 114))
    divisor = float(norm.get("rescale_divisor", 255.0))

    h, w = image_bgr.shape[:2]
    r = min(target_h / h, target_w / w)
    new_unpad = (int(round(w * r)), int(round(h * r)))
    dw = (target_w - new_unpad[0]) / 2.0
    dh = (target_h - new_unpad[1]) / 2.0

    resized = image_bgr
    if (w, h) != new_unpad:
        resized = cv2.resize(image_bgr, new_unpad, interpolation=cv2.INTER_LINEAR)

    top, bottom = int(round(dh - 0.1)), int(round(dh + 0.1))
    left, right = int(round(dw - 0.1)), int(round(dw + 0.1))
    bordered = cv2.copyMakeBorder(
        resized,
        top,
        bottom,
        left,
        right,
        cv2.BORDER_CONSTANT,
        value=(pad_val, pad_val, pad_val),
    )

    rgb = cv2.cvtColor(bordered, cv2.COLOR_BGR2RGB)
    arr = rgb.astype(np.float32) / np.float32(divisor)
    mean = np.array(norm.get("mean", [0.0, 0.0, 0.0]), dtype=np.float32)
    std = np.array(norm.get("std", [1.0, 1.0, 1.0]), dtype=np.float32)
    arr = (arr - mean) / std
    nchw = np.expand_dims(np.transpose(arr, (2, 0, 1)), axis=0).astype(np.float32)
    return nchw


def synthesize_fixture(seed_index: int) -> np.ndarray:
    """Deterministic, PII-free procedural 640x640 BGR panel image."""
    rng = np.random.default_rng(42)
    img = np.zeros((640, 640, 3), dtype=np.uint8)
    for i in range(seed_index + 1):
        img = np.full((640, 640, 3), int(rng.integers(30, 220)), dtype=np.uint8)
        grad = np.linspace(0, int(rng.integers(20, 120)), 640, dtype=np.uint8)
        img[:, :, i % 3] = np.clip(img[:, :, i % 3].astype(int) + grad[None, :], 0, 255).astype(np.uint8)
        mode = i % 3
        if mode == 0:
            for _ in range(int(rng.integers(3, 15))):
                p1 = (int(rng.integers(50, 590)), int(rng.integers(50, 590)))
                p2 = (p1[0] + int(rng.integers(-150, 150)), p1[1] + int(rng.integers(-60, 60)))
                col = (
                    int(rng.integers(200, 255)),
                    int(rng.integers(200, 255)),
                    int(rng.integers(200, 255)),
                )
                cv2.line(img, p1, p2, col, int(rng.integers(1, 4)))
        elif mode == 1:
            for _ in range(int(rng.integers(2, 8))):
                c = (int(rng.integers(100, 540)), int(rng.integers(100, 540)))
                ax = (int(rng.integers(30, 120)), int(rng.integers(20, 90)))
                cv2.ellipse(img, c, ax, float(rng.integers(0, 180)), 0, 360, (20, 20, 25), -1)
                cv2.ellipse(img, (c[0] + 10, c[1] + 10), (ax[0] // 2, ax[1] // 2), 0, 0, 360, (220, 220, 230), -1)
            img = cv2.GaussianBlur(img, (15, 15), 0)
        else:
            for _ in range(int(rng.integers(8, 25))):
                pts = rng.integers(50, 590, size=(4, 2), dtype=np.int32)
                col = tuple(int(v) for v in rng.integers(0, 255, size=3))
                cv2.fillPoly(img, [pts], col)
            cv2.rectangle(img, (100, 100), (540, 540), (15, 15, 15), 8)
    return img


def extract_class_scores(raw_output: np.ndarray, num_classes: int) -> np.ndarray:
    """Extracts peak per-class confidence vector (length == num_classes) from YOLOv8 output0 (1, 4+C, 8400)."""
    if raw_output.ndim != 3 or raw_output.shape[1] != 4 + num_classes:
        raise ValueError(f"Unexpected output shape {raw_output.shape} for {num_classes} classes")
    class_channel_scores = raw_output[0, 4 : 4 + num_classes, :]
    return class_channel_scores.max(axis=1).astype(np.float32)


def run_onnx_scores(
    session: ort.InferenceSession,
    input_tensor: np.ndarray,
    num_classes: int,
) -> Tuple[np.ndarray, np.ndarray]:
    input_name = session.get_inputs()[0].name
    raw = session.run(None, {input_name: input_tensor})[0]
    if not np.all(np.isfinite(raw)):
        raise ValueError("Model produced non-finite (NaN/Inf) output values")
    scores = extract_class_scores(raw, num_classes)
    return raw, scores


def build_golden_and_manifest() -> Dict[str, Any]:
    if not MODEL_PATH.is_file():
        raise FileNotFoundError(f"Missing contract model: {MODEL_PATH}")

    labels = load_labels()
    norm = load_normalization()
    num_classes = len(labels)

    GOLDEN_INPUTS_DIR.mkdir(parents=True, exist_ok=True)

    sess_opts = ort.SessionOptions()
    sess_opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
    session = ort.InferenceSession(str(MODEL_PATH), sess_opts, providers=["CPUExecutionProvider"])

    inp = session.get_inputs()[0]
    out = session.get_outputs()[0]
    if out.shape[1] - 4 != num_classes:
        raise ValueError(f"Classification head mismatch: output channels={out.shape[1]}, labels={num_classes}")

    # Deterministic seed discovery: collect 2 distinct synthetic fixtures per class (6 total)
    selected_by_class: Dict[int, List[Tuple[int, np.ndarray, np.ndarray]]] = {c: [] for c in range(num_classes)}
    for seed_idx in range(120):
        if all(len(v) >= 2 for v in selected_by_class.values()):
            break
        img = synthesize_fixture(seed_idx)
        tensor = letterbox_preprocess(img, norm)
        _, scores = run_onnx_scores(session, tensor, num_classes)
        pred_cls = int(np.argmax(scores))
        if len(selected_by_class[pred_cls]) < 2:
            selected_by_class[pred_cls].append((seed_idx, img, scores))

    for c in range(num_classes):
        if not selected_by_class[c]:
            raise RuntimeError(f"Could not find deterministic fixture predicting class {c} ({labels[c]})")

    cases: List[Dict[str, Any]] = []
    for class_idx in range(num_classes):
        label_name = labels[class_idx]
        for sub_idx, (seed_idx, img, _) in enumerate(selected_by_class[class_idx], start=1):
            case_id = f"golden_{label_name.lower()}_{sub_idx:02d}"
            rel_input = f"golden/inputs/{case_id}.png"
            abs_input = CONTRACT_DIR / rel_input
            cv2.imwrite(str(abs_input), img)

            # Reload from PNG on disk so expected_output matches exact decoded bytes
            reloaded = cv2.imread(str(abs_input))
            tensor = letterbox_preprocess(reloaded, norm)
            raw1, scores1 = run_onnx_scores(session, tensor, num_classes)
            raw2, scores2 = run_onnx_scores(session, tensor, num_classes)

            max_diff = float(np.max(np.abs(raw1 - raw2)))
            if max_diff != 0.0:
                raise RuntimeError(f"Non-deterministic output detected for {case_id}: max_diff={max_diff}")

            pred_idx = int(np.argmax(scores1))
            if pred_idx != class_idx:
                raise RuntimeError(f"Reloaded PNG prediction drift for {case_id}: got {pred_idx}, expected {class_idx}")

            rounded_scores = [round(float(v), 6) for v in scores1.tolist()]
            cases.append(
                {
                    "case_id": case_id,
                    "version": GOLDEN_VERSION,
                    "input_file": rel_input,
                    "input_sha256": sha256_file(abs_input),
                    "input_shape": [int(d) for d in tensor.shape],
                    "input_dtype": str(tensor.dtype),
                    "input_layout": norm["layout"],
                    "expected_class": class_idx,
                    "expected_label": label_name,
                    "expected_output": rounded_scores,
                    "output_semantics": "max_class_confidence_per_label",
                    "atol": ATOL,
                    "rtol": RTOL,
                    "deterministic_max_diff": 0.0,
                    "synthetic_seed_index": seed_idx,
                }
            )

    with GOLDEN_CASES_PATH.open("w", encoding="utf-8", newline="\n") as f:
        for row in cases:
            f.write(json.dumps(row, ensure_ascii=False) + "\n")

    # Load canonical training metrics from ML/evaluation/metrics.json
    metrics_data = json.loads(METRICS_PATH.read_text(encoding="utf-8"))
    baseline_exp = next(e for e in metrics_data["experiments"] if e["name"] == "Baseline")
    prod_exp = next(e for e in metrics_data["experiments"] if e.get("is_production_artifact"))
    prod_metrics = prod_exp["metrics"]
    baseline_map50 = round(float(baseline_exp["metrics"]["mAP50"]), 6)
    prod_map50 = round(float(prod_metrics["mAP50"]), 6)

    model_sha = sha256_file(MODEL_PATH)
    labels_sha = sha256_file(LABELS_PATH)
    norm_sha = sha256_file(NORM_PATH)
    golden_sha = sha256_file(GOLDEN_CASES_PATH)

    manifest = {
        "schema_version": "1.2.0",
        "model_id": "motolens-damage-yolov8n",
        "model_name": "model_damage",
        "model_version": "optimized_v2",
        "created_at": "2026-11-16T00:00:00Z",
        "task": "object_detection_and_damage_classification",
        "modality": "image",
        "model_file": "model.onnx",
        "model_sha256": model_sha,
        "model_size_bytes": MODEL_PATH.stat().st_size,
        "labels_file": "labels.txt",
        "labels_sha256": labels_sha,
        "labels_model_sha256": model_sha,
        "num_classes": num_classes,
        "class_names": labels,
        "normalization_file": "normalization.json",
        "normalization_sha256": norm_sha,
        "export": {
            "export_format": "onnx",
            "export_pipeline": "ultralytics_yolov8n_pt_to_onnx_opset18_simplified",
            "framework": "Ultralytics YOLOv8n",
            "opset_version": 18,
            "runtime": "onnxruntime",
            "runtime_version": ort.__version__,
            "quantization": "fp32",
            "download_required": False,
        },
        "inputs": [
            {
                "name": inp.name,
                "index": 0,
                "dtype": "float32",
                "onnx_type": inp.type,
                "shape": [int(d) for d in inp.shape],
                "layout": norm["layout"],
            }
        ],
        "outputs": [
            {
                "name": out.name,
                "index": 0,
                "dtype": "float32",
                "onnx_type": out.type,
                "shape": [int(d) for d in out.shape],
                "classification_head_channels": num_classes,
                "bbox_channels": 4,
                "semantics": "yolov8_anchor_boxes_and_class_scores",
                "postprocessing": {
                    "box_format": "cxcywh_letterbox_pixels",
                    "class_score_channels": [4, 5, 6],
                    "class_score_aggregation": "max_over_anchors_per_class",
                    "confidence_threshold": 0.35,
                    "nms_iou_threshold": 0.45,
                },
            }
        ],
        "normalization": norm,
        "preprocessing": norm,
        "abstain": {
            "abstain_threshold": 0.35,
            "abstain_label": "NO_DAMAGE_OR_ABSTAIN",
            "nms_iou_threshold": 0.45,
            "coverage_profile_min": 0.50,
            "abstain_rate_profile_max": 0.50,
            "selective_risk_profile_max": 0.25,
        },
        "metrics": {
            "dataset_source": metrics_data["dataset"]["source"],
            "test_split_size": int(metrics_data["dataset"]["splits"]["test"]),
            "mAP50": prod_map50,
            "mAP50_95": round(float(prod_metrics["mAP50_95"]), 6),
            "precision": round(float(prod_metrics["precision"]), 6),
            "recall": round(float(prod_metrics["recall"]), 6),
            "f1_score": round(float(prod_metrics["f1_score"]), 6),
            "baseline_name": "Baseline (YOLOv8n 3-epoch SGD)",
            "baseline_mAP50": baseline_map50,
            "delta_mAP50_vs_baseline": round(prod_map50 - baseline_map50, 6),
            "beats_baseline": prod_map50 > baseline_map50,
        },
        "golden": {
            "cases_file": "golden/cases.jsonl",
            "cases_sha256": golden_sha,
            "version": GOLDEN_VERSION,
            "atol": ATOL,
            "rtol": RTOL,
            "baseline_backend": "onnxruntime_cpu",
            "num_cases": len(cases),
            "classes_covered": labels,
            "deterministic_verified": True,
        },
    }

    MANIFEST_PATH.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return manifest


if __name__ == "__main__":
    result = build_golden_and_manifest()
    print(f"Exported {result['golden']['num_cases']} golden cases to {GOLDEN_CASES_PATH}")
    print(f"Manifest written to {MANIFEST_PATH} (model_sha256={result['model_sha256']})")
