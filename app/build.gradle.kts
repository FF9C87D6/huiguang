plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Build artifacts live OUTSIDE OneDrive on purpose: one build writes ~1800 small files,
// and OneDrive syncing/locking them mid-build is what caused "AAPT2 daemon" style
// failures. Source stays in OneDrive (that is the backup); only outputs move.
// The location is machine-specific: supply `buildDirOverride` (~/.gradle/gradle.properties,
// -PbuildDirOverride=..., or HUIGUANG_BUILD_DIR); a plain clone uses the default build/ dir.
val buildDirOverride = (findProperty("buildDirOverride") as? String ?: System.getenv("HUIGUANG_BUILD_DIR"))?.takeIf { it.isNotBlank() }
if (buildDirOverride != null) {
    layout.buildDirectory.set(File(buildDirOverride))
}

android {
    namespace = "com.huiguang.mindmap"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.huiguang.mindmap"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        ndk {
            // P7-2: LiteRT's AAR ships x86_64/armeabi-v7a .so too. Both runtimes we
            // ship (llama.cpp + LiteRT GPU) are arm64-only, so filter here or the
            // APK grows ~19 MB of dead native code.
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        release {
            // Shrinking is the only way this APK gets small: the debug build ships
            // every class of every dependency (icons extended alone is ~20MB).
            isMinifyEnabled = true
            isShrinkResources = true
            // Signed with the debug key on purpose: the debug APK the user installs
            // and this release APK then have the same signature, so one updates the
            // other without uninstalling.
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Offline: lintVital pulls desktop/jvm variants (material-icons-extended-desktop,
    // datastore-preferences-jvm é–? that are not in the local cache. Lint is a CI
    // concern, not a delivery one.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    // 1.3.13: PDFBox pulls BouncyCastle for encrypted PDFs. BC ships ~8 MB of
    // post-quantum **test vectors** as resources (org/bouncycastle/pqc/**), which the
    // app never reads. Dropping them keeps BC's AES/cert code (encrypted PDFs still
    // open) and takes ~2 MB off the APK.
    packaging {
        resources {
            excludes += "org/bouncycastle/pqc/**"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// NOTE (2026-12-05): the unused dependencies (coil / work / datastore /
// 1.3.24 (tech-debt B-3): the unused dependencies that used to be pinned here were
// removed (coil / work / datastore / navigation / lifecycle-viewmodel / okhttp /
// miuix / haze). They were never imported by :app â€?the UI module owns the ones it
// uses â€?and dropping them needed one online build to settle transitive versions;
// that build happened on 2026-12-07, after which `--offline` works again.
configurations.all {
}

// Offline: the Compose Gradle plugin wants to download compose-group-mapping before
// R8 runs, and that artifact is not in the local cache. The task only produces a
// mapping file for tooling â€?R8 itself does not need it â€?so it is skipped.
tasks.configureEach {
    if (name.contains("ComposeMapping")) enabled = false
}

dependencies {
    // The three-layer split: shell -> ui -> core, plus the Android platform impl.
    implementation(project(":ui"))
    implementation(project(":platform-android"))
    implementation(project(":core"))

    // Compose is the only direct UI surface this shell uses (setContent + the few
    // page-level composables it hosts); everything else comes through :ui.
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.activity.compose)
}









