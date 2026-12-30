# Third-Party Notices

Proyek **MotoLens** menggunakan pustaka sumber terbuka (*open-source*) berikut pada aplikasi Android (`Android-App/gradle/libs.versions.toml`) dan pipeline Python ML (`requirements.txt`). Seluruh hak cipta dan ketentuan lisensi masing-masing pustaka tetap menjadi milik pemegang hak ciptanya.

---

## 1. Android & Kotlin Dependencies (`Android-App/gradle/libs.versions.toml`)

| Komponen / Library | Artefak Maven / Plugin | Versi | Lisensi |
|---|---|---|---|
| **Kotlin & Kotlin Compose Plugin** | `org.jetbrains.kotlin.*` | `2.2.10` | Apache-2.0 |
| **Android Gradle Plugin (AGP)** | `com.android.application` | `9.1.1` | Apache-2.0 |
| **Kotlin Symbol Processing (KSP)** | `com.google.devtools.ksp` | `2.3.4` | Apache-2.0 |
| **Kotlinx Coroutines** | `org.jetbrains.kotlinx:kotlinx-coroutines-android`, `kotlinx-coroutines-test` | `1.9.0` | Apache-2.0 |
| **AndroidX Core KTX** | `androidx.core:core-ktx` | `1.16.0` | Apache-2.0 |
| **AndroidX Lifecycle** | `androidx.lifecycle:lifecycle-runtime-ktx`, `lifecycle-viewmodel-ktx`, `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose` | `2.8.7` | Apache-2.0 |
| **AndroidX Activity Compose** | `androidx.activity:activity-compose` | `1.10.1` | Apache-2.0 |
| **Jetpack Compose BOM & Material 3** | `androidx.compose:compose-bom`, `ui`, `material3`, `material-icons-extended` | `2025.02.00` | Apache-2.0 |
| **AndroidX Navigation Compose** | `androidx.navigation:navigation-compose` | `2.8.8` | Apache-2.0 |
| **AndroidX CameraX** | `androidx.camera:camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view` | `1.4.1` | Apache-2.0 |
| **AndroidX ExifInterface** | `androidx.exifinterface:exifinterface` | `1.3.7` | Apache-2.0 |
| **AndroidX Security Crypto** | `androidx.security:security-crypto` | `1.1.0-alpha06` | Apache-2.0 |
| **Dagger Hilt** | `com.google.dagger:hilt-android`, `hilt-android-compiler` | `2.59.2` | Apache-2.0 |
| **AndroidX Hilt Navigation Compose** | `androidx.hilt:hilt-navigation-compose` | `1.2.0` | Apache-2.0 |
| **ONNX Runtime Android** | `com.microsoft.onnxruntime:onnxruntime-android` | `1.20.0` | MIT |
| **Retrofit & Gson Converter** | `com.squareup.retrofit2:retrofit`, `converter-gson` | `2.11.0` | Apache-2.0 |
| **OkHttp & Logging Interceptor** | `com.squareup.okhttp3:okhttp`, `logging-interceptor` | `4.12.0` | Apache-2.0 |
| **Google Gson** | `com.google.code.gson:gson` | `2.11.0` | Apache-2.0 |
| **Coil Compose** | `io.coil-kt:coil-compose` | `2.7.0` | Apache-2.0 |
| **JUnit 4** | `junit:junit` | `4.13.2` | EPL-1.0 |
| **Robolectric** | `org.robolectric:robolectric` | `4.14.1` | MIT |
| **AndroidX Test Core** | `androidx.test:core` | `1.6.1` | Apache-2.0 |
| **ktlint Gradle Plugin** | `org.jlleitschuh.gradle.ktlint` | `13.1.0` | MIT |
| **Detekt** | `io.gitlab.arturbosch.detekt` | `1.23.8` | Apache-2.0 |

---

## 2. Python ML Pipeline Dependencies (`requirements.txt`)

| Paket Python | Versi Ter-pin | Lisensi |
|---|---|---|
| **ONNX Runtime** | `onnxruntime==1.32.0` | MIT |
| **NumPy** | `numpy==2.5.5` | BSD-3-Clause |
| **OpenCV Python Headless** | `opencv-python-headless==5.0.0.93` | Apache-2.0 |
| **FlatBuffers** | `flatbuffers==25.12.19` | Apache-2.0 |
| **Protobuf** | `protobuf==7.36.2` | BSD-3-Clause |
| **Packaging** | `packaging==26.3` | Apache-2.0 / BSD-2-Clause |

---

## 3. Dataset & Model Training References

- **Ultralytics YOLOv8n** (referensi training di `ml/MotoLens_YOLOv8_Training.ipynb`): AGPL-3.0 (bobot inferensi yang diekspor ke `ml-contract/model.onnx` dijalankan secara offline melalui ONNX Runtime berlisensi MIT).
- **Dataset Referensi**: Lihat rincian hak penggunaan & lisensi sumber pada [`ml/dataset_card.json`](ml/dataset_card.json) dan [`ml/model_card.json`](ml/model_card.json).
