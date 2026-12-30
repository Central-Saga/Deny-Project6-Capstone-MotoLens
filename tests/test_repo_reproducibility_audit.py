"""Audit guardrail tests for Issue #31: README sections, THIRD_PARTY_NOTICES, pinned requirements, and ml/ entrypoints."""

from __future__ import annotations

import re
import subprocess
import sys
import unittest
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent


class TestRepoReproducibilityAudit(unittest.TestCase):
    def test_01_readme_has_all_required_sections_and_third_party_notices(self) -> None:
        readme_path = REPO_ROOT / "README.md"
        self.assertTrue(readme_path.is_file(), "README.md must exist at repository root")
        readme = readme_path.read_text(encoding="utf-8")

        headings = [line.strip().lower() for line in readme.splitlines() if line.strip().startswith("#")]
        for required in ("prasyarat", "build", "test", "demo", "lisensi"):
            self.assertTrue(
                any(required in h for h in headings),
                f"README.md missing required section heading: {required}",
            )

        notices_path = REPO_ROOT / "THIRD_PARTY_NOTICES.md"
        self.assertTrue(notices_path.is_file(), "THIRD_PARTY_NOTICES.md must exist at repository root")
        notices = notices_path.read_text(encoding="utf-8")
        self.assertIn("onnxruntime-android", notices)
        self.assertIn("Apache-2.0", notices)

    def test_02_requirements_txt_is_non_empty_and_100_percent_pinned(self) -> None:
        req_path = REPO_ROOT / "requirements.txt"
        self.assertTrue(req_path.is_file(), "requirements.txt must exist at repository root")
        lines = [
            line.strip()
            for line in req_path.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.strip().startswith("#")
        ]
        self.assertGreaterEqual(len(lines), 1, "requirements.txt must contain at least one dependency")
        pin_re = re.compile(r"^[A-Za-z0-9_.-]+==[A-Za-z0-9_.-]+$")
        unpinned = [line for line in lines if not pin_re.match(line)]
        self.assertEqual(unpinned, [], f"Unpinned dependencies in requirements.txt: {unpinned}")

        py_ver_path = REPO_ROOT / ".python-version"
        self.assertTrue(py_ver_path.is_file(), ".python-version must exist at repository root")
        self.assertRegex(py_ver_path.read_text(encoding="utf-8").strip(), r"^3\.\d+\.\d+$")

    def test_03_all_four_lowercase_ml_entrypoints_exist_and_run_help(self) -> None:
        entrypoints = ["prepare.py", "train.py", "evaluate.py", "export.py"]
        ml_dir = REPO_ROOT / "ml"
        self.assertTrue(ml_dir.is_dir(), "Lowercase ml/ directory must exist")

        for filename in entrypoints:
            ep_path = ml_dir / filename
            self.assertTrue(ep_path.is_file(), f"Missing entrypoint: ml/{filename}")
            module_name = f"ml.{filename[:-3]}"
            proc = subprocess.run(
                [sys.executable, "-m", module_name, "--help"],
                cwd=str(REPO_ROOT),
                capture_output=True,
                text=True,
                check=False,
            )
            self.assertEqual(proc.returncode, 0, f"{module_name} --help failed: {proc.stderr}")


if __name__ == "__main__":
    unittest.main()
