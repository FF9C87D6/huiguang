package com.huiguang.mindmap.ai

import kotlinx.serialization.json.Json

/**
 * The model list (P6-1..P6-4), grouped by [ModelRole] on the model page.
 *
 * 2026-12-10 (A3): every entry below is **verified against the HF file API**
 * (`hf-mirror.com/api/models/<repo>?blobs=true` → `siblings[].lfs.sha256` + size).
 * The files the user downloaded to the tablet match those hashes byte for byte,
 * so a download and a local import are both checked by the same value.
 *
 * Do not hand-edit a size or a hash: re-run the API check first. The repo URL is
 * the download page; `mirror()` is what the in-app downloader uses (hf-mirror is
 * reachable from this machine, huggingface.co is not).
 *
 * 2026-12-09: **LiteRT-only**; every llama.cpp entry was removed at the user's
 * request. 2026-12-10 (P8): the text entries now feed the AI page's 文本对话
 * tab through `LlmChat` (LiteRT-LM). Qwen2.5 Coder 3B was **removed** at the
 * user's request — it is a code model, not a chat model, and it is the only
 * entry under the non-commercial Qwen Research License.
 */
object ModelCatalog {
    /**
     * Where a future manifest would live. There is no CDN yet, so this
     * deliberately points at a dead URL: the loader has to fall back to
     * [builtIn] and must not crash (P6-1 acceptance).
     */
    const val MANIFEST_URL = "https://example.com/huiguang/models.json"

    private val json = Json { ignoreUnknownKeys = true }

    private const val PPOCR_REPO = "litert-community/PP-OCRv6-Small-LiteRT"
    private const val GEMMA_E4B_REPO = "litert-community/gemma-4-E4B-it-litert-lm"
    private const val GEMMA_E2B_REPO = "litert-community/gemma-4-E2B-it-litert-lm"
    private const val QWEN2_VL_2B_REPO = "litert-community/Qwen2-VL-2B"
    private const val QWEN35_2B_REPO = "litert-community/Qwen3.5-2B"
    private const val QWEN35_4B_REPO = "litert-community/Qwen3.5-4B"
    private const val QWEN3_06B_REPO = "litert-community/Qwen3-0.6B"
    private const val QWEN3_17B_REPO = "litert-community/Qwen3-1.7B"
    private const val QWEN25_15B_REPO = "litert-community/Qwen2.5-1.5B-Instruct"
    private const val QWEN3_4B_THINKING_REPO = "litert-community/Qwen3-4B-Thinking-2507"

    private fun hf(repo: String, file: String) =
        "https://huggingface.co/$repo/resolve/main/$file"

    private fun mirror(repo: String, file: String) =
        "https://hf-mirror.com/$repo/resolve/main/$file"

    val builtIn: List<ModelSpec> = listOf(
        // ---------------- OCR ----------------
        // P7-2: ~55 MB of graphs, runs on LiteRT GPU instead of llama.cpp. The two
        // graphs are fitted to fixed shapes (det 640x640, rec 320/640/960) and
        // characters.json *must* be this exact 18,710-token dictionary.
        ModelSpec(
            id = "pp-ocrv6-small",
            displayName = "PP-OCRv6 Small",
            role = ModelRole.OCR,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "ppocrv6_small_det_640_fp32.tflite",
                    sizeBytes = 12_380_664L,
                    sha256 = "ec9430b6e592ffb28e83b6bab539262a30d267d2475c136b193926ad83835768",
                    url = mirror(PPOCR_REPO, "ppocrv6_small_det_640_fp32.tflite"),
                    mirrorUrl = hf(PPOCR_REPO, "ppocrv6_small_det_640_fp32.tflite"),
                ),
                ModelFile(
                    name = "ppocrv6_small_rec_320_fp32.tflite",
                    sizeBytes = 21_477_068L,
                    sha256 = "569bae77214a57476106ae66996f4ba4ef3ac66f81d150966c44e31a8fb0ae36",
                    url = mirror(PPOCR_REPO, "ppocrv6_small_rec_320_fp32.tflite"),
                    mirrorUrl = hf(PPOCR_REPO, "ppocrv6_small_rec_320_fp32.tflite"),
                ),
                // Wider lines (natural width > 320 at height 48) need this graph.
                ModelFile(
                    name = "ppocrv6_small_rec_640_fp32.tflite",
                    sizeBytes = 21_477_068L,
                    sha256 = "904c9a589763123d8a4c01d205c78669cfe3723b2a23b2221bdeb26fccc66a5d",
                    url = mirror(PPOCR_REPO, "ppocrv6_small_rec_640_fp32.tflite"),
                    mirrorUrl = hf(PPOCR_REPO, "ppocrv6_small_rec_640_fp32.tflite"),
                ),
                // 1.3.135 (D11): the wide graph. A 21-character Chinese line at 40 px is
                // ~840 px wide, i.e. ~720 px at the recognizer's 48 px height — past the
                // 640 graph, so it used to be sliced (seams: duplicated / dropped
                // characters). At 960 the same line goes in one piece.
                // **Optional**: old installs already own the other four files, so this
                // one is fetched through 「补充宽行识别包」 instead of making the model
                // read as incomplete (`ModelStore.ready` ignores optional files).
                ModelFile(
                    name = "ppocrv6_small_rec_960_fp32.tflite",
                    sizeBytes = 21_476_976L,
                    sha256 = "cc72f0f41729e0e5d66194ff657d25cdd10646a2066a780e01b13357135e553e",
                    url = mirror(PPOCR_REPO, "ppocrv6_small_rec_960_fp32.tflite"),
                    mirrorUrl = hf(PPOCR_REPO, "ppocrv6_small_rec_960_fp32.tflite"),
                    optional = true,
                ),
                ModelFile(
                    name = "characters.json",
                    sizeBytes = 168_510L,
                    sha256 = "9c89db8aa95ad30c83ee305d53d366c6bba3f85ff2eab0375ef345fd50b0674a",
                    url = mirror(PPOCR_REPO, "characters.json"),
                    mirrorUrl = hf(PPOCR_REPO, "characters.json"),
                ),
            ),
            minRamGb = 2f,
            license = "Apache-2.0",
            note = "检测 + 识别两段式 OCR，LiteRT GPU FP32；含 960 宽行识别图",
        ),

        // ---------------- VLM ----------------
        ModelSpec(
            id = "gemma4-e4b",
            displayName = "Gemma 4 E4B",
            role = ModelRole.VLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "gemma-4-E4B-it.litertlm",
                    sizeBytes = 3_659_530_240L,
                    sha256 = "0b2a8980ce155fd97673d8e820b4d29d9c7d99b8fa6806f425d969b145bd52e0",
                    url = mirror(GEMMA_E4B_REPO, "gemma-4-E4B-it.litertlm"),
                    mirrorUrl = hf(GEMMA_E4B_REPO, "gemma-4-E4B-it.litertlm"),
                ),
            ),
            minRamGb = 12f,
            license = "Apache-2.0 / Gemma Terms",
            note = "看图直接生成 Markdown / 导图；LiteRT-LM，3.41 GiB",
        ),
        ModelSpec(
            id = "gemma4-e2b",
            displayName = "Gemma 4 E2B",
            role = ModelRole.VLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "gemma-4-E2B-it.litertlm",
                    sizeBytes = 2_588_147_712L,
                    sha256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
                    url = mirror(GEMMA_E2B_REPO, "gemma-4-E2B-it.litertlm"),
                    mirrorUrl = hf(GEMMA_E2B_REPO, "gemma-4-E2B-it.litertlm"),
                ),
            ),
            minRamGb = 8f,
            license = "Apache-2.0 / Gemma Terms",
            note = "看图直接生成 Markdown / 导图；LiteRT-LM，2.41 GiB",
        ),
        ModelSpec(
            id = "qwen2-vl-2b",
            displayName = "Qwen2-VL 2B",
            role = ModelRole.VLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "Qwen2-VL-2B.litertlm",
                    sizeBytes = 1_783_808_000L,
                    sha256 = "5b0fa0cf7bd30f22c13ab78f1a73689ece9c93d0fc0384c248dc4f0e28e67ca6",
                    url = mirror(QWEN2_VL_2B_REPO, "Qwen2-VL-2B.litertlm"),
                    mirrorUrl = hf(QWEN2_VL_2B_REPO, "Qwen2-VL-2B.litertlm"),
                ),
            ),
            minRamGb = 6f,
            license = "Apache-2.0",
            note = "视觉理解；LiteRT-LM，1.66 GiB（Qwen 模板，首次用跑自检）",
        ),
        ModelSpec(
            id = "qwen3.5-2b-vl",
            displayName = "Qwen3.5 2B VL",
            role = ModelRole.VLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "Qwen3.5-2B-VL_int8.litertlm",
                    sizeBytes = 3_152_429_056L,
                    sha256 = "90ece8de37537b757ef21075a7d17c14bc11ac29793dada058a5be7c3fe03ccc",
                    url = mirror(QWEN35_2B_REPO, "Qwen3.5-2B-VL_int8.litertlm"),
                    mirrorUrl = hf(QWEN35_2B_REPO, "Qwen3.5-2B-VL_int8.litertlm"),
                ),
            ),
            minRamGb = 8f,
            license = "Apache-2.0",
            note = "视觉理解；LiteRT-LM，2.94 GiB（同仓库的 VL 文件）",
        ),

        // ---------------- LLM ----------------
        // 2026-12-10 (P8): these feed the AI page's 文本对话 tab (LlmChat).
        ModelSpec(
            id = "qwen3-0.6b",
            displayName = "Qwen3 0.6B",
            role = ModelRole.LLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "Qwen3-0.6B.litertlm",
                    sizeBytes = 613_722_264L,
                    sha256 = "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108",
                    url = mirror(QWEN3_06B_REPO, "Qwen3-0.6B.litertlm"),
                    mirrorUrl = hf(QWEN3_06B_REPO, "Qwen3-0.6B.litertlm"),
                ),
            ),
            minRamGb = 4f,
            license = "Apache-2.0",
            note = "文本生成；LiteRT-LM，585 MiB",
        ),
        ModelSpec(
            id = "qwen3-1.7b",
            displayName = "Qwen3 1.7B",
            role = ModelRole.LLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "Qwen3_1.7B.litertlm",
                    sizeBytes = 1_754_890_240L,
                    sha256 = "e40599625f3e446d6522674586a40566d6a3a117af608f6e9ea46ac86d326461",
                    url = mirror(QWEN3_17B_REPO, "Qwen3_1.7B.litertlm"),
                    mirrorUrl = hf(QWEN3_17B_REPO, "Qwen3_1.7B.litertlm"),
                ),
            ),
            minRamGb = 4f,
            license = "Apache-2.0",
            note = "文本生成；LiteRT-LM，1.63 GiB",
        ),
        ModelSpec(
            id = "qwen2.5-1.5b",
            displayName = "Qwen2.5 1.5B",
            role = ModelRole.LLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
                    sizeBytes = 1_597_922_856L,
                    sha256 = "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e",
                    url = mirror(
                        QWEN25_15B_REPO,
                        "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
                    ),
                    mirrorUrl = hf(
                        QWEN25_15B_REPO,
                        "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
                    ),
                ),
            ),
            minRamGb = 4f,
            license = "Apache-2.0",
            note = "文本生成；LiteRT-LM，1.49 GiB，q8 / ekv4096",
        ),
        ModelSpec(
            id = "qwen3-4b-thinking",
            displayName = "Qwen3 4B Thinking",
            role = ModelRole.LLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    // The upstream repo calls this file plain `model.litertlm`.
                    name = "model.litertlm",
                    sizeBytes = 2_477_211_648L,
                    sha256 = "b752f3da6cb445e65ff12829319a620f4309f21775a6353e985bb8321551b5b8",
                    url = mirror(QWEN3_4B_THINKING_REPO, "model.litertlm"),
                    mirrorUrl = hf(QWEN3_4B_THINKING_REPO, "model.litertlm"),
                ),
            ),
            minRamGb = 8f,
            license = "Apache-2.0",
            note = "推理型文本生成；LiteRT-LM，2.31 GiB",
        ),
        ModelSpec(
            id = "qwen3.5-2b",
            displayName = "Qwen3.5 2B",
            role = ModelRole.LLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "Qwen3.5-2B_int8.litertlm",
                    sizeBytes = 2_119_843_840L,
                    sha256 = "c2438cb9c050220e667366b4beeca4daac56e693b226420674f53fc40f007c49",
                    url = mirror(QWEN35_2B_REPO, "Qwen3.5-2B_int8.litertlm"),
                    mirrorUrl = hf(QWEN35_2B_REPO, "Qwen3.5-2B_int8.litertlm"),
                ),
            ),
            minRamGb = 6f,
            license = "Apache-2.0",
            note = "文本生成；LiteRT-LM，1.97 GiB",
        ),
        ModelSpec(
            id = "qwen3.5-4b",
            displayName = "Qwen3.5 4B",
            role = ModelRole.LLM,
            runtime = Runtime.LITERT,
            files = listOf(
                ModelFile(
                    name = "Qwen3.5-4B_mixed_int4.litertlm",
                    sizeBytes = 2_754_166_784L,
                    sha256 = "878e5d1926ecc4930e24c62de43a7038edeeb0c57446231086b139892984a5fd",
                    url = mirror(QWEN35_4B_REPO, "Qwen3.5-4B_mixed_int4.litertlm"),
                    mirrorUrl = hf(QWEN35_4B_REPO, "Qwen3.5-4B_mixed_int4.litertlm"),
                ),
            ),
            minRamGb = 8f,
            license = "Apache-2.0",
            note = "文本生成；LiteRT-LM，2.57 GiB",
        ),
    )

    /**
     * Merges a remote manifest over the built-ins: same `id` -> remote wins,
     * unknown ids are appended, anything unparsable falls back to [builtIn].
     */
    fun resolve(remote: List<ModelSpec>?): List<ModelSpec> {
        if (remote.isNullOrEmpty()) return builtIn
        val byId = LinkedHashMap<String, ModelSpec>()
        builtIn.forEach { byId[it.id] = it }
        remote.forEach { byId[it.id] = it }
        return byId.values.toList()
    }

    /** Parses a manifest body; null (never throws) for blank / malformed input. */
    fun parseManifest(text: String?): List<ModelSpec>? = runCatching {
        if (text.isNullOrBlank()) return null
        json.decodeFromString<ModelManifest>(text).models
    }.getOrNull()
}
