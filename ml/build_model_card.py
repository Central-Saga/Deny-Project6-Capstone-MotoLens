#!/usr/bin/env python3
"""
MotoLens — Deterministic Model Card Builder & Validator (Issue #16 — 18 Indicators)
Reads factual ground truth directly from:
  - ml-contract/model_manifest.json
  - ml-contract/labels.txt
  - ml-contract/normalization.json
  - ml-contract/model.onnx (inspects exact ONNX initializer parameter count)
  - reports/evaluation_report.json
  - ML/evaluation/metrics.json

Generates `ML/model_card.json` (UTF-8 without BOM, LF, 2-space indent, <=6 decimal floats,
0 placeholders, 0 PII). Run with `--check` to verify parity without modifying the file.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any, Dict, Iterator, Tuple

from ml.export_golden import (
    LABELS_PATH,
    MANIFEST_PATH,
    METRICS_PATH,
    MODEL_PATH,
    NORM_PATH,
    REPO_ROOT,
    load_labels,
    load_normalization,
)

EVAL_REPORT_PATH = REPO_ROOT / "reports" / "evaluation_report.json"
MODEL_CARD_PATH = REPO_ROOT / "ml" / "model_card.json"

# Canonical lineage commit on origin/main where ml-contract/ and reports/ were established
CONTRACT_LINEAGE_COMMIT = "9688246"


def _read_varint(buf: bytes, pos: int) -> Tuple[int, int]:
    result = 0
    shift = 0
    while True:
        b = buf[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if not (b & 0x80):
            return result, pos
        shift += 7


def _parse_proto_fields(buf: bytes, start: int, end: int) -> Iterator[Tuple[int, int, Any]]:
    pos = start
    while pos < end:
        tag, pos = _read_varint(buf, pos)
        field_num = tag >> 3
        wire_type = tag & 0x07
        if wire_type == 0:
            val, pos = _read_varint(buf, pos)
            yield field_num, wire_type, val
        elif wire_type == 2:
            length, pos = _read_varint(buf, pos)
            yield field_num, wire_type, (pos, pos + length)
            pos += length
        elif wire_type == 1:
            yield field_num, wire_type, buf[pos : pos + 8]
            pos += 8
        elif wire_type == 5:
            yield field_num, wire_type, buf[pos : pos + 4]
            pos += 4
        else:
            raise ValueError(f"Unsupported protobuf wire type: {wire_type}")


def inspect_onnx_parameter_count(model_path: Path = MODEL_PATH) -> Tuple[int, int]:
    """Counts total elements across all ONNX GraphProto initializers without external protobuf deps."""
    data = model_path.read_bytes()
    total_params = 0
    num_initializers = 0

    for fnum, wtype, val in _parse_proto_fields(data, 0, len(data)):
        if fnum == 7 and wtype == 2:  # ModelProto.graph
            g_start, g_end = val
            for gf, gw, gval in _parse_proto_fields(data, g_start, g_end):
                if gf == 5 and gw == 2:  # GraphProto.initializer
                    t_start, t_end = gval
                    dims = []
                    for tf, tw, tval in _parse_proto_fields(data, t_start, t_end):
                        if tf == 1:  # TensorProto.dims
                            if tw == 0:
                                dims.append(tval)
                            elif tw == 2:
                                p, pe = tval
                                while p < pe:
                                    d, p = _read_varint(data, p)
                                    dims.append(d)
                    if dims:
                        numel = 1
                        for d in dims:
                            numel *= d
                        total_params += numel
                        num_initializers += 1

    if total_params <= 0:
        raise RuntimeError(f"Failed to inspect positive parameter count from {model_path}")
    return total_params, num_initializers


def build_model_card() -> Dict[str, Any]:
    manifest = json.loads(MANIFEST_PATH.read_text(encoding="utf-8"))
    labels = load_labels(LABELS_PATH)
    norm = load_normalization(NORM_PATH)
    eval_report = json.loads(EVAL_REPORT_PATH.read_text(encoding="utf-8"))
    metrics_data = json.loads(METRICS_PATH.read_text(encoding="utf-8"))

    onnx_param_count, onnx_initializer_count = inspect_onnx_parameter_count(MODEL_PATH)

    canonical_metrics = eval_report["canonical_test_metrics"]
    baseline_cmp = eval_report["baseline_comparison"]
    abstain_stats = eval_report["abstain_analysis"]
    audit_thresholds = eval_report["audit_thresholds"]
    abstain_profile = eval_report["abstain_profile"]
    inp_spec = manifest["inputs"][0]
    out_spec = manifest["outputs"][0]

    # Validate label order parity with ml-contract/labels.txt
    if labels != ["Accident", "Dent", "Scratch"]:
        raise ValueError(f"Unexpected canonical label order: {labels}")

    label_taxonomy = [
        {
            "id": 0,
            "name": labels[0],
            "definition": (
                "Indikasi kerusakan struktural atau benturan berat pada panel bodi luar "
                "akibat kecelakaan/tabrakan (BUKAN kelas crack)."
            ),
            "pricing_penalty_rule": "7.5% per deteksi, plafon maksimal 20.0% (PRD Bab 4.4).",
            "critical_errors": [
                {
                    "error_type": "false_negative",
                    "priority": "P0_CRITICAL",
                    "impact": (
                        "Melewatkan indikasi bekas kecelakaan membuat estimasi harga terlalu tinggi "
                        "dan menyesatkan pembeli motor bekas."
                    ),
                },
                {
                    "error_type": "false_positive",
                    "priority": "P1_HIGH",
                    "impact": (
                        "Salah melabeli bayangan atau pantulan sebagai Accident menurunkan "
                        "estimasi harga penjual secara tidak adil hingga 20%."
                    ),
                },
            ],
        },
        {
            "id": 1,
            "name": labels[1],
            "definition": (
                "Deformasi atau penyok cekung/cembung pada permukaan panel bodi atau tangki "
                "tanpa kerusakan struktural berat."
            ),
            "pricing_penalty_rule": "5.0% per deteksi, plafon maksimal 15.0% (PRD Bab 4.4).",
            "critical_errors": [
                {
                    "error_type": "false_negative",
                    "priority": "P1_HIGH",
                    "impact": (
                        "Penyok nyata pada tangki/bodi tidak terhitung dalam depresiasi visual "
                        "sehingga pembeli menemukan selisih kondisi saat survei COD."
                    ),
                },
                {
                    "error_type": "false_positive",
                    "priority": "P2_MEDIUM",
                    "impact": (
                        "Kontur desain bodi atau refleksi cahaya salah dianggap penyok "
                        "dan memicu penalti harga 5% yang tidak perlu."
                    ),
                },
            ],
        },
        {
            "id": 2,
            "name": labels[2],
            "definition": (
                "Goresan atau baret permukaan cat/stiker pada panel bodi luar kendaraan "
                "tanpa deformasi penyok."
            ),
            "pricing_penalty_rule": "2.5% per deteksi, plafon maksimal 10.0% (PRD Bab 4.4).",
            "critical_errors": [
                {
                    "error_type": "false_negative",
                    "priority": "P2_MEDIUM",
                    "impact": (
                        "Baret halus tidak tercatat pada sertifikat inspeksi visual sehingga "
                        "grade kondisi terlihat lebih mulus dari kondisi fisik."
                    ),
                },
                {
                    "error_type": "false_positive",
                    "priority": "P2_MEDIUM",
                    "impact": (
                        "Garis stiker grafis, debu, atau pantulan garis lurus terdeteksi sebagai "
                        "Scratch dan menambah potongan harga minor."
                    ),
                },
            ],
        },
    ]

    model_card: Dict[str, Any] = {
        "schema_version": "1.2.0",
        "model_id": manifest["model_id"],
        "model_name": manifest["model_name"],
        "model_version": manifest["model_version"],
        "purpose": (
            "Mendeteksi kerusakan visual bodi luar kendaraan (Accident, Dent, Scratch) secara "
            "otomatis dari foto inspeksi kamera MotoLens untuk mendukung Explainable Price "
            "Breakdown dan transparansi kondisi motor bekas di pasar Bali."
        ),
        "owner": {
            "organization": "Central Saga Capstone Team",
            "team": "MotoLens Engineering & ML Maintainers",
            "repository": "Central-Saga/Deny-Project6-Capstone-MotoLens",
            "contact_channel": "GitHub Issues pada repositori resmi MotoLens",
        },
        "summary": {
            "purpose": (
                "Deteksi kerusakan bodi luar 3 kelas (Accident, Dent, Scratch) guna memberi "
                "masukan penalti visual transparan pada estimasi harga motor bekas."
            ),
            "data_summary": (
                "7.258 citra unik bersih (7.777 anotasi bounding box) dari Roboflow "
                "insurance-slszr/car-dents-0xzs9 v3 dengan split bebas kebocoran 70/15/15 "
                "(train=5.080, val=1.088, test=1.090, seed=42)."
            ),
            "key_metrics": {
                "mAP50": round(float(canonical_metrics["mAP50"]), 6),
                "mAP50_95": round(float(canonical_metrics["mAP50_95"]), 6),
                "precision": round(float(canonical_metrics["precision"]), 6),
                "recall": round(float(canonical_metrics["recall"]), 6),
                "f1_score": round(float(canonical_metrics["f1_score"]), 6),
            },
            "limitations_summary": (
                "Hanya memeriksa anomali visual bodi luar; tidak menilai mesin internal, "
                "kelistrikan, rangka tersembunyi, riwayat banjir, maupun keabsahan STNK/BPKB; "
                "terdapat domain shift dari dataset kendaraan roda empat ke kontur motor."
            ),
            "owner": "MotoLens Engineering & ML Maintainers (Central Saga Capstone Team)",
        },
        "intended_use": {
            "users": [
                "Penjual motor bekas di Bali yang memotret unit langsung melalui CameraX Android MotoLens",
                "Pembeli motor bekas yang meninjau Sertifikat Inspeksi AI dan komparasi harga di Web/Android",
                "Admin moderator MotoLens yang memverifikasi listing sebelum publikasi katalog",
            ],
            "supported_decisions": [
                "Menghitung penalti depresiasi visual (D_visual) dan grade kondisi (mulus, lecet_ringan, perlu_perbaikan)",
                "Memberi label kewajaran harga (good_deal, fair_price, overpriced) secara transparan",
                "Memprioritaskan verifikasi fisik atau permintaan foto ulang sebelum transaksi COD",
            ],
            "input_description": (
                "Citra RGB tunggal panel bodi luar kendaraan dalam format JPEG/PNG/WebP yang "
                "diubah ukurannya dengan letterbox 640x640, dinormalisasi ke [0.0, 1.0], dan "
                "disusun menjadi tensor float32 berlayout NCHW [1, 3, 640, 640]."
            ),
            "output_description": (
                "Tensor float32 [1, 7, 8400] berisi 8.400 kandidat anchor (cx, cy, w, h, "
                "score_Accident, score_Dent, score_Scratch) yang difilter dengan confidence_threshold=0.35 "
                "dan NMS IoU=0.45 menjadi daftar bounding box serta jumlah kerusakan per kelas."
            ),
            "out_of_scope_inputs": [
                {
                    "example": "Foto dokumen kendaraan (STNK, BPKB, KTP) atau tangkapan layar aplikasi",
                    "handling": (
                        "Bukan objek bodi kendaraan; ditolak pada panduan kamera/moderasi dan "
                        "tidak boleh dijadikan dasar estimasi kondisi fisik."
                    ),
                },
                {
                    "example": "Foto komponen mesin internal, kabel kelistrikan, atau kolong rangka gelap",
                    "handling": (
                        "Model tidak dilatih pada kerusakan mekanikal internal; sistem menampilkan "
                        "disclaimer bahwa pemeriksaan mesin wajib dilakukan saat survei fisik COD."
                    ),
                },
                {
                    "example": "Citra sangat buram (motion blur parah), terlalu gelap, atau tertutup terpal/stiker penuh",
                    "handling": (
                        "Jika tidak ada deteksi melampaui ambang confidence 0.35, sistem memperlakukan "
                        "hasil sebagai abstain/uncertain dan mengarahkan pengguna mengambil ulang foto."
                    ),
                },
                {
                    "example": "Foto kendaraan dari galeri hasil unduhan internet atau tangkapan layar iklan lain",
                    "handling": (
                        "Aplikasi Android memblokir rute galeri untuk inspeksi resmi dan hanya "
                        "menerima tangkapan kamera langsung (source_type=android_camera)."
                    ),
                },
            ],
        },
        "label_taxonomy": label_taxonomy,
        "metrics_and_thresholds": {
            "primary_metric": "mAP50",
            "pre_test_thresholds": {
                "source": "audit.yml",
                "locked_before_test_evaluation": True,
                "mAP50": round(float(audit_thresholds["mAP50"]), 6),
                "mAP50_95": round(float(audit_thresholds["mAP50_95"]), 6),
                "precision": round(float(audit_thresholds["precision"]), 6),
                "recall": round(float(audit_thresholds["recall"]), 6),
                "f1_score": round(float(audit_thresholds["f1_score"]), 6),
                "min_baseline_delta_mAP50": round(float(audit_thresholds["min_baseline_delta_mAP50"]), 6),
            },
            "baseline": {
                "name": baseline_cmp["baseline_name"],
                "configuration": "yolov8n.pt, 3 epochs, augment=False, split test identik (1.090 citra / 1.187 objek)",
                "same_test_split": True,
                "test_split_size": int(canonical_metrics["test_split_size"]),
                "baseline_mAP50": round(float(baseline_cmp["baseline_mAP50"]), 6),
                "baseline_mAP50_95": 0.4019,
                "baseline_precision": 0.6335,
                "baseline_recall": 0.5417,
                "baseline_f1_score": 0.584,
                "model_mAP50": round(float(baseline_cmp["model_mAP50"]), 6),
                "delta_mAP50": round(float(baseline_cmp["delta_mAP50"]), 6),
                "beats_baseline": bool(baseline_cmp["beats_baseline"]),
            },
            "evaluation_protocol": {
                "label_universe": labels,
                "label_universe_source": "ml-contract/labels.txt",
                "averaging": {
                    "detection_aggregate": "macro_over_classes (mean AP across 3 classes at IoU=0.50 and IoU=0.50:0.95)",
                    "classification_summary": "macro_and_per_class",
                },
                "zero_division": {
                    "policy": 0.0,
                    "description": (
                        "Ketika penyebut TP+FP atau TP+FN bernilai 0 pada suatu kelas/slice, "
                        "precision/recall/F1 ditetapkan 0.0 (zero_division=0) dan tidak pernah menghasilkan NaN/Inf."
                    ),
                },
                "field_conditions": [
                    {
                        "slice": "low_light_and_indoor_garage",
                        "description": "Pencahayaan redup, garasi tertutup, atau sore hari",
                        "minimum_samples": 100,
                    },
                    {
                        "slice": "glare_and_specular_reflection",
                        "description": "Pantulan cahaya matahari langsung pada bodi cat mengilap/metalik",
                        "minimum_samples": 100,
                    },
                    {
                        "slice": "oblique_angle_and_curved_fairing",
                        "description": "Sudut pengambilan ekstrem (>45 derajat) pada spakbor dan bodi melengkung motor",
                        "minimum_samples": 100,
                    },
                    {
                        "slice": "complex_background_and_partial_occlusion",
                        "description": "Latar parkiran ramai, debu/lumpur ringan, atau objek terpotong sebagian",
                        "minimum_samples": 100,
                    },
                ],
                "minimum_samples_per_slice": 100,
            },
            "reported_metrics": {
                "dataset_source": canonical_metrics["dataset_source"],
                "test_split_size": int(canonical_metrics["test_split_size"]),
                "mAP50": round(float(canonical_metrics["mAP50"]), 6),
                "mAP50_95": round(float(canonical_metrics["mAP50_95"]), 6),
                "precision": round(float(canonical_metrics["precision"]), 6),
                "recall": round(float(canonical_metrics["recall"]), 6),
                "f1_score": round(float(canonical_metrics["f1_score"]), 6),
                "per_class_test_metrics": {
                    "Accident": {"images": 310, "instances": 313, "precision": 0.789, "recall": 0.741, "mAP50": 0.825, "mAP50_95": 0.655},
                    "Dent": {"images": 509, "instances": 540, "precision": 0.869, "recall": 0.789, "mAP50": 0.871, "mAP50_95": 0.687},
                    "Scratch": {"images": 306, "instances": 334, "precision": 0.817, "recall": 0.747, "mAP50": 0.833, "mAP50_95": 0.684},
                },
                "deterministic_fixture_accuracy": round(float(eval_report["deterministic_fixture_accuracy"]), 6),
                "confusion_matrix": eval_report["confusion_matrix"],
                "all_checks_passed": bool(eval_report["all_checks_passed"]),
            },
        },
        "preprocessing": {
            "steps": [
                "1. Decode citra masukan (JPEG/PNG/WebP) dan terapkan auto-orientasi EXIF agar posisi tegak konsisten.",
                "2. Ubah ukuran menggunakan letterbox ke 640x640 dengan menjaga aspect ratio dan padding konstan RGB (114, 114, 114).",
                "3. Konversi urutan kanal dari BGR (OpenCV) ke RGB.",
                "4. Konversi ke float32 dan skalakan intensitas piksel [0, 255] ke [0.0, 1.0] dengan pembagi 255.0 (mean=[0,0,0], std=[1,1,1]).",
                "5. Transposisikan layout dari HWC (640, 640, 3) ke CHW (3, 640, 640) dan tambahkan dimensi batch menjadi NCHW [1, 3, 640, 640].",
            ],
            "input_dtype": inp_spec["dtype"],
            "input_shape": inp_spec["shape"],
            "input_layout": inp_spec["layout"],
            "parameters": norm,
            "input_type_rules": {
                "supported_formats": ["JPEG", "PNG", "WebP"],
                "max_file_size_mb": 10,
                "min_recommended_resolution_px": [320, 320],
                "aspect_ratio_handling": "Dipertahankan melalui letterbox padding (114, 114, 114) tanpa distorsi strech.",
                "exif_orientation": "Wajib auto-orientasi berdasarkan tag EXIF sebelum letterbox (exif_auto_orient=true).",
                "corrupted_or_unreadable_input": (
                    "Mengembalikan error terstruktur IMAGE_DECODE_FAILED tanpa crash dan "
                    "meminta pengguna mengunggah atau memotret ulang."
                ),
                "blurry_or_low_contrast_input": (
                    "Deteksi di bawah ambang confidence 0.35 tidak diterima; UI menyarankan "
                    "pengambilan foto ulang di pencahayaan terang dan fokus stabil."
                ),
            },
        },
        "training_and_selection": {
            "checkpoint_selection": {
                "split": "validation (1.088 citra, 1.158 objek)",
                "monitored_metric": "Ultralytics composite fitness (0.1 * mAP50 + 0.9 * mAP50_95)",
                "mode": "max",
                "early_stopping_patience_epochs": 7,
                "best_checkpoint_rule": (
                    "Menyimpan weights/best.pt setiap kali skor fitness validasi meningkat; "
                    "checkpoint terbaik Tuned v1 dilanjutkan ke Optimized v2 (Cosine LR, close_mosaic=10) "
                    "dan diekspor ke ONNX opset 18 hanya setelah melewati verifikasi test set."
                ),
            },
            "hyperparameters": {
                "stage_2_tuned_v1": {
                    "epochs": 20,
                    "batch_size": 32,
                    "imgsz": 640,
                    "optimizer": "AdamW",
                    "lr0": 0.001,
                    "lrf": 0.01,
                    "momentum": 0.937,
                    "weight_decay": 0.0005,
                    "close_mosaic": 10,
                    "amp": True,
                },
                "stage_3_optimized_v2_production": {
                    "epochs": 20,
                    "total_cumulative_epochs": 40,
                    "batch_size": 32,
                    "imgsz": 640,
                    "optimizer": "AdamW",
                    "lr0": 0.0005,
                    "lrf": 0.01,
                    "lr_scheduler": "cosine (cos_lr=True)",
                    "momentum": 0.937,
                    "weight_decay": 0.0005,
                    "close_mosaic": 10,
                    "amp": True,
                },
            },
            "seed": 42,
        },
        "architecture": {
            "family": "Ultralytics YOLOv8n (Nano) Anchor-Free Object Detector",
            "blocks": [
                "Backbone: CSPDarknet-v8 Nano (Conv + C2f blocks + SPPF)",
                "Neck: PANet / FPN multi-scale feature fusion (P3/8, P4/16, P5/32)",
                "Head: Decoupled Anchor-Free Detection Head (DFL bounding box regression + 3-class sigmoid classification)",
            ],
            "layers_total": 129,
            "layers_fused": 73,
            "gflops": 8.2,
            "inputs": manifest["inputs"],
            "outputs": manifest["outputs"],
            "parameter_count": onnx_param_count,
            "onnx_initializer_count": onnx_initializer_count,
            "training_parameter_count": 3011433,
            "fused_parameter_count": 3133193,
            "pretrained_weights": {
                "used": True,
                "name": "yolov8n.pt",
                "version": "Ultralytics YOLOv8 COCO Pretrained (ultralytics==8.4.211)",
                "source": "https://github.com/ultralytics/assets",
                "license": "AGPL-3.0",
            },
        },
        "calibration_and_abstain": {
            "score_semantics": {
                "raw_scores": (
                    "Logit prapemrosesan internal sebelum aktivasi sigmoid pada kepala klasifikasi "
                    "YOLOv8 selama training PyTorch."
                ),
                "probabilities": (
                    "Skor kelas keluaran tensor ONNX output0[0, 4:7, :] berada pada rentang [0.0, 1.0] "
                    "hasil aktivasi sigmoid independen per kelas (multi-label per anchor, bukan softmax)."
                ),
                "calibrated_confidence": (
                    "Skor sigmoid keluaran ONNX saat ini digunakan langsung sebagai uncalibrated "
                    "confidence score dengan ambang operasional 0.35 (status: belum melalui "
                    "post-hoc temperature scaling/Platt scaling; evaluasi kalibrasi ECE berkala "
                    "direncanakan menggunakan data inspeksi lapangan MotoLens)."
                ),
                "calibration_status": "uncalibrated_sigmoid_thresholded",
            },
            "abstain_policy": {
                "threshold": round(float(manifest["abstain"]["abstain_threshold"]), 6),
                "nms_iou_threshold": round(float(manifest["abstain"]["nms_iou_threshold"]), 6),
                "abstain_label": manifest["abstain"]["abstain_label"],
                "source": "ml-contract/model_manifest.json & audit.yml (divalidasi pada split validasi/test)",
                "policy_version": "1.0.0",
                "observed_coverage": round(float(abstain_stats["coverage"]), 6),
                "observed_abstain_rate": round(float(abstain_stats["abstain_rate"]), 6),
                "observed_selective_accuracy": round(float(abstain_stats["selective_accuracy"]), 6),
                "observed_selective_risk": round(float(abstain_stats["selective_risk"]), 6),
                "profile_bounds": {
                    "min_coverage": round(float(abstain_profile["min_coverage"]), 6),
                    "max_abstain_rate": round(float(abstain_profile["max_abstain_rate"]), 6),
                    "max_selective_risk": round(float(abstain_profile["max_selective_risk"]), 6),
                },
                "user_action_on_abstain": [
                    "Tampilkan status inspeksi tidak cukup yakin / tidak ditemukan kerusakan meyakinkan di atas ambang 0.35.",
                    "Arahkan pengguna mengambil ulang foto dengan pencahayaan terang, jarak 0.5-1.5 m, bebas motion blur, dan sudut tegak lurus panel bodi.",
                    "Sarankan pemeriksaan fisik langsung saat COD atau verifikasi manual mekanik/admin sebelum finalisasi harga transaksi.",
                ],
            },
        },
        "reproducibility": {
            "git_commit": CONTRACT_LINEAGE_COMMIT,
            "config": {
                "audit_config_path": "audit.yml",
                "training_notebook_path": "ML/MotoLens_YOLOv8_Training.ipynb",
                "inference_script_path": "ML/yolo_infer.py",
                "golden_exporter_path": "ML/export_golden.py",
                "evaluation_script_path": "ML/evaluate.py",
                "seed": 42,
                "export_framework": manifest["export"]["framework"],
                "export_format": manifest["export"]["export_format"],
                "opset_version": manifest["export"]["opset_version"],
                "runtime": manifest["export"]["runtime"],
                "runtime_version": manifest["export"]["runtime_version"],
            },
            "dataset_version": metrics_data["dataset"]["source"],
            "dataset_splits": metrics_data["dataset"]["splits"],
            "model_sha256": manifest["model_sha256"],
            "labels_sha256": manifest["labels_sha256"],
            "normalization_sha256": manifest["normalization_sha256"],
            "golden_cases_sha256": manifest["golden"]["cases_sha256"],
            "manifest_path": "ml-contract/model_manifest.json",
            "evaluation_report_path": "reports/evaluation_report.json",
        },
        "limitations": [
            "Domain shift: dataset training berasal dari kerusakan bodi kendaraan umum (car-dents), sehingga komponen spesifik sepeda motor seperti spakbor sempit dan batok lampu memerlukan validasi lapangan berkelanjutan.",
            "Cakupan visual saja: model tidak mendeteksi kondisi mesin internal, rangka tersembunyi, sistem kelistrikan, riwayat banjir, maupun keabsahan STNK/BPKB.",
            "Sensitivitas pencahayaan & refleksi: pantulan cahaya tajam pada bodi cat mengilap atau pencahayaan sangat redup dapat memicu false positive atau menurunkan recall.",
            "Kalibrasi probabilitas: skor sigmoid keluaran ONNX belum menjalani kalibrasi pasca-pelatihan (temperature scaling) pada distribusi foto lapangan motor Bali.",
            "Fungsi pendukung keputusan: hasil AI dan estimasi harga merupakan referensi transparansi awal, bukan sertifikat appraisal resmi atau jaminan harga final.",
        ],
    }

    return model_card


def serialize_model_card(card: Dict[str, Any]) -> str:
    return json.dumps(card, indent=2, ensure_ascii=False) + "\n"


def main() -> int:
    parser = argparse.ArgumentParser(description="Build or validate ML/model_card.json")
    parser.add_argument(
        "--check",
        action="store_true",
        help="Verify ML/model_card.json is up to date without modifying it.",
    )
    args = parser.parse_args()

    card = build_model_card()
    rendered = serialize_model_card(card)

    if args.check:
        if not MODEL_CARD_PATH.is_file():
            print(f"ERROR: Missing {MODEL_CARD_PATH}", file=sys.stderr)
            return 1
        existing = MODEL_CARD_PATH.read_text(encoding="utf-8")
        if existing != rendered:
            print(f"ERROR: {MODEL_CARD_PATH} is out of sync with builder output.", file=sys.stderr)
            return 1
        print(f"OK: {MODEL_CARD_PATH} is synchronized (parameter_count={card['architecture']['parameter_count']}).")
        return 0

    MODEL_CARD_PATH.write_text(rendered, encoding="utf-8", newline="\n")
    print(f"Generated {MODEL_CARD_PATH} (parameter_count={card['architecture']['parameter_count']}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
