"""
MotoLens — Dataset Card Automated Guardrail Suite (Issue #17 — 10 [SEC] Indicators)
Verifies ML/dataset_card.json for completeness, zero placeholders, 10/10 indicator coverage,
strict parity with ml-contract/ & ML/model_card.json, zero PII, and builder --check sync.
"""

from __future__ import annotations

import json
import math
import re
import subprocess
import sys
import unittest
from typing import Any, List, Tuple

from ml.build_dataset_card import DATASET_CARD_PATH
from ml.build_model_card import MODEL_CARD_PATH
from ml.export_golden import (
    LABELS_PATH,
    MANIFEST_PATH,
    REPO_ROOT,
    load_labels,
    sha256_file,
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


class TestDatasetCard(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.raw_bytes = DATASET_CARD_PATH.read_bytes()
        cls.raw_text = cls.raw_bytes.decode("utf-8")
        cls.card = json.loads(cls.raw_text)
        cls.labels = load_labels(LABELS_PATH)
        cls.manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
        cls.model_card = json.loads(MODEL_CARD_PATH.read_text(encoding="utf-8"))

    def test_01_dataset_card_json_exists_valid_and_has_no_placeholders(self) -> None:
        self.assertTrue(DATASET_CARD_PATH.is_file(), f"Missing {DATASET_CARD_PATH}")
        self.assertFalse(self.raw_bytes.startswith(b"\xef\xbb\xbf"), "dataset_card.json must not have UTF-8 BOM")
        self.assertNotIn(b"\r\n", self.raw_bytes, "dataset_card.json must use LF endings")
        self.assertTrue(self.raw_text.endswith("\n"), "dataset_card.json must end with trailing newline")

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

    def test_02_dataset_card_covers_all_10_audit_indicators(self) -> None:
        # ML-02.01, ML-02.02, ML-02.03: named traceable sources, license/usage rights, version & SHA-256 digest
        sources = self.card["sources"]
        self.assertGreaterEqual(len(sources), 1)
        for src in sources:
            for key in ("id", "name", "origin", "traceability", "license", "usage_rights", "version", "digest_sha256"):
                self.assertTrue(bool(src[key]), f"Missing source.{key}")
            self.assertRegex(src["digest_sha256"], r"^[0-9a-f]{64}$")

        # ML-02.05: lawful acquisition procedure & controlled snapshot
        acq = self.card["acquisition_and_snapshot"]
        self.assertGreaterEqual(len(acq["lawful_acquisition_procedure"]), 3)
        self.assertRegex(acq["controlled_snapshot"]["snapshot_sha256"], r"^[0-9a-f]{64}$")

        # ML-02.07: storage location, non-PII owner, retention & deletion policy
        gov = self.card["governance_and_retention"]
        for key in ("storage_location", "owner", "retention_period", "deletion_policy", "access_control"):
            self.assertIn(key, gov)
        self.assertTrue(bool(gov["owner"]["organization"]))
        self.assertTrue(bool(gov["owner"]["team"]))

        # ML-03.01: 100% class coverage with positive, contrastive, and ambiguous examples
        guidelines = self.card["labeling_guidelines"]["per_class_guidelines"]
        self.assertEqual([g["id"] for g in guidelines], list(range(len(self.labels))))
        self.assertEqual([g["label"] for g in guidelines], self.labels)
        for g in guidelines:
            self.assertGreaterEqual(len(g["positive_examples"]), 2)
            self.assertGreaterEqual(len(g["contrastive_examples"]), 2)
            self.assertGreaterEqual(len(g["ambiguous_cases"]), 1)

        # ML-03.02: conflict flagging & resolution before final split
        conflict = self.card["labeling_guidelines"]["conflict_resolution"]
        self.assertTrue(conflict["resolved_before_final_split"])
        self.assertTrue(bool(conflict["flagging_procedure"]))
        self.assertTrue(bool(conflict["arbitration_rule"]))

        # IMG-01.01, IMG-01.02, IMG-01.03: single/multi-object, split grouping, public asset safety & visual privacy
        img_rules = self.card["image_data_rules"]
        self.assertTrue(bool(img_rules["single_object_definition"]))
        self.assertTrue(bool(img_rules["multi_object_policy"]))
        self.assertTrue(bool(img_rules["split_grouping"]["grouping_unit"]))
        self.assertGreaterEqual(len(img_rules["split_grouping"]["leakage_prevention_rules"]), 2)
        self.assertTrue(img_rules["public_asset_safety_and_permissions"]["public_assets_safe"])
        self.assertGreaterEqual(
            len(img_rules["public_asset_safety_and_permissions"]["visual_privacy_sanitization"]),
            2,
        )

    def test_03_dataset_card_matches_ml_contract_and_model_card(self) -> None:
        self.assertEqual(self.card["labels"], self.labels)
        self.assertEqual(self.card["labels_sha256"], sha256_file(LABELS_PATH))
        self.assertEqual(self.card["labels_sha256"], self.manifest["labels_sha256"])
        self.assertEqual(
            self.card["dataset_version"],
            self.model_card["reproducibility"]["dataset_version"],
        )
        self.assertEqual(
            self.card["reproducibility"]["golden_cases_sha256"],
            self.manifest["golden"]["cases_sha256"],
        )

    def test_04_dataset_card_has_zero_pii_and_builder_check_passes(self) -> None:
        self.assertIsNone(EMAIL_RE.search(self.raw_text), "Email PII found in dataset_card.json")
        self.assertIsNone(PHONE_RE.search(self.raw_text), "Phone PII found in dataset_card.json")
        self.assertIsNone(SIXTEEN_DIGIT_RE.search(self.raw_text), "16-digit NIK pattern found in dataset_card.json")
        self.assertIsNone(PERSONAL_PATH_RE.search(self.raw_text), "Personal local path found in dataset_card.json")

        proc = subprocess.run(
            [sys.executable, "-m", "ml.build_dataset_card", "--check"],
            cwd=str(REPO_ROOT),
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(proc.returncode, 0, f"build_dataset_card --check failed: {proc.stderr}\n{proc.stdout}")


if __name__ == "__main__":
    unittest.main()
