# Add project-specific ProGuard rules here.

# WorkManager (P6 model downloader, added 2026-12-06).
# Room generates WorkDatabase_Impl and WorkManager reaches it only through
# Class.forName("androidx.work.impl.WorkDatabase_Impl"); R8 sees no static
# reference and strips it, then androidx.startup's provider crashes on launch:
#   NoSuchMethodException: androidx.work.impl.WorkDatabase_Impl.<init>
# (same failure as 0.27.0, where the fix was to drop the dependency; now the
#  dependency is real, so keep the generated database and its inner classes.)
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.impl.WorkDatabase_Impl$* { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# P7: JNI symbol names must match Java_..._OcrBridge_native*; R8 renaming the
# class or the native methods would make System.loadLibrary + native calls fail.
-keep class com.huiguang.mindmap.platform.OcrBridge { *; }

# P7-2: LiteRT's JNI looks up Java classes by name (e.g. LiteRtException) and
# the accelerator registry loads delegate classes reflectively. Without this,
# release builds abort inside nativeCreateFromFile:
#   E litert: Failed to find LiteRtException class  ->  SIGABRT
-keep class com.google.ai.edge.litert.** { *; }
-keep class com.google.ai.edge.litert.gpu.** { *; }

# P7-5: LiteRT-LM (05 §8.22). Same story as LiteRT above: the JNI side looks up
# Java classes by name (LiteRtLmJniException, Message/Content DTOs are converted
# through gson) and the native library is loaded reflectively per backend. Keep
# the whole package, plus gson's reflective model access.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.gson.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn org.jetbrains.annotations.**

# 1.3.13: PDFBox (Android port). R8 is allowed to rename/shrink the code — the
# library does not look its own classes up by name, only its **assets** (AFM metrics,
# glyph lists, CMaps), which live in the APK as assets and are not shrinkable here.
# Verified on device (debug page → PDF 导入自检) after removing a full `-keep`:
# APK went 30.1 MB → 23.9 MB and the PDF write/read round trip still worked.
-dontwarn com.tom_roush.**
-dontwarn org.apache.**
