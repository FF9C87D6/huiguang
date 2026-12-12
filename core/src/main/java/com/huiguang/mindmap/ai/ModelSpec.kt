package com.huiguang.mindmap.ai

import kotlinx.serialization.Serializable

/**
 * One downloadable file of a model. [sizeBytes] and [sha256] describe the whole
 * file; a resumable download checks them against what is on disk.
 *
 * The sha256 values in [ModelCatalog] come from hf-mirror's file API (the LFS
 * oid), not from guesswork — see the comment there.
 */
@Serializable
data class ModelFile(
    val name: String,
    val sizeBytes: Long,
    val sha256: String,
    /** Primary source (hf-mirror, reachable from this machine). */
    val url: String,
    /** Optional second source for the exact same bytes; used when [url] fails. */
    val mirrorUrl: String = "",
    /**
     * 1.3.135 (D11): an extra graph the runtime uses **when present** but that is not
     * required for the model to count as ready. `PP-OCRv6 Small` ships three rec
     * graphs (320/640/960); the 960 one only widens long-line handling, so an old
     * install without it must stay 「已就绪」 and get it through 补充下载 instead of
     * being told its model is incomplete.
     */
    val optional: Boolean = false,
)

/** What the model is for. The model page groups cards by this. */
@Serializable
enum class ModelRole { OCR, VLM, LLM }

/** Which runtime will load it in P7. GGUF files go through llama.cpp. */
@Serializable
enum class Runtime { LLAMA_CPP, LITERT }

/**
 * A model the app can download and run entirely on this device.
 *
 * Directory convention under `filesDir` (the downloader itself lands in P6-2):
 *
 * ```
 * models/<id>/<file>          final, verified file
 * models/<id>/<file>.part     bytes downloaded so far (Range resume reads this)
 * models/<id>/.installed      written only after every file's sha256 matches;
 *                             content is one `<file> <sha256>` line per file
 * ```
 *
 * A model is "ready" iff `.installed` exists and still lists every file — a
 * changed/truncated file must be treated as not downloaded.
 */
@Serializable
data class ModelSpec(
    val id: String,
    val displayName: String,
    val role: ModelRole,
    val runtime: Runtime,
    val files: List<ModelFile>,
    /** Total device RAM the runtime needs; below this the card is disabled. */
    val minRamGb: Float,
    val license: String,
    val note: String = "",
    /**
     * 2026-12-10: extra usage restriction shown in **red** on the model card
     * (e.g. 「禁止用于商业用途，仅限研究使用」). Empty = no extra restriction.
     * Carried in the spec so the future chat page can show the same warning.
     */
    val usageWarning: String = "",
    /**
     * Full terms behind [usageWarning], shown in a dialog by the card's
     * 「使用条款」 button. Empty = the button is not shown.
     */
    val usageDetails: String = "",
    /** Where [usageDetails] was taken from (upstream LICENSE page). */
    val licenseUrl: String = "",
    /**
     * 2026-12-09: the HuggingFace **repo page** for a model whose exact file
     * spec (bytes + SHA-256) is not verified yet. Such a model is "link only":
     * the model page shows 「打开下载页」 (opens the browser) instead of an
     * in-app download, and 本地导入 accepts the downloaded file without a full
     * hash check. Empty = the normal verified/downloadable path.
     */
    val repoUrl: String = "",
) {
    val totalBytes: Long get() = files.sumOf { it.sizeBytes }
    val roleLabel: String get() = when (role) {
        ModelRole.OCR -> "文字识别"
        ModelRole.VLM -> "视觉理解"
        ModelRole.LLM -> "文本生成"
    }
    val runtimeLabel: String get() = when (runtime) {
        Runtime.LLAMA_CPP -> "llama.cpp"
        Runtime.LITERT -> "LiteRT"
    }
    val installedMarker: String get() = markerPath(id)

    companion object {
        fun markerPath(id: String): String = "models/$id/.installed"
    }
}

/**
 * Shape of the remote `manifest.json`: `{ "schema": 1, "models": [...] }`.
 * A remote entry with the same `id` as a built-in one overrides it, so new
 * versions of a model can ship without an app update.
 */
@Serializable
data class ModelManifest(
    val schema: Int = 1,
    val models: List<ModelSpec> = emptyList(),
)
