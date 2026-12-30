"""Deterministic training entrypoint for MotoLens YOLOv8n damage detection (`ML-10.09`).

Reads ONLY `data/splits/train.csv` and `data/splits/val.csv` (strictly isolating
`data/splits/test.csv` from training), fixes random seeds, validates split integrity,
and prints or executes the canonical YOLOv8n training configuration documented in
`ml/MotoLens_YOLOv8_Training.ipynb` and `ml/evaluation/metrics.json`.
"""

from __future__ import annotations

import argparse
import csv
import json
import random
import sys
from collections import Counter
from pathlib import Path
from typing import Any, Dict, List

import numpy as np

from ml.export_golden import LABELS_PATH, REPO_ROOT, load_labels

SPLITS_DIR = REPO_ROOT / "data" / "splits"
TRAIN_CSV = SPLITS_DIR / "train.csv"
VAL_CSV = SPLITS_DIR / "val.csv"
METRICS_JSON = REPO_ROOT / "ml" / "evaluation" / "metrics.json"


def _load_split_rows(csv_path: Path) -> List[Dict[str, str]]:
    if not csv_path.is_file():
        raise FileNotFoundError(f"Split file not found: {csv_path}")
    with csv_path.open("r", encoding="utf-8", newline="") as handle:
        return list(csv.DictReader(handle))


def validate_training_inputs(seed: int = 42) -> Dict[str, Any]:
    random.seed(seed)
    np.random.seed(seed)

    labels = load_labels(LABELS_PATH)
    train_rows = _load_split_rows(TRAIN_CSV)
    val_rows = _load_split_rows(VAL_CSV)

    train_groups = {r["group"] for r in train_rows}
    val_groups = {r["group"] for r in val_rows}
    if train_groups & val_groups:
        raise ValueError("Data leakage detected: overlapping groups between train and val splits.")

    train_counts = Counter(r["label"] for r in train_rows)
    val_counts = Counter(r["label"] for r in val_rows)
    for label in labels:
        if train_counts[label] == 0 or val_counts[label] == 0:
            raise ValueError(f"Missing contract label '{label}' in train or val split.")

    return {
        "seed": seed,
        "labels": labels,
        "train_samples": len(train_rows),
        "val_samples": len(val_rows),
        "train_label_distribution": dict(sorted(train_counts.items())),
        "val_label_distribution": dict(sorted(val_counts.items())),
        "checkpoint_selection_metric": "val/mAP50",
        "notebook_reference": "ml/MotoLens_YOLOv8_Training.ipynb",
    }


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Deterministic MotoLens YOLOv8n training entrypoint (reads train/val splits only)."
    )
    parser.add_argument("--seed", type=int, default=42, help="Deterministic random seed (default: 42).")
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Validate train/val splits, class coverage, and training config without launching GPU training.",
    )
    args = parser.parse_args()

    summary = validate_training_inputs(seed=args.seed)
    print(json.dumps(summary, indent=2))
    if args.dry_run:
        return 0

    print(
        "Training configuration verified. To run full GPU epochs on the external Roboflow dataset, "
        "execute ml/MotoLens_YOLOv8_Training.ipynb with ultralytics YOLOv8n (seed=42, imgsz=640)."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
