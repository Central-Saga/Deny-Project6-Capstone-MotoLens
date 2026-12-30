plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

android {
    namespace = "com.motolens.app"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.motolens.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "DEFAULT_API_BASE_URL", "\"https://api.motolens.id/api/v1/\"")
    }

    buildTypes {
        debug {
            buildConfigField("String", "DEFAULT_API_BASE_URL", "\"http://10.0.2.2:8000/api/v1/\"")
        }
        release {
            isMinifyEnabled = true
            buildConfigField("String", "DEFAULT_API_BASE_URL", "\"https://api.motolens.id/api/v1/\"")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("tflite", "onnx", "ort")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.dependsOn("prepareRobolectricOfflineSdk")
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty(
                "robolectric.dependency.dir",
                layout.buildDirectory.dir("robolectric-sdk").get().asFile.absolutePath
            )
        }
    }
}

val robolectricSdk33Deps by configurations.creating
val robolectricSdk35Deps by configurations.creating

val prepareRobolectricOfflineSdk by tasks.registering(Sync::class) {
    from(robolectricSdk33Deps)
    from(robolectricSdk35Deps)
    into(layout.buildDirectory.dir("robolectric-sdk"))
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

ktlint {
    android.set(true)
    filter {
        exclude { it.file.path.contains("generated") }
        exclude { it.file.path.contains("build") }
    }
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(files("${rootProject.projectDir}/config/detekt/detekt.yml"))
}

val syncMlAssets by tasks.registering(Copy::class) {
    val contractDir = rootProject.projectDir.parentFile.resolve("ml-contract")
    val targetAssetsDir = layout.projectDirectory.dir("src/main/assets")

    from(contractDir) {
        include("model.onnx", "labels.txt", "normalization.json", "model_manifest.json")
    }
    into(targetAssetsDir)
}

tasks.named("preBuild").configure {
    dependsOn(syncMlAssets)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // CameraX Live Inspection (No Gallery Route for Official Inspection)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    // EXIF & Encrypted Storage
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.security.crypto)

    // Networking & Image Loading
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)
    implementation(libs.coil.compose)

    // Coroutines & On-Device ONNX Runtime
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.onnxruntime.android)

    // Dependency Injection (Hilt + KSP)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    // Unit Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    robolectricSdk33Deps(libs.robolectric.android.all.sdk33)
    robolectricSdk35Deps(libs.robolectric.android.all.sdk35)
}
