"""
MotoLens — ML Contract Verification Test Suite (Issue #15 — 31 [USE] Indicators)
Verifies ml-contract/, ONNX Runtime signature & determinism, golden parity,
evaluation pipeline (ML.evaluate), PII cleanliness, and Android assets/APK SHA-256 parity.
"""

from __future__ import annotations

import csv
import hashlib
import json
import re
import subprocess
import sys
import unittest
import zipfile
from pathlib import Path

import cv2
import numpy as np
import onnxruntime as ort

from ML.export_golden import (
    CONTRACT_DIR,
    GOLDEN_CASES_PATH,
    LABELS_PATH,
    MANIFEST_PATH,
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
ANDROID_ASSETS_DIR = REPO_ROOT / "Android-App" / "app" / "src" / "main" / "assets"
ANDROID_DEBUG_APK = (
    REPO_ROOT / "Android-App" / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
)

EMAIL_RE = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
PHONE_RE = re.compile(r"(?:\+62|08)\d{8,12}")
SIXTEEN_DIGIT_RE = re.compile(r"\b\d{16}\b")


class TestMlContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
        cls.labels = load_labels(LABELS_PATH)
        cls.norm = load_normalization(NORM_PATH)
        cls.cases = [
            json.loads(line)
            for line in GOLDEN_CASES_PATH.read_text(encoding="utf-8").splitlines()
            if line.strip()
        ]
        sess_opts = ort.SessionOptions()
        sess_opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
        cls.session = ort.InferenceSession(
            str(MODEL_PATH), sess_opts, providers=["CPUExecutionProvider"]
        )

    def test_01_contract_files_and_sha256_integrity(self) -> None:
        for required in [MODEL_PATH, LABELS_PATH, NORM_PATH, MANIFEST_PATH, GOLDEN_CASES_PATH]:
            self.assertTrue(required.is_file(), f"Missing contract file: {required}")

        # UTF-8 without BOM & LF line endings for labels.txt
        raw_labels = LABELS_PATH.read_bytes()
        self.assertFalse(raw_labels.startswith(b"\xef\xbb\xbf"), "labels.txt must not have UTF-8 BOM")
        self.assertNotIn(b"\r\n", raw_labels, "labels.txt must use LF endings")

        model_sha = sha256_file(MODEL_PATH)
        labels_sha = sha256_file(LABELS_PATH)
        norm_sha = sha256_file(NORM_PATH)

        self.assertEqual(model_sha, self.manifest["model_sha256"])
        self.assertEqual(model_sha, self.manifest["labels_model_sha256"])
        self.assertEqual(labels_sha, self.manifest["labels_sha256"])
        self.assertEqual(norm_sha, self.manifest["normalization_sha256"])
        self.assertEqual(MODEL_PATH.stat().st_size, self.manifest["model_size_bytes"])
        self.assertFalse(self.manifest["export"]["download_required"])

    def test_02_onnx_runtime_signature_and_preprocessing_match_manifest(self) -> None:
        inp = self.session.get_inputs()[0]
        out = self.session.get_outputs()[0]

        manifest_in = self.manifest["inputs"][0]
        manifest_out = self.manifest["outputs"][0]

        self.assertEqual(inp.name, manifest_in["name"])
        self.assertEqual([int(d) for d in inp.shape], manifest_in["shape"])
        self.assertEqual("float32", manifest_in["dtype"])
        self.assertEqual("NCHW", manifest_in["layout"])

        self.assertEqual(out.name, manifest_out["name"])
        self.assertEqual([int(d) for d in out.shape], manifest_out["shape"])
        self.assertEqual("float32", manifest_out["dtype"])
        self.assertTrue(bool(manifest_out["semantics"]))
        self.assertEqual(out.shape[1] - 4, len(self.labels))
        self.assertEqual(self.manifest["num_classes"], len(self.labels))

        # IMG-02.01 / IMG-02.02 / IMG-02.03 normalization parameters
        for key in ("input_width", "input_height", "resize_mode", "color_space", "channels", "layout"):
            self.assertIn(key, self.norm)
            self.assertIn(key, self.manifest["normalization"])
        for num_key in ("mean", "std", "scale", "pixel_range"):
            self.assertIn(num_key, self.norm)
            self.assertIn(num_key, self.manifest["normalization"])

    def test_03_golden_cases_deterministic_finite_non_constant_and_all_classes_covered(self) -> None:
        self.assertGreaterEqual(len(self.cases), len(self.labels))
        atol = float(self.manifest["golden"]["atol"])
        rtol = float(self.manifest["golden"]["rtol"])

        predicted_classes = []
        per_class_correct = {i: 0 for i in range(len(self.labels))}

        for case in self.cases:
            input_path = CONTRACT_DIR / case["input_file"]
            self.assertTrue(input_path.is_file(), f"Missing golden input: {input_path}")
            self.assertEqual(sha256_file(input_path), case["input_sha256"])

            img = cv2.imread(str(input_path))
            self.assertIsNotNone(img)
            tensor = letterbox_preprocess(img, self.norm)

            self.assertEqual([int(d) for d in tensor.shape], case["input_shape"])
            self.assertEqual(str(tensor.dtype), case["input_dtype"])
            self.assertEqual(self.norm["layout"], case["input_layout"])

            raw1, scores1 = run_onnx_scores(self.session, tensor, len(self.labels))
            raw2, scores2 = run_onnx_scores(self.session, tensor, len(self.labels))

            # Determinism & finiteness
            self.assertTrue(np.all(np.isfinite(raw1)))
            self.assertEqual(float(np.max(np.abs(raw1 - raw2))), 0.0)

            expected = np.array(case["expected_output"], dtype=np.float32)
            self.assertTrue(np.all(np.isfinite(expected)))
            self.assertTrue(
                np.allclose(scores1, expected, rtol=rtol, atol=atol),
                f"Golden parity failed for {case['case_id']}: actual={scores1.tolist()} expected={expected.tolist()}",
            )

            pred_cls = int(np.argmax(scores1))
            exp_cls = int(case["expected_class"])
            predicted_classes.append(pred_cls)
            if pred_cls == exp_cls:
                per_class_correct[exp_cls] += 1

        # All classes represented and at least 1 case per class produces argmax == class
        for cls_idx, label in enumerate(self.labels):
            self.assertGreaterEqual(
                per_class_correct[cls_idx],
                1,
                f"Class {cls_idx} ({label}) has no golden case predicting argmax == {cls_idx}",
            )

        # Output is non-constant across cases
        self.assertGreater(len(set(predicted_classes)), 1, "Predictions must not be constant")
        self.assertEqual(len(set(predicted_classes)), len(self.labels))

    def test_04_evaluate_script_exits_zero_and_generates_valid_reports(self) -> None:
        proc = subprocess.run(
            [sys.executable, "-m", "ML.evaluate"],
            cwd=str(REPO_ROOT),
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(proc.returncode, 0, f"ML.evaluate failed: {proc.stderr}\n{proc.stdout}")
        self.assertTrue(PREDICTIONS_CSV_PATH.is_file())
        self.assertTrue(EVAL_REPORT_PATH.is_file())

        report = json.loads(EVAL_REPORT_PATH.read_text(encoding="utf-8"))
        self.assertEqual(report["model_sha256"], self.manifest["model_sha256"])
        self.assertEqual(report["labels_sha256"], self.manifest["labels_sha256"])
        self.assertEqual(report["labels"], self.labels)
        self.assertTrue(report["all_checks_passed"])
        self.assertTrue(report["baseline_comparison"]["beats_baseline"])

        # Confusion matrix matches labels.txt order & dimensions (C x C)
        cm = report["confusion_matrix"]
        self.assertEqual(cm["labels"], self.labels)
        self.assertEqual(len(cm["matrix"]), len(self.labels))
        for row in cm["matrix"]:
            self.assertEqual(len(row), len(self.labels))

        # CSV predictions cover every evaluation ID with finite floats
        with PREDICTIONS_CSV_PATH.open("r", encoding="utf-8") as f:
            rows = list(csv.DictReader(f))
        expected_ids = {c["case_id"] for c in self.cases}
        actual_ids = {r["id"] for r in rows}
        self.assertEqual(actual_ids, expected_ids)
        for row in rows:
            for col in ("confidence", "score_accident", "score_dent", "score_scratch"):
                val = float(row[col])
                self.assertTrue(np.isfinite(val), f"Non-finite CSV value in {col}: {row[col]}")

    def test_05_zero_pii_in_contract_and_reports(self) -> None:
        text_files = [
            LABELS_PATH,
            NORM_PATH,
            MANIFEST_PATH,
            GOLDEN_CASES_PATH,
            PREDICTIONS_CSV_PATH,
            EVAL_REPORT_PATH,
        ]
        for path in text_files:
            content = path.read_text(encoding="utf-8")
            self.assertIsNone(EMAIL_RE.search(content), f"Email PII pattern found in {path}")
            self.assertIsNone(PHONE_RE.search(content), f"Phone PII pattern found in {path}")
            self.assertIsNone(SIXTEEN_DIGIT_RE.search(content), f"16-digit pattern found in {path}")

    def test_06_android_assets_and_apk_sha256_parity(self) -> None:
        synced_names = ["model.onnx", "labels.txt", "normalization.json", "model_manifest.json"]
        if ANDROID_ASSETS_DIR.is_dir():
            for name in synced_names:
                asset_path = ANDROID_ASSETS_DIR / name
                self.assertTrue(asset_path.is_file(), f"Missing synced Android asset: {asset_path}")
                self.assertEqual(
                    sha256_file(asset_path),
                    sha256_file(CONTRACT_DIR / name),
                    f"SHA-256 mismatch between ml-contract/{name} and Android assets/{name}",
                )

        if ANDROID_DEBUG_APK.is_file():
            with zipfile.ZipFile(ANDROID_DEBUG_APK, "r") as zf:
                for name in synced_names:
                    entry = f"assets/{name}"
                    self.assertIn(entry, zf.namelist(), f"Missing {entry} in app-debug.apk")
                    apk_sha = hashlib.sha256(zf.read(entry)).hexdigest()
                    self.assertEqual(
                        apk_sha,
                        sha256_file(CONTRACT_DIR / name),
                        f"SHA-256 mismatch between ml-contract/{name} and APK {entry}",
                    )


if __name__ == "__main__":
    unittest.main()
