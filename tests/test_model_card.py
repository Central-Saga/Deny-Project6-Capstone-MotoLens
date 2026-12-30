"""
MotoLens — Model Card Automated Guardrail Suite (Issue #16 — 18 [USE] Indicators)
Verifies ML/model_card.json for completeness, zero placeholders, 18/18 indicator coverage,
strict parity with ml-contract/ & reports/evaluation_report.json, zero PII, and builder sync.
"""

from __future__ import annotations

import json
import math
import re
import subprocess
import sys
import unittest
from pathlib import Path
from typing import Any, List, Tuple

from ML.build_model_card import EVAL_REPORT_PATH, MODEL_CARD_PATH, inspect_onnx_parameter_count
from ML.export_golden import (
    LABELS_PATH,
    MANIFEST_PATH,
    MODEL_PATH,
    NORM_PATH,
    REPO_ROOT,
    load_labels,
    load_normalization,
)

PLACEHOLDER_PATTERNS = [
    re.compile(r"\bTODO\b", re.IGNORECASE),
    re.compile(r"\bTBD\b", re.IGNORECASE),
    re.compile(r"\bFIXME\b", re.IGNORECASE),
    re.compile(r"\bplaceholder\b", re.IGNORECASE),
    re.compile(r"<isi>", re.IGNORECASE),
    re.compile(r"\bN/A\b", re.IGNORECASE),
]

EMAIL_RE = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
PHONE_RE = re.compile(r"(?:\+62|08)\d{8,12}")
SIXTEEN_DIGIT_RE = re.compile(r"(?<![0-9a-fA-F])\d{16}(?![0-9a-fA-F])")
PERSONAL_PATH_RE = re.compile(r"(?:[A-Za-z]:\\Users\\|/Users/|/home/[a-zA-Z0-9._-]+/)")


def _walk_values(node: Any, path: str = "$") -> List[Tuple[str, Any]]:
    items: List[Tuple[str, Any]] = []
    if isinstance(node, dict):
        if len(node) == 0:
            items.append((path, node))
        for k, v in node.items():
            items.extend(_walk_values(v, f"{path}.{k}"))
    elif isinstance(node, list):
        if len(node) == 0:
            items.append((path, node))
        for idx, v in enumerate(node):
            items.extend(_walk_values(v, f"{path}[{idx}]"))
    else:
        items.append((path, node))
    return items


class TestModelCard(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.raw_bytes = MODEL_CARD_PATH.read_bytes()
        cls.raw_text = cls.raw_bytes.decode("utf-8")
        cls.card = json.loads(cls.raw_text)
        cls.manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
        cls.labels = load_labels(LABELS_PATH)
        cls.norm = load_normalization(NORM_PATH)
        cls.eval_report = json.loads(EVAL_REPORT_PATH.read_text(encoding="utf-8"))

    def test_01_model_card_json_exists_valid_and_has_no_placeholders(self) -> None:
        self.assertTrue(MODEL_CARD_PATH.is_file(), f"Missing {MODEL_CARD_PATH}")
        self.assertFalse(self.raw_bytes.startswith(b"\xef\xbb\xbf"), "model_card.json must not have UTF-8 BOM")
        self.assertNotIn(b"\r\n", self.raw_bytes, "model_card.json must use LF endings")
        self.assertTrue(self.raw_text.endswith("\n"), "model_card.json must end with trailing newline")

        for path, val in _walk_values(self.card):
            self.assertIsNotNone(val, f"Null value found at {path}")
            if isinstance(val, (dict, list)):
                self.fail(f"Empty container found at {path}")
            if isinstance(val, float):
                self.assertTrue(math.isfinite(val), f"Non-finite float at {path}: {val}")
            if isinstance(val, str):
                self.assertTrue(val.strip() != "", f"Empty string found at {path}")
                for pat in PLACEHOLDER_PATTERNS:
                    self.assertIsNone(
                        pat.search(val),
                        f"Placeholder '{pat.pattern}' found at {path}: {val!r}",
                    )

    def test_02_model_card_covers_all_18_audit_indicators(self) -> None:
        # ML-01.01: users, supported decisions, input, output
        intended = self.card["intended_use"]
        self.assertGreaterEqual(len(intended["users"]), 1)
        self.assertGreaterEqual(len(intended["supported_decisions"]), 1)
        self.assertTrue(bool(intended["input_description"]))
        self.assertTrue(bool(intended["output_description"]))

        # ML-01.02 & ML-01.03: explicit label IDs 0..C-1, definitions, critical errors with priorities
        taxonomy = self.card["label_taxonomy"]
        self.assertEqual([t["id"] for t in taxonomy], list(range(len(self.labels))))
        self.assertEqual([t["name"] for t in taxonomy], self.labels)
        for item in taxonomy:
            self.assertTrue(bool(item["definition"]))
            self.assertGreaterEqual(len(item["critical_errors"]), 1)
            for err in item["critical_errors"]:
                self.assertIn("error_type", err)
                self.assertIn("priority", err)
                self.assertIn("impact", err)

        # ML-01.04: concrete out-of-scope inputs & handling
        self.assertGreaterEqual(len(intended["out_of_scope_inputs"]), 2)
        for oos in intended["out_of_scope_inputs"]:
            self.assertTrue(bool(oos["example"]))
            self.assertTrue(bool(oos["handling"]))

        # ML-01.05 & ML-01.06: pre-test primary metric/thresholds & same-split baseline
        m_and_t = self.card["metrics_and_thresholds"]
        self.assertEqual(m_and_t["primary_metric"], "mAP50")
        self.assertTrue(m_and_t["pre_test_thresholds"]["locked_before_test_evaluation"])
        self.assertTrue(m_and_t["baseline"]["same_test_split"])
        self.assertTrue(m_and_t["baseline"]["beats_baseline"])

        # ML-05.01 & ML-05.04: preprocessing pipeline & input-type rules
        prep = self.card["preprocessing"]
        self.assertGreaterEqual(len(prep["steps"]), 4)
        self.assertEqual(prep["input_dtype"], "float32")
        self.assertEqual(prep["input_layout"], "NCHW")
        self.assertIn("supported_formats", prep["input_type_rules"])
        self.assertIn("exif_orientation", prep["input_type_rules"])

        # ML-06.03: checkpoint selection on validation split
        ckpt = self.card["training_and_selection"]["checkpoint_selection"]
        self.assertIn("validation", ckpt["split"].lower())
        self.assertIn(ckpt["mode"], ("min", "max"))
        self.assertTrue(bool(ckpt["best_checkpoint_rule"]))

        # ML-07.01 & ML-07.02: architecture blocks, inputs/outputs, factual param count, pretrained license
        arch = self.card["architecture"]
        self.assertGreaterEqual(len(arch["blocks"]), 3)
        expected_params, expected_inits = inspect_onnx_parameter_count(MODEL_PATH)
        self.assertEqual(arch["parameter_count"], expected_params)
        self.assertEqual(arch["onnx_initializer_count"], expected_inits)
        pw = arch["pretrained_weights"]
        self.assertTrue(pw["used"])
        self.assertTrue(bool(pw["version"]))
        self.assertTrue(bool(pw["license"]))

        # ML-08.01 & ML-08.02: evaluation protocol (label universe, averaging, zero division) & field slices
        proto = m_and_t["evaluation_protocol"]
        self.assertEqual(proto["label_universe"], self.labels)
        self.assertIn("averaging", proto)
        self.assertEqual(proto["zero_division"]["policy"], 0.0)
        self.assertGreaterEqual(len(proto["field_conditions"]), 3)
        self.assertGreater(proto["minimum_samples_per_slice"], 0)

        # ML-09.01, ML-09.02, ML-09.03: score semantics, user action on abstain, threshold policy
        cal = self.card["calibration_and_abstain"]
        for key in ("raw_scores", "probabilities", "calibrated_confidence"):
            self.assertTrue(bool(cal["score_semantics"][key]))
        abstain = cal["abstain_policy"]
        self.assertGreaterEqual(len(abstain["user_action_on_abstain"]), 2)
        self.assertTrue(bool(abstain["source"]))
        self.assertTrue(bool(abstain["policy_version"]))

        # ML-10.02: reproducibility lineage (commit, config, dataset version, digests)
        repro = self.card["reproducibility"]
        self.assertTrue(bool(repro["git_commit"]))
        self.assertTrue(bool(repro["dataset_version"]))
        self.assertIn("seed", repro["config"])

        # ML-10.03: summary & governance (purpose, data, metrics, limitations, owner)
        summary = self.card["summary"]
        for key in ("purpose", "data_summary", "key_metrics", "limitations_summary", "owner"):
            self.assertIn(key, summary)
        self.assertGreaterEqual(len(self.card["limitations"]), 3)

    def test_03_model_card_matches_ml_contract_and_evaluation_report(self) -> None:
        repro = self.card["reproducibility"]
        self.assertEqual(repro["model_sha256"], self.manifest["model_sha256"])
        self.assertEqual(repro["labels_sha256"], self.manifest["labels_sha256"])
        self.assertEqual(repro["normalization_sha256"], self.manifest["normalization_sha256"])
        self.assertEqual(repro["model_sha256"], self.eval_report["model_sha256"])
        self.assertEqual(repro["labels_sha256"], self.eval_report["labels_sha256"])

        self.assertEqual(self.card["preprocessing"]["parameters"], self.norm)
        self.assertEqual(self.card["architecture"]["inputs"], self.manifest["inputs"])
        self.assertEqual(self.card["architecture"]["outputs"], self.manifest["outputs"])
        self.assertEqual(
            self.card["calibration_and_abstain"]["abstain_policy"]["threshold"],
            self.manifest["abstain"]["abstain_threshold"],
        )

        reported = self.card["metrics_and_thresholds"]["reported_metrics"]
        canonical = self.eval_report["canonical_test_metrics"]
        for k in ("mAP50", "mAP50_95", "precision", "recall", "f1_score"):
            self.assertEqual(reported[k], canonical[k])
        self.assertEqual(reported["confusion_matrix"], self.eval_report["confusion_matrix"])

    def test_04_model_card_has_zero_pii_and_builder_check_passes(self) -> None:
        self.assertIsNone(EMAIL_RE.search(self.raw_text), "Email PII found in model_card.json")
        self.assertIsNone(PHONE_RE.search(self.raw_text), "Phone PII found in model_card.json")
        self.assertIsNone(SIXTEEN_DIGIT_RE.search(self.raw_text), "16-digit NIK pattern found in model_card.json")
        self.assertIsNone(PERSONAL_PATH_RE.search(self.raw_text), "Personal local path found in model_card.json")

        proc = subprocess.run(
            [sys.executable, "-m", "ML.build_model_card", "--check"],
            cwd=str(REPO_ROOT),
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(proc.returncode, 0, f"build_model_card --check failed: {proc.stderr}\n{proc.stdout}")


if __name__ == "__main__":
    unittest.main()
