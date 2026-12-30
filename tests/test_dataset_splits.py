"""
MotoLens — Dataset Splits & Anti-Leakage Guardrail Suite (Issue #18 — 8 [JUJ] Indicators)
Verifies data/splits/{train,val,test}.csv, data/splits/split_manifest.json,
ML/prepare.py --check-split determinism, burst grouping, near-duplicate rejection, and zero PII.
"""

from __future__ import annotations

import csv
import json
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from ml.export_golden import LABELS_PATH, REPO_ROOT, load_labels
from ml.prepare import (
    CANONICAL_HEADER,
    SPLIT_MANIFEST_PATH,
    SPLITS_DIR,
    extract_burst_group,
    hamming_distance_hex,
    validate_splits,
)

HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
HEX16_RE = re.compile(r"^[0-9a-f]{16}$")

EMAIL_RE = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
PHONE_RE = re.compile(r"(?:\+62|08)\d{8,12}")
SIXTEEN_DIGIT_RE = re.compile(r"(?<![0-9a-fA-F])\d{16}(?![0-9a-fA-F])")
PERSONAL_PATH_RE = re.compile(r"(?:[A-Za-z]:\\Users\\|/Users/|/home/[a-zA-Z0-9._-]+/)")


class TestDatasetSplits(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.labels = load_labels(LABELS_PATH)
        cls.manifest = json.loads(SPLIT_MANIFEST_PATH.read_text(encoding="utf-8"))
        cls.splits = {}
        for name in ("train", "val", "test"):
            p = SPLITS_DIR / f"{name}.csv"
            with p.open("r", encoding="utf-8", newline="") as f:
                cls.splits[name] = list(csv.DictReader(f))

    def test_01_split_files_exist_with_canonical_header_and_valid_contract_labels(self) -> None:
        label_set = set(self.labels)
        for name in ("train", "val", "test"):
            path = SPLITS_DIR / f"{name}.csv"
            self.assertTrue(path.is_file(), f"Missing {path}")
            raw = path.read_bytes()
            self.assertFalse(raw.startswith(b"\xef\xbb\xbf"), f"{name}.csv must not have UTF-8 BOM")
            self.assertNotIn(b"\r\n", raw, f"{name}.csv must use LF endings")

            with path.open("r", encoding="utf-8", newline="") as f:
                reader = csv.DictReader(f)
                self.assertEqual(reader.fieldnames, CANONICAL_HEADER)
                rows = list(reader)

            self.assertGreater(len(rows), 0)
            present_labels = set()
            seen_ids = set()
            for r in rows:
                self.assertTrue(bool(r["id"].strip()))
                self.assertNotIn(r["id"], seen_ids)
                seen_ids.add(r["id"])
                self.assertIn(r["label"], label_set)
                present_labels.add(r["label"])
                self.assertRegex(r["sha256"], HEX64_RE)
                self.assertRegex(r["phash"], HEX16_RE)

            self.assertEqual(present_labels, label_set, f"Not all labels covered in {name}.csv")

    def test_02_groups_non_empty_and_zero_overlap_across_splits(self) -> None:
        res = validate_splits()
        self.assertEqual(res["empty_group"], 0)
        self.assertEqual(res["overlap_id"], 0)
        self.assertEqual(res["overlap_sha256"], 0)
        self.assertEqual(res["overlap_group"], 0)

    def test_03_zero_cross_split_near_duplicates_and_burst_grouping_enforced(self) -> None:
        res = validate_splits()
        self.assertEqual(res["overlap_phash_exact"], 0)
        self.assertEqual(res["cross_split_near_dup_phash"], 0)
        self.assertGreaterEqual(res["min_cross_split_phash_hamming"], res["hamming_threshold"])

        # Burst & Roboflow derivative normalization must bind variants to one group
        self.assertEqual(
            extract_burst_group("motor_bali_01.jpg.rf.a1b2c3d4e5f6"),
            extract_burst_group("motor_bali_01.jpg.rf.998877665544"),
        )
        self.assertEqual(
            extract_burst_group("mtl_train_accident_s01_burst01"),
            extract_burst_group("mtl_train_accident_s01_burst02"),
        )
        self.assertEqual(
            extract_burst_group("panel_dent_05_frame01.png"),
            extract_burst_group("panel_dent_05_aug03.png"),
        )
        self.assertEqual(hamming_distance_hex("0000000000000000", "000000000000000f"), 4)

    def test_04_prepare_check_split_is_deterministic_and_matches_test_digest(self) -> None:
        proc1 = subprocess.run(
            [sys.executable, "-m", "ml.prepare", "--check-split"],
            cwd=str(REPO_ROOT),
            capture_output=True,
            text=True,
            check=False,
        )
        proc2 = subprocess.run(
            [sys.executable, "-m", "ml.prepare", "--check-split"],
            cwd=str(REPO_ROOT),
            capture_output=True,
            text=True,
            check=False,
        )
        self.assertEqual(proc1.returncode, 0, proc1.stdout + proc1.stderr)
        self.assertEqual(proc2.returncode, 0, proc2.stdout + proc2.stderr)
        self.assertEqual(proc1.stdout, proc2.stdout)
        self.assertIn("TEST_DIGEST_MATCH=True", proc1.stdout)
        self.assertIn("MATCH=True", proc1.stdout)

        # Negative test: validator must reject group overlap & near-duplicate pHash
        with tempfile.TemporaryDirectory() as tmp:
            tmp_dir = Path(tmp)
            for name in ("train", "val", "test"):
                (tmp_dir / f"{name}.csv").write_bytes((SPLITS_DIR / f"{name}.csv").read_bytes())
            (tmp_dir / "split_manifest.json").write_bytes(SPLIT_MANIFEST_PATH.read_bytes())

            # Inject a train row with same group and near-duplicate pHash (1-bit diff) as first test row
            first_test = self.splits["test"][0]
            near_phash = f"{(int(first_test['phash'], 16) ^ 0x1):016x}"
            with (tmp_dir / "train.csv").open("a", encoding="utf-8", newline="\n") as f:
                writer = csv.DictWriter(f, fieldnames=CANONICAL_HEADER, lineterminator="\n")
                writer.writerow(
                    {
                        "id": "injected_leak_row",
                        "label": first_test["label"],
                        "sha256": "a" * 64,
                        "group": first_test["group"],
                        "phash": near_phash,
                    }
                )

            bad = validate_splits(
                splits_dir=tmp_dir,
                labels_path=LABELS_PATH,
                manifest_path=tmp_dir / "split_manifest.json",
            )
            self.assertFalse(bad["match"])
            self.assertGreater(bad["overlap_group"], 0)
            self.assertGreater(bad["cross_split_near_dup_phash"], 0)

    def test_05_splits_and_manifest_have_zero_pii(self) -> None:
        for path in [
            SPLITS_DIR / "train.csv",
            SPLITS_DIR / "val.csv",
            SPLITS_DIR / "test.csv",
            SPLIT_MANIFEST_PATH,
        ]:
            text = path.read_text(encoding="utf-8")
            self.assertIsNone(EMAIL_RE.search(text), f"Email PII found in {path}")
            self.assertIsNone(PHONE_RE.search(text), f"Phone PII found in {path}")
            self.assertIsNone(SIXTEEN_DIGIT_RE.search(text), f"16-digit NIK pattern found in {path}")
            self.assertIsNone(PERSONAL_PATH_RE.search(text), f"Personal path found in {path}")


if __name__ == "__main__":
    unittest.main()
