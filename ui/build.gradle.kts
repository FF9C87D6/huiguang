plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

// Outputs stay off OneDrive on the dev box. The location is machine-specific, so it
// comes from `buildDirOverride` (~/.gradle/gradle.properties / -PbuildDirOverride /
// HUIGUANG_BUILD_DIR); a plain clone falls back to the default project-local build/.
val buildDirOverride = (findProperty("buildDirOverride") as? String ?: System.getenv("HUIGUANG_BUILD_DIR"))?.takeIf { it.isNotBlank() }
if (buildDirOverride != null) {
    layout.buildDirectory.set(File(buildDirOverride, "module-ui"))
}

android {
    namespace = "com.huiguang.mindmap.ui"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        minSdk = 33
    }

    buildFeatures {
        compose = true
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

// Offline: same reason as :app — the compose-group-mapping artifact is not cached.
tasks.configureEach {
    if (name.contains("ComposeMapping")) enabled = false
}

// Offline cache gap: okhttp pulls okio 3.6.0, whose POM asks for
// kotlin-stdlib-jdk8 1.9.10 — the matching jdk7 sibling was never downloaded, so
// resolution dies offline. The app resolves okio 3.9.0 through datastore, so this
// module uses that same cached line instead (no new artifact, no version bump).
configurations.configureEach {
    resolutionStrategy {
        force("com.squareup.okio:okio:3.9.0", "com.squareup.okio:okio-jvm:3.9.0")
    }
}

// Everything the pages/overlays/tokens need. Haze and Miuix are deliberately
// confined to `ui/glass/GlassSurface.kt` by project rule (see 00 §5.2); they are
// still module dependencies because that one file lives here.
dependencies {
    api(project(":core"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.okhttp)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.blur)
    implementation(libs.haze)
    implementation(libs.kyant.backdrop)
}
