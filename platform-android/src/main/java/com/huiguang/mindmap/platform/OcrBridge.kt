package com.huiguang.mindmap.platform

/**
 * Thin JNI surface for the llama.cpp + libmtmd runtime built in
 * `src/main/cpp` (see `llama_bridge.cpp`).
 *
 * Only arm64-v8a is built, so a non-arm64 emulator will fail to load the
 * library — [loaded] stays false and the self-test reports it instead of
 * crashing.
 */
internal object OcrBridge {
    val loaded: Boolean = runCatching { System.loadLibrary("huiguang_llama") }.isSuccess

    /** 0 = real runtime compiled in. */
    external fun nativeProbe(): Int

    external fun nativeInfer(
        modelPath: String,
        mmprojPath: String,
        width: Int,
        height: Int,
        pixelCount: Int,
        pixels: IntArray,
        prompt: String,
    ): String?

    external fun nativeCancel()

    /** P7-1 diagnostic: plain-text prefill/decode timing without any image. */
    external fun nativeTextTest(modelPath: String): String?

    external fun nativeFree()
}
