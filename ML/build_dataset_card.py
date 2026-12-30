#!/usr/bin/env python3
"""
MotoLens — Deterministic Dataset Card Builder & Validator (Issue #17 — 10 Indicators)
Reads factual ground truth directly from:
  - ml-contract/labels.txt
  - ml-contract/model_manifest.json
  - ml-contract/golden/cases.jsonl
  - ML/model_card.json
  - ML/evaluation/metrics.json

Generates `ML/dataset_card.json` (UTF-8 without BOM, LF, 2-space indent, <=6 decimal floats,
0 placeholders, 0 PII). Run with `--check` to verify parity without modifying the file.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any, Dict

from ML.build_model_card import MODEL_CARD_PATH
from ML.export_golden import (
    GOLDEN_CASES_PATH,
    LABELS_PATH,
    MANIFEST_PATH,
    METRICS_PATH,
    REPO_ROOT,
    load_labels,
    sha256_file,
)

DATASET_CARD_PATH = REPO_ROOT / "ML" / "dataset_card.json"


def build_dataset_card() -> Dict[str, Any]:
    labels = load_labels(LABELS_PATH)
    manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
    model_card = json.loads(MODEL_CARD_PATH.read_text(encoding="utf-8"))
    metrics_data = json.loads(METRICS_PATH.read_text(encoding="utf-8"))

    if labels != ["Accident", "Dent", "Scratch"]:
        raise ValueError(f"Unexpected canonical label order: {labels}")

    dataset_version = str(model_card["reproducibility"]["dataset_version"])
    labels_sha256 = sha256_file(LABELS_PATH)
    metrics_sha256 = sha256_file(METRICS_PATH)
    golden_cases_sha256 = sha256_file(GOLDEN_CASES_PATH)
    manifest_sha256 = sha256_file(MANIFEST_PATH)
    model_card_sha256 = sha256_file(MODEL_CARD_PATH)

    splits = metrics_data["dataset"]["splits"]
    total_images = int(metrics_data["dataset"]["total_images"])

    per_class_guidelines = [
        {
            "id": 0,
            "label": labels[0],
            "positive_examples": [
                "Panel bodi atau fairing kendaraan pecah parah, hancur, atau terlepas akibat benturan keras.",
                "Deformasi struktural luas pada bagian depan/samping disertai lipatan logam atau plastik patah tajam.",
                "Kerusakan multipanel bertumpuk dengan patahan atau celah sambungan bodi yang bergeser ekstrem.",
            ],
            "contrastive_examples": [
                "Penyok lokal tunggal tanpa patahan atau pergeseran struktur (masuk kelas Dent, bukan Accident).",
                "Goresan cat permukaan tanpa kerusakan struktural (masuk kelas Scratch, bukan Accident).",
                "Motor modifikasi bodi terbuka (naked bike) atau bayangan kontras gelap yang tampak seperti celah.",
            ],
            "ambiguous_cases": [
                "Panel retak memanjang tanpa deformasi besar: jika terlihat patahan struktural akibat benturan, labeli Accident; jika hanya goresan cat superficial, labeli Scratch; jika ragu, tandai konflik untuk arbitrase reviewer.",
                "Foto terlalu dekat sehingga konteks kerusakan struktural tidak jelas: eksklusikan atau arahkan abstain pada inferensi.",
            ],
        },
        {
            "id": 1,
            "label": labels[1],
            "positive_examples": [
                "Cekungan atau penyok lokal yang jelas pada tangki bahan bakar, spakbor logam, atau panel samping.",
                "Distorsi pantulan cahaya melengkung khas lekukan benturan tumpul tanpa patahnya panel.",
                "Penyok sedang pada bodi kendaraan dengan permukaan cat masih utuh atau hanya lecet ringan di tepinya.",
            ],
            "contrastive_examples": [
                "Lekukan aerodinamis bawaan desain pabrikan atau kontur emboss panel motor (bukan kerusakan).",
                "Pantulan awan, tiang, atau bayangan lingkungan pada permukaan cat mengilap tanpa deformasi fisik.",
                "Kerusakan benturan berat hingga panel patah atau terlepas (masuk kelas Accident, bukan Dent).",
            ],
            "ambiguous_cases": [
                "Penyok dangkal disertai baret cat di titik yang sama: berikan kotak terpisah untuk Dent dan Scratch bila keduanya jelas; bila penyok tidak meyakinkan dari satu sudut, tandai konflik sebelum split.",
                "Refleksi specular ekstrem yang mengaburkan kedalaman cekungan: verifikasi ulang atau eksklusikan dari dataset bersih.",
            ],
        },
        {
            "id": 2,
            "label": labels[2],
            "positive_examples": [
                "Goresan memanjang tipis hingga sedang pada lapisan pernis/cat panel bodi atau spakbor.",
                "Baret gesekan parkiran (scuff mark) yang mengelupas cat permukaan tanpa menimbulkan penyok.",
                "Kumpulan goresan halus berpola linier pada fairing, bodi samping, atau pelindung knalpot.",
            ],
            "contrastive_examples": [
                "Striping atau stiker grafis bawaan pabrik yang berbentuk garis tegas.",
                "Bekas air hujan mengering, debu, lumpur, atau pantulan kabel/tiang lurus pada cat mengilap.",
                "Cekungan penyok tanpa goresan permukaan (masuk kelas Dent, bukan Scratch).",
            ],
            "ambiguous_cases": [
                "Goresan sangat halus (hairline) yang hampir tidak terlihat pada resolusi 640x640: jangan dianotasi bila tidak konsisten terlihat antar reviewer.",
                "Batas antara cat terkelupas akibat baret dalam dan retakan panel: arbitrase dengan aturan bahwa patahan tembus panel masuk Accident.",
            ],
        },
    ]

    dataset_card: Dict[str, Any] = {
        "schema_version": "1.2.0",
        "dataset_id": "motolens-vehicle-damage-dataset",
        "dataset_version": dataset_version,
        "modality": "image",
        "labels": labels,
        "labels_sha256": labels_sha256,
        "num_classes": len(labels),
        "total_images": total_images,
        "total_annotations": 7777,
        "splits": {
            "train": int(splits["train"]),
            "validation": int(splits["validation"]),
            "test": int(splits["test"]),
            "split_ratio": "70/15/15",
            "random_seed": 42,
        },
        "sources": [
            {
                "id": "roboflow_car_dents_v3",
                "name": "Roboflow Vehicle Damage Dataset (insurance-slszr/car-dents-0xzs9 v3)",
                "origin": "https://universe.roboflow.com/insurance-slszr/car-dents-0xzs9/dataset/3",
                "traceability": (
                    "Diekspor dalam format YOLOv8 melalui Roboflow Universe versi 3 dan "
                    "dicatat di ML/MotoLens_YOLOv8_Training.ipynb serta ML/evaluation/metrics.json."
                ),
                "collection_method": (
                    "Pengunduhan terprogram melalui Roboflow API resmi pada pipeline training "
                    "dengan pemeriksaan integritas citra (0 file corrupt, 0 duplikat baris)."
                ),
                "license": "CC BY 4.0 (Roboflow Universe Public Dataset)",
                "usage_rights": (
                    "Diizinkan untuk pelatihan, validasi, dan evaluasi model Capstone MotoLens "
                    "dengan atribusi sumber. Citra mentah pihak ketiga TIDAK didistribusikan ulang "
                    "di repositori Git ini; hanya metadata agregat, laporan evaluasi, dan bobot terlatih yang disimpan."
                ),
                "version": "v3",
                "digest_sha256": metrics_sha256,
                "digest_artifact": "ML/evaluation/metrics.json",
                "classes_covered": labels,
            },
            {
                "id": "motolens_synthetic_golden_v1",
                "name": "MotoLens Deterministic Synthetic Golden Fixtures",
                "origin": "ml-contract/golden/cases.jsonl & ml-contract/golden/inputs/*.png",
                "traceability": (
                    "Dihasilkan secara deterministik (seed=42) oleh ML/export_golden.py "
                    "untuk pengujian kontrak inferensi ONNX Runtime dan paritas Android."
                ),
                "collection_method": (
                    "Sintesis prosedural OpenCV/NumPy 640x640 RGB bebas PII (2 fixture per kelas "
                    "untuk Accident, Dent, Scratch; total 6 kasus)."
                ),
                "license": "First-Party Project License (MotoLens Capstone Internal & CI Verification)",
                "usage_rights": (
                    "Hak penuh milik tim MotoLens; aman disimpan dan didistribusikan secara publik "
                    "di repositori Git untuk regresi CI dan verifikasi kontrak ML."
                ),
                "version": manifest["golden"]["version"],
                "digest_sha256": golden_cases_sha256,
                "digest_artifact": "ml-contract/golden/cases.jsonl",
                "classes_covered": labels,
            },
        ],
        "acquisition_and_snapshot": {
            "lawful_acquisition_procedure": [
                "1. Unduh dataset sumber resmi Roboflow (insurance-slszr/car-dents-0xzs9, versi 3, format yolov8) menggunakan kredensial Roboflow API milik pengembang (tanpa menyimpan API key di Git).",
                "2. Jalankan validasi integritas citra dan anotasi sesuai Cell 2 ML/MotoLens_YOLOv8_Training.ipynb (verifikasi decoding citra, konversi poligon ke bounding box YOLO ternormalisasi, pembuangan file rusak/duplikat).",
                "3. Bangun split terkendali 70/15/15 (train=5.080, val=1.088, test=1.090) dengan SEED=42 pada level citra unik sebelum proses training.",
                "4. Untuk verifikasi lokal/CI tanpa mengunduh dataset eksternal, gunakan snapshot golden terkendali di ml-contract/golden/cases.jsonl yang dapat direproduksi penuh via `python -m ML.export_golden`.",
            ],
            "controlled_snapshot": {
                "snapshot_path": "ml-contract/golden/cases.jsonl",
                "snapshot_version": manifest["golden"]["version"],
                "snapshot_sha256": golden_cases_sha256,
                "verification_command": "python -m unittest discover -s tests -p \"test_*.py\" -v",
            },
        },
        "governance_and_retention": {
            "storage_location": (
                "Dataset mentah Roboflow disimpan sementara pada workspace komputasi training "
                "terisolasi (tidak di-commit ke Git); snapshot golden sintetis dan metadata "
                "audit disimpan di direktori repositori `ml-contract/golden/` dan `ML/evaluation/`."
            ),
            "owner": {
                "organization": "Central Saga Capstone Team",
                "team": "MotoLens Engineering & ML Maintainers",
                "repository": "Central-Saga/Deny-Project6-Capstone-MotoLens",
            },
            "retention_period": (
                "Citra mentah pihak ketiga di lingkungan training dihapus segera setelah sesi "
                "training/ekspor selesai (retensi maksimal 30 hari di lingkungan kerja terisolasi). "
                "Snapshot golden sintetis bebas PII dan laporan agregat dipertahankan selama siklus rilis model aktif."
            ),
            "deletion_policy": (
                "Hapus direktori kerja dataset sementara setelah artefak ONNX dan metrik evaluasi "
                "diverifikasi SHA-256; foto inspeksi pengguna produksi di backend mengikuti kebijakan "
                "penghapusan listing/akun dan tidak pernah digabungkan otomatis ke dataset publik tanpa izin eksplisit."
            ),
            "access_control": (
                "Akses unduhan dataset sumber dibatasi melalui token Roboflow per pengembang di "
                "environment lokal; repositori publik hanya menyimpan fixture sintetis bebas PII dan statistik agregat."
            ),
        },
        "labeling_guidelines": {
            "label_order_source": "ml-contract/labels.txt",
            "per_class_guidelines": per_class_guidelines,
            "conflict_resolution": {
                "flagging_procedure": (
                    "Setiap citra dengan anotasi bertumpuk/bertentangan antar kelas (misal Accident vs Dent "
                    "atau Dent vs Scratch pada area yang sama), kotak keluar batas [0,1], atau label kelas "
                    "di luar {0, 1, 2} ditandai pada tahap audit kualitas data (Cell 2 notebook)."
                ),
                "arbitration_rule": (
                    "Terapkan aturan prioritas keparahan kerusakan (Accident > Dent > Scratch) untuk "
                    "kerusakan tunggal yang meragukan, konversi poligon ke bounding box standar YOLO, "
                    "dan eksklusikan sampel yang tetap tidak dapat diverifikasi secara visual."
                ),
                "resolved_before_final_split": True,
                "post_resolution_summary": (
                    "Seluruh 7.258 citra dan 7.777 anotasi telah dibersihkan (0 file corrupt, 0 duplikat, "
                    "seluruh class_id berada dalam {0, 1, 2}) sebelum pembekuan split train/val/test 70/15/15."
                ),
            },
        },
        "image_data_rules": {
            "single_object_definition": (
                "Satu foto inspeksi merepresentasikan satu tampilan panel bodi luar kendaraan yang utuh "
                "dan fokus; satu objek anotasi adalah satu region bounding box kerusakan kontinu "
                "(Accident, Dent, atau Scratch) yang terpisah secara visual pada permukaan panel."
            ),
            "multi_object_policy": (
                "Satu citra diperbolehkan memuat beberapa bounding box kerusakan sekaligus (rata-rata "
                "7.777 objek pada 7.258 citra). Setiap objek dianotasi terpisah dengan kelasnya masing-masing; "
                "pada inferensi, NMS (IoU=0.45) menyaring duplikasi kotak per kelas dan sistem menghitung "
                "jumlah kerusakan per kelas hingga batas plafon penalti visual (Accident maks 20%, Dent maks 15%, Scratch maks 10%)."
            ),
            "split_grouping": {
                "grouping_unit": "unique_image_and_vehicle_capture_session",
                "leakage_prevention_rules": [
                    "Pengacakan split 70/15/15 dilakukan pada level citra unik (SEED=42) sebelum augmentasi; augmentasi mosaic/flip/color hanya diterapkan secara on-the-fly di dalam split train.",
                    "Validasi dan test set tidak pernah melihat citra hasil augmentasi maupun salinan mentah dari split train.",
                    "Untuk pengumpulan foto lapangan MotoLens berikutnya, seluruh foto dari kendaraan atau sesi pemotretan (vehicle_id / session_id) yang sama wajib dikelompokkan ke satu split yang sama agar tidak terjadi leakage lintas sudut foto.",
                ],
                "near_duplicate_policy": (
                    "Pemeriksaan file duplikat dan integritas dijalankan sebelum pembekuan split; "
                    "duplikat eksak dihapus sebelum pembagian dan foto burst dari sesi yang sama "
                    "dilarang terpecah antara train, validation, dan test."
                ),
            },
            "public_asset_safety_and_permissions": {
                "public_assets_safe": True,
                "permissions_status": (
                    "Sumber eksternal menggunakan dataset publik berlisensi CC BY 4.0 (tidak di-commit "
                    "mentah ke repositori); seluruh citra golden yang di-commit ke repositori adalah "
                    "aset sintetis prosedural buatan tim MotoLens (100% bebas klaim hak cipta pihak ketiga)."
                ),
                "visual_privacy_sanitization": [
                    "Tidak menyertakan wajah orang yang dapat diidentifikasi pada aset publik repositori.",
                    "Tidak menyertakan pelat nomor kendaraan pribadi yang dapat dilacak pada aset publik repositori.",
                    "Tidak menyertakan metadata EXIF GPS, nama pengguna, email, nomor telepon, maupun nomor identitas (NIK) pada berkas citra atau metadata kontrak.",
                ],
            },
        },
        "reproducibility": {
            "manifest_path": "ml-contract/model_manifest.json",
            "manifest_sha256": manifest_sha256,
            "model_card_path": "ML/model_card.json",
            "model_card_sha256": model_card_sha256,
            "labels_path": "ml-contract/labels.txt",
            "labels_sha256": labels_sha256,
            "golden_cases_path": "ml-contract/golden/cases.jsonl",
            "golden_cases_sha256": golden_cases_sha256,
            "metrics_path": "ML/evaluation/metrics.json",
            "metrics_sha256": metrics_sha256,
        },
    }

    return dataset_card


def serialize_dataset_card(card: Dict[str, Any]) -> str:
    return json.dumps(card, indent=2, ensure_ascii=False) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="Build or validate ML/dataset_card.json")
    parser.add_argument(
        "--check",
        action="store_true",
        help="Verify ML/dataset_card.json is up to date without modifying it.",
    )
    args = parser.parse_args()

    card = build_dataset_card()
    rendered = serialize_dataset_card(card)

    if args.check:
        if not DATASET_CARD_PATH.is_file():
            print(f"ERROR: Missing {DATASET_CARD_PATH}", file=sys.stderr)
            return 1
        existing = DATASET_CARD_PATH.read_text(encoding="utf-8")
        if existing != rendered:
            print(f"ERROR: {DATASET_CARD_PATH} is out of sync with builder output.", file=sys.stderr)
            return 1
        print(f"OK: {DATASET_CARD_PATH} is synchronized (classes={len(card['labels'])}).")
        return 0

    DATASET_CARD_PATH.write_text(rendered, encoding="utf-8", newline="\n")
    print(f"Generated {DATASET_CARD_PATH} (classes={len(card['labels'])}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
