# MotoLens — AI Used Motorcycle Marketplace & Visual Damage Inspection (Bali)

[![CI](https://github.com/Central-Saga/Deny-Project6-Capstone-MotoLens/actions/workflows/ci.yml/badge.svg)](https://github.com/Central-Saga/Deny-Project6-Capstone-MotoLens/actions/workflows/ci.yml)
[![Release](https://img.shields.io/badge/release-v1.0.1-DC2626)](docs/PRD.md)
[![Backend](https://img.shields.io/badge/Laravel_13-PHP_8.3-FF2D20)](backend/)
[![Frontend](https://img.shields.io/badge/Next.js_16-App_Router-000000)](frontend/)
[![Android](https://img.shields.io/badge/Android_Kotlin-CameraX_Jetpack_Compose-3DDC84)](Android-App/)
[![ML](https://img.shields.io/badge/YOLOv8n_ONNX-84.34%25_mAP%4050-00599C)](ml/)

**MotoLens** adalah ekosistem jual beli motor bekas di Bali yang mengintegrasikan **Computer Vision (YOLOv8n ONNX Runtime)** secara *on-device* (offline di Android) maupun *server-side* untuk mendeteksi kerusakan visual bodi luar (*Scratch*, *Dent*, *Accident*) dengan sistem **Explainable Price Breakdown** yang transparan dan dapat diaudit.

---

## Prasyarat

Pastikan perangkat Anda memenuhi versi runtime dan toolchain berikut sebelum memulai dari *checkout* bersih:

- **Git** (`>= 2.40`)
- **Python** (`3.13.14` — terkunci di [`.python-version`](.python-version), dengan dependensi ter-pin di [`requirements.txt`](requirements.txt))
- **JDK 17** (`jvmToolchain(17)` pada [`Android-App/app/build.gradle.kts`](Android-App/app/build.gradle.kts))
- **Android SDK** (`compileSdk 36`, `targetSdk 35`, `minSdk 26`) — pastikan variabel lingkungan `ANDROID_HOME` atau `Android-App/local.properties` terpasang
- **Gradle Wrapper `9.3.1`** (sudah disertakan di `Android-App/gradlew` dan diverifikasi `distributionSha256Sum` di [`Android-App/gradle/wrapper/gradle-wrapper.properties`](Android-App/gradle/wrapper/gradle-wrapper.properties))
- *(Opsional untuk Full-Stack Web & Backend)* **Docker & Docker Compose** (PostgreSQL 16, Redis 7, Laravel 13, Next.js 16)

---

## Build

### 1. Clone Repositori & Siapkan Lingkungan Python ML
```bash
git clone https://github.com/Central-Saga/Deny-Project6-Capstone-MotoLens.git
cd Deny-Project6-Capstone-MotoLens

# Buat virtual environment Python dan pasang dependensi ter-pin
python -m venv .venv

# Aktivasi di Linux / macOS:
source .venv/bin/activate
# Aktivasi di Windows (PowerShell):
# .\.venv\Scripts\Activate.ps1

pip install -r requirements.txt
```

### 2. Build Aplikasi Android (`Debug` & `Release`)
Task `:app:syncMlAssets` secara otomatis menyalin artefak kontrak ML (`model.onnx`, `labels.txt`, `normalization.json`, `model_manifest.json`) dari `ml-contract/` ke `Android-App/app/src/main/assets/` tanpa unduhan eksternal.

```bash
cd Android-App

# Linux / macOS:
./gradlew :app:syncMlAssets :app:assembleDebug :app:assembleRelease

# Windows (PowerShell):
# .\gradlew.bat :app:syncMlAssets :app:assembleDebug :app:assembleRelease
```

APK hasil build tersedia di:
- Debug: `Android-App/app/build/outputs/apk/debug/app-debug.apk`
- Release (R8 minified + log stripping): `Android-App/app/build/outputs/apk/release/app-release-unsigned.apk`

### 3. *(Opsional)* Build & Jalankan Backend/Frontend Full-Stack via Docker
```bash
cp .env.example .env
# Isi POSTGRES_PASSWORD, DB_PASSWORD, APP_KEY, serta DEMO_ADMIN_PASSWORD & DEMO_USER_PASSWORD
docker compose up -d --build
```

---

## Test

### 1. Suite Pengujian Python ML (Kontrak ONNX, Model Card, Dataset Card, Split Anti-Leakage, & Reproduksibilitas)
```bash
python -m unittest discover -s tests -p "test_*.py" -v
python -m ml.prepare --check-split
```

### 2. Suite Kualitas & Pengujian Android (ktlint, Detekt, R8/Lint, Robolectric, & 69/69 Audit Contract Tests)
```bash
cd Android-App

# Linux / macOS:
./gradlew :app:syncMlAssets ktlintCheck detekt :app:testDebugUnitTest

# Windows (PowerShell):
# .\gradlew.bat :app:syncMlAssets ktlintCheck detekt :app:testDebugUnitTest
```

### 3. *(Opsional)* Pengujian Backend & Frontend
```bash
docker compose exec backend php artisan test
cd frontend && npx tsc --noEmit && npm run build
```

---

## Demo

### 1. Demo Pipeline ML End-to-End (CLI Deterministik)
Keempat entrypoint standar tersedia di direktori [`ml/`](ml/):

```bash
# 1. Verifikasi split train/val/test anti-leakage (seed=42, test_digest deterministik)
python -m ml.prepare --check-split

# 2. Validasi konfigurasi & distribusi split training (train/val saja, isolasi test set)
python -m ml.train --dry-run

# 3. Verifikasi kontrak ONNX & SHA-256 pada ml-contract/
python -m ml.export --verify-contract

# 4. Evaluasi deterministik model ONNX terhadap golden cases & validasi reports/evaluation_report.json
python -m ml.evaluate --check-report
```

### 2. Demo Aplikasi Android MotoLens (Inspeksi Offline ONNX + Showroom)
1. Pasang APK hasil build ke emulator atau perangkat Android fisik:
   ```bash
   adb install -r Android-App/app/build/outputs/apk/debug/app-debug.apk
   ```
2. Model `assets/model.onnx` (`12,18 MB`), `assets/labels.txt`, `assets/normalization.json`, dan `assets/model_manifest.json` sudah terkemas di dalam APK dan diverifikasi SHA-256 oleh `AndroidOnnxRuntimeExecutor` secara *fail-closed* sebelum menjalankan inferensi offline di `@DefaultDispatcher`.
3. Untuk sinkronisasi katalog dengan backend Laravel lokal/staging, buka tombol **Server URL** di aplikasi Android (build release mewajibkan `https://`).
4. Lihat **[`docs/DEMO_GUIDE.md`](docs/DEMO_GUIDE.md)** untuk skenario demo live 7 menit saat sidang Capstone.

---

## Struktur Monorepo

```text
motolens/
├── Android-App/          # Aplikasi Mobile (Kotlin 2.2, Jetpack Compose, MVVM, Hilt+KSP, CameraX, ONNX Runtime Android)
├── ml/                   # Pipeline ML (prepare.py, train.py, evaluate.py, export.py, model_card.json, dataset_card.json)
├── ml-contract/          # Kontrak ML kanonis (model.onnx, labels.txt, normalization.json, model_manifest.json, golden/)
├── data/splits/          # Split deterministik anti-leakage (train.csv, val.csv, test.csv, split_manifest.json)
├── reports/              # Laporan evaluasi & prediksi (evaluation_report.json, test_predictions.csv)
├── tests/                # Suite pengujian Python unittest (kontrak ML, model/dataset card, split, reproduksibilitas)
├── backend/              # REST API Laravel 13 (/api/v1), Sanctum Auth, PostgreSQL 16, Redis 7
├── frontend/             # Web Marketplace & Admin Backoffice (Next.js 16 App Router, TypeScript, Tailwind CSS)
├── docs/                 # PRD, API Contract, ML Model Card, Training Report, & Demo Guide
├── requirements.txt      # Dependensi Python ML ter-pin eksak (==)
├── .python-version       # Versi runtime Python terkunci
└── THIRD_PARTY_NOTICES.md # Daftar lisensi pustaka pihak ketiga Android & Python
```

---

## Lisensi

Repositori **MotoLens** dikembangkan sebagai proyek Capstone akademik dengan hak cipta berada pada tim pengembang MotoLens. Seluruh pustaka pihak ketiga (Android/Kotlin dan Python ML) tetap tunduk pada lisensi sumber terbuka masing-masing sebagaimana tercantum secara lengkap di **[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)**.
