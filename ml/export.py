"""Canonical ONNX contract export & verification entrypoint (`ML-10.09`).

Verifies (or regenerates) `ml-contract/` artifacts:
  - `ml-contract/model.onnx`
  - `ml-contract/labels.txt`
  - `ml-contract/normalization.json`
  - `ml-contract/model_manifest.json`
  - `ml-contract/golden/cases.jsonl`
"""

from __future__ import annotations

import argparse
import json
import sys

from ml.export_golden import (
    GOLDEN_CASES_PATH,
    LABELS_PATH,
    MANIFEST_PATH,
    MODEL_PATH,
    NORM_PATH,
    build_golden_and_manifest,
    sha256_file,
)


def verify_contract() -> bool:
    required = [MODEL_PATH, LABELS_PATH, NORM_PATH, MANIFEST_PATH, GOLDEN_CASES_PATH]
    for path in required:
        if not path.is_file():
            print(f"Missing contract artifact: {path}", file=sys.stderr)
            return False

    manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
    checks = {
        "model_sha256": sha256_file(MODEL_PATH) == manifest.get("model_sha256"),
        "labels_sha256": sha256_file(LABELS_PATH) == manifest.get("labels_sha256"),
        "normalization_sha256": sha256_file(NORM_PATH) == manifest.get("normalization_sha256"),
        "golden_cases_sha256": sha256_file(GOLDEN_CASES_PATH) == manifest.get("golden", {}).get("cases_sha256"),
    }
    print(json.dumps({"contract_verified": all(checks.values()), "checks": checks}, indent=2))
    return all(checks.values())


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Verify or export MotoLens ONNX ML contract artifacts in ml-contract/."
    )
    parser.add_argument(
        "--verify-contract",
        action="store_true",
        help="Verify SHA-256 parity of ml-contract/ artifacts without modifying files.",
    )
    parser.add_argument(
        "--regenerate-golden",
        action="store_true",
        help="Regenerate ml-contract/golden/cases.jsonl and manifest from ml-contract/model.onnx.",
    )
    args = parser.parse_args()

    if args.regenerate_golden:
        build_golden_and_manifest()
        return 0 if verify_contract() else 1

    return 0 if verify_contract() else 1


if __name__ == "__main__":
    raise SystemExit(main())
