import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose)
}

/** Raised every round (BUILD-PLAYBOOK.md §3): development builds are 0.<minor>.<CI run number>. */
val minorVersion = 10

android {
    namespace = "io.github.eyalshimshi.opentiles"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "io.github.eyalshimshi.opentiles"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        // CI builds count up, so each new APK installs as an update of the previous one.
        val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = buildNumber
        // Release tags (v1.0.0) name the version; other builds are development builds.
        versionName = System.getenv("APP_VERSION_NAME")?.removePrefix("v")?.takeIf { it.isNotBlank() }
            ?: "0.$minorVersion.$buildNumber"
        ndk {
            // ONNX Runtime's native code: 64- and 32-bit ARM phones, and x86-64 for the CI emulator
            // and Chromebooks.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        // The release key, when CI provides it from the repository secrets (MAINTAINING.md).
        // Without it, builds are signed with a throwaway debug key and won't update each other.
        val keystore = System.getenv("RELEASE_KEYSTORE_FILE")?.let { file(it) }
        if (keystore != null && keystore.exists()) {
            create("release") {
                storeFile = keystore
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: "opentiles"
                keyPassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // R8 shrinks and obfuscates the code and drops unused resources. Each build's mapping
            // file decodes its crash reports; the emulator smoke test proves the shrunk app runs.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    lint {
        checkReleaseBuilds = false
    }

    kotlin {
        compilerOptions {
            jvmTarget = JvmTarget.fromTarget("17")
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

    packaging.resources {
        excludes += "/META-INF/AL2.0"
        excludes += "/META-INF/LGPL2.1"
    }

    // ONNX Runtime's libraries compressed in the APK (about 50 MB smaller); Android unpacks them on install.
    packaging.jniLibs {
        useLegacyPackaging = true
    }
}

tasks.withType<Test>().configureEach {
    // The analysis tests print what they measured (tempo, beat errors, timings) into the CI log.
    testLogging {
        showStandardStreams = true
        events("passed", "skipped", "failed")
    }
    maxHeapSize = "2g"
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    // Runs the Beat This! beat model (tools/beat_model) on the phone; the JVM build runs it in tests.
    implementation(libs.onnxruntime.android)

    testImplementation(libs.junit)
    testImplementation(libs.onnxruntime.jvm)
}