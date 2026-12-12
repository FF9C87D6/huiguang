plugins {
    // 1.3.24 (tech-debt B-3): plain Kotlin/JVM module, no Android plugin.
    // The sources were already free of `android.*`; this makes it structural, so a
    // desktop front end can depend on `:core` as-is. The plugin id is redirected in
    // `settings.gradle.kts` to the cached kotlin-gradle-plugin (no marker pom here).
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// Outputs stay off OneDrive on the dev box. The location is machine-specific, so it
// comes from `buildDirOverride` (~/.gradle/gradle.properties / -PbuildDirOverride /
// HUIGUANG_BUILD_DIR); a plain clone falls back to the default project-local build/.
val buildDirOverride = (findProperty("buildDirOverride") as? String ?: System.getenv("HUIGUANG_BUILD_DIR"))?.takeIf { it.isNotBlank() }
if (buildDirOverride != null) {
    layout.buildDirectory.set(File(buildDirOverride, "module-core"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // The document model is @Serializable, so the serializers are part of this
    // module's public surface.
    api(libs.kotlinx.serialization.json)

    // T5: the library exposes its state as a StateFlow (plain Kotlin observable)
    // instead of the old listener callbacks, so the UI can `collectAsState()` it.
    // Version matches what androidx.compose resolves transitively (cached offline).
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")

    // Pure-function tests for MindTree / MindLayout / PdfOutline; these never ship.
    testImplementation(libs.junit)
}

// Offline: the same Compose-mapping skip the other modules need.
tasks.configureEach {
    if (name.contains("ComposeMapping")) enabled = false
}
