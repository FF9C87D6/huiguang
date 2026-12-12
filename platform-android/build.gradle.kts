plugins {
    alias(libs.plugins.android.library)
}

// Outputs stay off OneDrive on the dev box. The locations are machine-specific, so
// they come from optional properties (~/.gradle/gradle.properties / -P... / env vars);
// a plain clone falls back to the default project-local build/ and .cxx/ directories.
val buildDirOverride = (findProperty("buildDirOverride") as? String ?: System.getenv("HUIGUANG_BUILD_DIR"))?.takeIf { it.isNotBlank() }
if (buildDirOverride != null) {
    layout.buildDirectory.set(File(buildDirOverride, "module-platform"))
}
val cxxStagingDirOverride = (findProperty("cxxStagingDirOverride") as? String ?: System.getenv("HUIGUANG_CXX_DIR"))?.takeIf { it.isNotBlank() }

android {
    namespace = "com.huiguang.mindmap.platform"
    compileSdk = 37
    buildToolsVersion = "36.0.0"
    // P7: pinned NDK/CMake, installed under the SDK (see 交接/04).
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 33
        ndk {
            // One ABI only: 99% of current phones/tablets; keeps the .so small.
            abiFilters += "arm64-v8a"
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
            // Keep the CMake staging dir OFF OneDrive and out of the Chinese path:
            // AGP's cmake invocation dies with 0xC0000409 when staging inside the
            // synced Chinese project dir (manual cmake with the same args works).
            // Machine-specific location: see `cxxStagingDirOverride` above.
            cxxStagingDirOverride?.let {
                buildStagingDirectory = file(File(it, "platform"))
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// This module implements the `:core` interfaces; it must never depend on `:ui`.
dependencies {
    api(project(":core"))
    // P6 model downloader: CoroutineWorker + foreground notification (stage P6-2).
    // Kept in :platform-android because :ui may not import android.*.
    implementation(libs.androidx.work.runtime.ktx)
    // P7-2: PP-OCRv6 Small runs on LiteRT (GPU FP32), not llama.cpp.
    // litert-gpu carries libLiteRtClGlAccelerator.so (2.4.1 split it out of the
    // main AAR; without it the registry logs "GPU accelerator could not be
    // loaded" and the compile fails).
    implementation(libs.litert)
    implementation(libs.litert.gpu)
    // P7-5 (05 §8.22): LiteRT-LM — loads the Gemma 4 E4B `.litertlm` (3.66 GB)
    // through GPU/NPU instead of llama.cpp's CPU kernels. Debug page self-test only
    // for now; the AI page still uses PP-OCRv6 for OCR.
    implementation(libs.litertlm)
    // 1.3.13: PDF text-layer extraction (Apache-2.0). Android port of Apache PDFBox;
    // the text layer is parsed here so `:ui` stays free of `android.*` and of the
    // library's types. Scanned PDFs (no text layer) fall back to the existing PpOcr.
    implementation(libs.pdfbox.android)
}
