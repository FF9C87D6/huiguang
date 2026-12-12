/*
 * P7-1/P7-2: Xiaomi-OCR-0 inference bridge.
 *
 * Ported from 元宝's `app/src/main/cpp/ocr_llama.cpp` (the version they verified
 * on a real device in 2026-12), with two changes:
 *   - JNI symbols renamed to com.huiguang.mindmap.platform.OcrBridge
 *   - the Java progress callback removed (this round only reports the final
 *     Markdown; a progress callback can be added when the OCR page lands)
 *
 * Runtime: llama.cpp + libmtmd (mtmd_tokenize + mtmd_helper_eval_chunks),
 * greedy decoding, n_ctx 8192, image_min_tokens 1024 — the same parameters the
 * 元宝 build used. The two Xiaomi OCR files are required: the main gguf and the
 * mmproj; without the mmproj the model cannot see images.
 */

#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <thread>
#include <chrono>

#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"

#define LOG_TAG "huiguang_ocr"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define OCR_FAIL_MARK "__OCRFAIL__"
static std::string fail(const char *code, const char *why) {
    LOGE("FAIL %s: %s", code, why);
    return std::string(OCR_FAIL_MARK) + code;
}

// Route llama.cpp's own logs (perf print, system info, warnings) to logcat:
// on Android the default stderr sink goes to /dev/null, so we would otherwise
// never see llama_print_system_info / llama_perf_context_print.
static void llama_log_to_logcat(ggml_log_level /*level*/, const char *text, void * /*ud*/) {
    __android_log_print(ANDROID_LOG_INFO, "llama_cpp", "%s", text ? text : "");
}
static bool g_log_set = false;
static void ensure_log_callback() {
    if (!g_log_set) {
        llama_log_set(llama_log_to_logcat, nullptr);
        g_log_set = true;
    }
}

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static mtmd_context *g_mtmd = nullptr;
static std::string g_model_path;
static std::string g_mmproj_path;
static volatile bool g_cancel = false;

struct BitmapDeleter { void operator()(mtmd_bitmap *p) const { if (p) mtmd_bitmap_free(p); } };
struct ChunksDeleter { void operator()(mtmd_input_chunks *p) const { if (p) mtmd_input_chunks_free(p); } };
struct SamplerDeleter { void operator()(llama_sampler *p) const { if (p) llama_sampler_free(p); } };
using BitmapPtr = std::unique_ptr<mtmd_bitmap, BitmapDeleter>;
using ChunksPtr = std::unique_ptr<mtmd_input_chunks, ChunksDeleter>;
using SamplerPtr = std::unique_ptr<llama_sampler, SamplerDeleter>;

static void release_runtime() {
    if (g_mtmd) { mtmd_free(g_mtmd); g_mtmd = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_model_path.clear();
    g_mmproj_path.clear();
    llama_backend_free();
}

static int hw_threads() {
    const unsigned hw = std::thread::hardware_concurrency();
    if (hw == 0) return 4;
    // 6 is the sweet spot on big.LITTLE: more threads than big cores just thrashes.
    return hw > 6 ? 6 : (int) hw;
}

static std::string run_inference(const std::string &model_path,
                                 const std::string &mmproj_path,
                                 const std::string &prompt_text,
                                 int w, int h, const jint *src) {
    if (w <= 0 || h <= 0 || src == nullptr)
        return fail("OCRFAIL_ARG", "empty pixels or bad w/h");

    if (g_model == nullptr || g_model_path != model_path) {
        release_runtime();
        ensure_log_callback();
        llama_backend_init();
        LOGI("system: %s", llama_print_system_info());
        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        // 2026-12-06: MMAP made decode ~10 s/token on the tablet. The model pages
        // were being reclaimed under memory pressure, so every token re-read ~0.5 GB
        // from UFS. LOAD_MODE_NONE reads the 518 MB into RAM once; decode then runs
        // at CPU speed. The OCR model is small enough for a 12 GB+ device.
        mp.load_mode = LLAMA_LOAD_MODE_NONE;
        g_model = llama_model_load_from_file(model_path.c_str(), mp);
        if (g_model == nullptr) {
            LOGE("load model failed: %s", model_path.c_str());
            llama_backend_free();
            return fail("OCRFAIL_MODEL", "llama_model_load_from_file returned null");
        }
        g_model_path = model_path;
        LOGI("model loaded: %s n_params=%llu size=%llu ctx_train=%d",
             model_path.c_str(),
             (unsigned long long) llama_model_n_params(g_model),
             (unsigned long long) llama_model_size(g_model),
             (int) llama_model_n_ctx_train(g_model));
    }

    if (g_ctx == nullptr) {
        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = 2048;
        cp.n_batch = 512;
        cp.n_ubatch = 512;
        cp.n_threads = hw_threads();
        cp.n_threads_batch = cp.n_threads;
        g_ctx = llama_init_from_model(g_model, cp);
        if (g_ctx == nullptr) {
            LOGE("create context failed");
            release_runtime();
            return fail("OCRFAIL_CTX", "llama_init_from_model failed (OOM?)");
        }
        LOGI("context created: n_ctx=2048 n_batch=512 threads=%d", cp.n_threads);
    }

    if (g_mtmd == nullptr || g_mmproj_path != mmproj_path) {
        if (g_mtmd) { mtmd_free(g_mtmd); g_mtmd = nullptr; }
        mtmd_context_params mcp = mtmd_context_params_default();
        mcp.use_gpu = false;
        mcp.print_timings = false;
        mcp.n_threads = hw_threads();
        mcp.image_min_tokens = 256; // smoke test; the OCR page will use 1024 for accuracy
        g_mtmd = mtmd_init_from_file(mmproj_path.c_str(), g_model, mcp);
        if (g_mtmd == nullptr) {
            LOGE("load mmproj failed: %s", mmproj_path.c_str());
            release_runtime();
            return fail("OCRFAIL_MMPROJ", "mtmd_init_from_file returned null");
        }
        if (!mtmd_support_vision(g_mtmd)) {
            LOGE("mmproj has no vision encoder");
            release_runtime();
            return fail("OCRFAIL_MMPROJ", "mmproj has no vision encoder");
        }
        g_mmproj_path = mmproj_path;
        LOGI("mmproj loaded: %s", mmproj_path.c_str());
    }

    // ARGB_8888 -> RGB888
    std::vector<unsigned char> rgb((size_t) w * h * 3);
    for (size_t i = 0; i < (size_t) w * h; ++i) {
        unsigned int p = (unsigned int) src[i];
        rgb[i * 3 + 0] = (unsigned char) ((p >> 16) & 0xff);
        rgb[i * 3 + 1] = (unsigned char) ((p >> 8) & 0xff);
        rgb[i * 3 + 2] = (unsigned char) (p & 0xff);
    }

    BitmapPtr bmp(mtmd_bitmap_init((uint32_t) w, (uint32_t) h, rgb.data()));
    if (!bmp) return fail("OCRFAIL_ARG", "mtmd_bitmap_init failed");

    const char *marker = mtmd_default_marker();
    std::string prompt = prompt_text;
    if (marker && prompt.find(marker) == std::string::npos) {
        prompt.insert(0, marker);
        prompt.insert(strlen(marker), "\n");
    }

    ChunksPtr chunks(mtmd_input_chunks_init());
    if (!chunks) return fail("OCRFAIL_TOKENIZE", "mtmd_input_chunks_init failed");
    LOGI("chunks initialized, prompt_len=%zu", prompt.size());

    mtmd_input_text text;
    text.text = prompt.c_str();
    text.text_len = prompt.size();
    text.add_special = true;
    text.parse_special = true;

    const mtmd_bitmap *bmp_c = bmp.get();
    int32_t tok_ret = mtmd_tokenize(g_mtmd, chunks.get(), &text, &bmp_c, 1);
    if (tok_ret != 0) {
        LOGE("mtmd_tokenize failed: %d, prompt_len=%zu", tok_ret, prompt.size());
        return fail("OCRFAIL_TOKENIZE", "mtmd_tokenize rejected prompt/bitmap");
    }

    LOGI("tokenize ok, chunks=%zu", mtmd_input_chunks_size(chunks.get()));
    llama_pos n_past = 0;
    if (mtmd_helper_eval_chunks(g_mtmd, g_ctx, chunks.get(), 0, 0,
                                /*n_batch*/ 1024, /*logits_last*/ true, &n_past) != 0) {
        LOGE("mtmd_helper_eval_chunks failed");
        return fail("OCRFAIL_ENCODE", "mtmd_helper_eval_chunks failed");
    }
    LOGI("prefill done, n_past=%d", (int) n_past);

    const int max_tokens = 64; // P7-1 smoke test: bounded so a bad prompt cannot spin for minutes
    SamplerPtr smpl(llama_sampler_init_greedy());
    if (!smpl) return fail("OCRFAIL_CTX", "llama_sampler_init_greedy failed");

    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::string out;
    out.reserve(4096);
    std::string lastPiece;
    int sameRun = 0;
    llama_token tok = llama_sampler_sample(smpl.get(), g_ctx, -1);
    for (int i = 0; i < max_tokens && !g_cancel; ++i) {
        if (llama_vocab_is_eog(vocab, tok)) {
            LOGI("EOG at token %d", i);
            break;
        }
        char buf[256];
        int n = llama_token_to_piece(vocab, tok, buf, (int32_t) sizeof(buf), 0, true);
        if (n > 0) {
            std::string piece(buf, (size_t) n);
            out.append(piece);
            if ((i & 3) == 0) LOGI("token[%d]='%s'", i, piece.c_str());
            if (piece == lastPiece) {
                if (++sameRun >= 24) {
                    LOGI("repetitive output detected at token %d, stop early", i);
                    break;
                }
            } else {
                sameRun = 0;
                lastPiece = piece;
            }
        }
        llama_batch batch = llama_batch_get_one(&tok, 1);
        const auto t0 = std::chrono::steady_clock::now();
        if (llama_decode(g_ctx, batch) != 0) {
            LOGE("llama_decode failed at token %d", i);
            break;
        }
        if ((i & 3) == 0) {
            const auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                std::chrono::steady_clock::now() - t0).count();
            LOGI("decode token %d took %lld ms", i, (long long) ms);
        }
        tok = llama_sampler_sample(smpl.get(), g_ctx, -1);
    }
    LOGI("decode done: %zu bytes, cancel=%d", out.size(), (int) g_cancel);
    llama_perf_context_print(g_ctx);
    if (out.empty()) return fail("OCRFAIL_EMPTY", "model emitted no tokens");
    return out;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_huiguang_mindmap_platform_OcrBridge_nativeProbe(JNIEnv *, jclass /*cls*/) {
    return 0; // PROBE_OK: the real runtime is compiled in
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_huiguang_mindmap_platform_OcrBridge_nativeInfer(JNIEnv *env, jclass /*cls*/,
                                                         jstring jModel, jstring jMmproj,
                                                         jint w, jint h, jint count,
                                                         jintArray jPixels, jstring jPrompt) {
    g_cancel = false;
    if (jPixels == nullptr || jModel == nullptr || jMmproj == nullptr || jPrompt == nullptr) {
        return env->NewStringUTF((std::string(OCR_FAIL_MARK) + "OCRFAIL_ARG").c_str());
    }

    const char *cModel = env->GetStringUTFChars(jModel, nullptr);
    const char *cMmproj = env->GetStringUTFChars(jMmproj, nullptr);
    const char *cPrompt = env->GetStringUTFChars(jPrompt, nullptr);
    if (cModel == nullptr || cMmproj == nullptr || cPrompt == nullptr) {
        if (cModel) env->ReleaseStringUTFChars(jModel, cModel);
        if (cMmproj) env->ReleaseStringUTFChars(jMmproj, cMmproj);
        if (cPrompt) env->ReleaseStringUTFChars(jPrompt, cPrompt);
        return env->NewStringUTF((std::string(OCR_FAIL_MARK) + "OCRFAIL_ARG").c_str());
    }
    LOGI("nativeInfer enter: %dx%d count=%d model=%s mmproj=%s prompt_len=%zu",
         (int) w, (int) h, (int) count, cModel, cMmproj, strlen(cPrompt));

    jint *src = env->GetIntArrayElements(jPixels, nullptr);
    std::string out;
    if (src != nullptr) {
        if (count > 0 && count < w * h) {
            out = fail("OCRFAIL_ARG", "pixel array shorter than w*h");
        } else if (count <= 0 || w <= 0 || h <= 0) {
            out = fail("OCRFAIL_ARG", "invalid dimensions");
        } else {
            out = run_inference(std::string(cModel), std::string(cMmproj),
                                std::string(cPrompt), (int) w, (int) h, src);
        }
        env->ReleaseIntArrayElements(jPixels, src, JNI_ABORT);
    }

    env->ReleaseStringUTFChars(jModel, cModel);
    env->ReleaseStringUTFChars(jMmproj, cMmproj);
    env->ReleaseStringUTFChars(jPrompt, cPrompt);

    if (out.empty()) {
        return env->NewStringUTF((std::string(OCR_FAIL_MARK) + "OCRFAIL_EMPTY").c_str());
    }
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_huiguang_mindmap_platform_OcrBridge_nativeTextTest(JNIEnv *env, jclass /*cls*/,
                                                            jstring jModel) {
    if (jModel == nullptr) return env->NewStringUTF("no model");
    const char *cModel = env->GetStringUTFChars(jModel, nullptr);
    std::string model_path(cModel == nullptr ? "" : cModel);
    env->ReleaseStringUTFChars(jModel, cModel);

    if (g_model == nullptr) {
        ensure_log_callback();
        llama_backend_init();
        LOGI("system: %s", llama_print_system_info());
        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.load_mode = LLAMA_LOAD_MODE_NONE;
        g_model = llama_model_load_from_file(model_path.c_str(), mp);
        if (g_model == nullptr) return env->NewStringUTF("model load failed");
        g_model_path = model_path;
    }
    if (g_ctx == nullptr) {
        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = 512;
        cp.n_batch = 128;
        cp.n_ubatch = 128;
        cp.n_threads = hw_threads();
        cp.n_threads_batch = cp.n_threads;
        g_ctx = llama_init_from_model(g_model, cp);
        if (g_ctx == nullptr) return env->NewStringUTF("ctx failed");
        LOGI("text-test context: n_ctx=512 threads=%d", cp.n_threads);
    }

    const char *prompt = "用一句话介绍你自己。";
    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::vector<llama_token> tokens(64);
    int n = llama_tokenize(vocab, prompt, (int32_t) strlen(prompt),
                           tokens.data(), (int32_t) tokens.size(), true, true);
    if (n < 0) {
        tokens.resize(-n);
        n = llama_tokenize(vocab, prompt, (int32_t) strlen(prompt),
                           tokens.data(), (int32_t) tokens.size(), true, true);
    }
    if (n <= 0) return env->NewStringUTF("tokenize failed");
    LOGI("text-test prompt tokens=%d", n);

    auto t0 = std::chrono::steady_clock::now();
    llama_batch batch = llama_batch_get_one(tokens.data(), n);
    if (llama_decode(g_ctx, batch) != 0) return env->NewStringUTF("prefill decode failed");
    auto prefillMs = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t0).count();
    LOGI("text-test prefill %d tokens took %lld ms", n, (long long) prefillMs);

    llama_sampler *smpl = llama_sampler_init_greedy();
    std::string out;
    llama_token tok = llama_sampler_sample(smpl, g_ctx, -1);
    for (int i = 0; i < 16; ++i) {
        if (llama_vocab_is_eog(vocab, tok)) break;
        char buf[256];
        int len = llama_token_to_piece(vocab, tok, buf, (int32_t) sizeof(buf), 0, true);
        if (len > 0) out.append(buf, (size_t) len);
        auto d0 = std::chrono::steady_clock::now();
        llama_batch b = llama_batch_get_one(&tok, 1);
        if (llama_decode(g_ctx, b) != 0) break;
        auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - d0).count();
        LOGI("text-test token %d decode %lld ms", i, (long long) ms);
        tok = llama_sampler_sample(smpl, g_ctx, -1);
    }
    llama_sampler_free(smpl);
    llama_perf_context_print(g_ctx);
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_huiguang_mindmap_platform_OcrBridge_nativeCancel(JNIEnv *, jclass) {
    g_cancel = true;
}

extern "C" JNIEXPORT void JNICALL
Java_com_huiguang_mindmap_platform_OcrBridge_nativeFree(JNIEnv *, jclass) {
    release_runtime();
}
