package com.huiguang.mindmap.util

import com.huiguang.mindmap.ai.ModelSpec
import com.huiguang.mindmap.domain.NodeImage

/**
 * Everything the UI needs from the host OS.
 *
 * Why this exists: `domain/` is already pure Kotlin, but the UI still called
 * `android.widget.Toast` / `SharedPreferences` directly, which is what blocks a
 * desktop build later (stage 07 §4). UI code now goes through [AppPlatform]; the
 * Android implementation lives in `:platform-android`, and a desktop one only has
 * to implement this interface.
 *
 * This file must stay free of `android.*` imports — it is the KMP-shaped boundary.
 */
interface Platform {
    /** Short confirmation, e.g. "排序：阶段 05 接入". */
    fun toast(message: String)

    /** Diagnostics line (in-memory ring + crash file on Android). */
    fun log(tag: String, message: String)

    /** Monotonic milliseconds, for tap / drag timing. */
    fun now(): Long

    /** The log ring buffer, newest last. */
    fun recentLog(maxLines: Int = 300): String

    /** Empties the in-memory ring and deletes the crash file. */
    fun clearLog()

    /** One-line device summary for the debug page. */
    fun deviceLabel(): String

    /** Device facts for the debug page; [memoryBudgetBytes] is the UI-side threshold. */
    fun deviceSnapshot(memoryBudgetBytes: Long): DeviceSnapshot

    /** Puts the current log buffer on the clipboard; false when it failed. */
    fun copyLog(): Boolean

    /** Saves the log buffer to the user's Downloads (or app files); returns the path. */
    fun saveLog(): String?

    /**
     * P5-4: writes UTF-8 text into the user's Downloads (a project subfolder).
     * Returns the actual display path (a duplicate name gets a ` (1)` suffix) or a
     * user-facing error.
     */
    fun exportText(fileName: String, mimeType: String, text: String): ExportResult

    /** Writes ARGB pixels as a PNG into Downloads; returns the actual path or an error. */
    fun exportPng(fileName: String, width: Int, height: Int, argb: IntArray): ExportResult

    /**
     * Writes ARGB pixels as an A4-landscape PDF into Downloads; returns the actual
     * path or an error.
     *
     * D12: [title] / [date] print as the page's header / footer (blank = no header
     * line), and the map is scaled into the space left between them.
     */
    fun exportPdf(
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String = "",
        date: String = "",
    ): ExportResult

    /**
     * A2: one PDF with one page per entry — "导出全部（PDF）". Same page rules as
     * [exportPdf]; the caller renders the images.
     */
    fun exportPdfPages(fileName: String, pages: List<PdfPage>): ExportResult

    /**
     * D13 (N22): writes UTF-8 text into a **subfolder** of the export directory, e.g.
     * `全部导出/md` —— one file per document instead of one merged file. [folder] is
     * the path relative to `Download/绘光/`; naming/duplicate rules are unchanged.
     */
    fun exportTextInFolder(folder: String, fileName: String, mimeType: String, text: String): ExportResult

    /**
     * D13 (N22): writes one A4-landscape PDF into a subfolder of the export directory
     * (same page rules and D12 header/footer as [exportPdf]); one file per document.
     */
    fun exportPdfInFolder(
        folder: String,
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String = "",
        date: String = "",
    ): ExportResult

    /**
     * A2: writes arbitrary bytes (`.xmind` is a zip) into Downloads.
     * Same naming/duplicate rules as [exportText].
     */
    fun exportBytes(fileName: String, mimeType: String, bytes: ByteArray): ExportResult

    /**
     * A2: reads UTF-8 text from a picked document URI (`content://…`). Null when the
     * URI cannot be opened; `:ui` never touches ContentResolver itself.
     */
    fun readTextFromUri(uri: String): String?

    /**
     * 1.3.111: raw bytes of a picked document URI. Needed by the **XMind** reader —
     * an `.xmind` is a zip, so UTF-8 text decoding cannot work. Capped inside the
     * platform (an import is a user file, never a multi-hundred-MB payload); null
     * when the URI cannot be opened or is over the cap. Blocks while reading — call
     * it off the main thread.
     */
    fun readBytesFromUri(uri: String): ByteArray?

    /**
     * 1.3.111: the current clipboard text, or null when it holds none. Used by the
     * home 「导入 → 粘贴文本」 row, which hands the text to the AI page's window.
     * Android 13+ only lets a **focused** app read the clipboard, so this is meant
     * to be called from a foreground tap (it returns null instead of throwing).
     */
    fun readClipboard(): String?

    /**
     * D10: reads the text out of a Word `.docx` file (`word/document.xml` `<w:t>`
     * runs, one paragraph per line). Null when the file cannot be opened or is not
     * a `.docx`. Blocks while parsing — call it off the main thread.
     */
    fun readDocx(uri: String): String?

    /**
     * 1.3.13: reads a PDF's **text layer** (Apache PDFBox on Android). Blocks while the
     * file is parsed — call it off the main thread. Returns [PdfExtract] with an error
     * instead of throwing, because a PDF is user input and can be anything.
     */
    fun readPdf(uri: String): PdfExtract

    /**
     * P9-4: opens the system share sheet for an already exported file.
     * [fileName] is the actual file name returned by an export (not a path).
     * False when the file cannot be found or no share target exists.
     */
    fun shareExport(fileName: String, mimeType: String): Boolean

    /** Reads a small UTF-8 file from the app's private storage, or null. */
    fun readText(name: String): String?

    /** Writes a small UTF-8 file into the app's private storage (atomically when supported). */
    fun writeText(name: String, text: String)

    /** File names in the app's private storage root (used to rebuild the library index). */
    fun listTextFiles(): List<String>

    /** Deletes one app-private file; a no-op when it is already gone. */
    fun deleteText(name: String)

    /** Key/value settings store. */
    fun prefs(name: String): Prefs

    // ---------- N9: local profile card ----------

    /**
     * 1.3.46 (D4): decodes the image behind [uri] into a temporary cache file (longest
     * side capped, EXIF orientation applied) and reports its pixel size. The UI then
     * shows a crop frame over those bytes and calls [commitAvatar] with the chosen
     * square. Splitting it in two keeps bitmaps out of this interface: `:ui` only
     * ever sees [AvatarSource] numbers and encoded bytes.
     */
    fun prepareAvatar(uri: String): AvatarSource?

    /** 1.3.46: the prepared source as encoded bytes, for the crop preview. */
    fun avatarSourceBytes(): ByteArray?

    /**
     * 1.3.46: crops a [size]×[size] square at ([left], [top]) out of the prepared
     * source, scales it to at most 512 px and stores it as the avatar. Clamps the
     * rectangle to the image, so an out-of-range value can never crash.
     */
    fun commitAvatar(left: Int, top: Int, size: Int): Boolean

    /** 1.3.46: drops the prepared source (crop cancelled or failed). */
    fun cancelAvatar()

    /**
     * N9: the stored avatar as encoded JPEG bytes, or null when none is set.
     *
     * Bytes instead of a bitmap keep this boundary Android-free: `:ui` decodes them
     * with Compose's own `decodeToImageBitmap`, so it still imports no `android.*`.
     */
    fun loadAvatar(): ByteArray?

    /**
     * U3 (N3): reads the picked image at [uri], flattens its alpha onto white, scales
     * it so the long edge is ≤2048 px and stores it as the **home backdrop**. Returns
     * false when the image cannot be decoded or written.
     */
    fun saveHomeBackground(uri: String): Boolean

    /** U3: the stored home backdrop (JPEG bytes), or null when none is set. */
    fun loadHomeBackground(): ByteArray?

    fun deleteHomeBackground()

    /** N9: deletes the stored avatar; a no-op when there is none. */
    fun deleteAvatar()

    // ---------- D6 (1.3.51): node images ----------

    /**
     * D6: decodes [uri] (EXIF applied, longest side capped at 1280 px), stores it as
     * a JPEG under `filesDir/node-images/<docId>/` and reports the stored size.
     * Blocks while decoding — call it off the main thread. Null when the image cannot
     * be opened. Bytes never cross this boundary: `:ui` reads them back through
     * [loadNodeImage] and decodes with Compose's own `decodeToImageBitmap`.
     */
    fun importNodeImage(docId: String, uri: String): NodeImage?

    /** D6: encoded JPEG bytes of one node image, or null when the file is gone. */
    fun loadNodeImage(docId: String, fileName: String): ByteArray?

    /**
     * D6 (1.3.52): a small **cached** JPEG preview (longest side 192 px) of one node
     * image, for the library thumbnails and the minimap. Decodes the full JPEG on
     * first use and caches the result next to it; null when the source is gone.
     * Blocks while decoding — call it off the main thread.
     */
    fun loadNodeImageThumbnail(docId: String, fileName: String): ByteArray?

    /**
     * D6: deletes files in the document's node-image folder that no node references.
     * Called when leaving the editor — deleting a node must not delete its file at
     * once, because undo has to be able to bring the image back.
     */
    fun sweepNodeImages(docId: String, usedFiles: Set<String>)

    /** D6: drops the whole folder (permanent document delete). */
    fun clearNodeImages(docId: String)

    // ---------- P6-2 / P6-4: model download & local import ----------

    /**
     * Public folder that finished files are copied into, e.g.
     * `下载/绘光/AI模型`. The user copies a file from one device to the other and
     * imports it there, so this is a user-facing string, not a raw path.
     */
    val modelFolderLabel: String

    /** True when every file of [spec] is on disk with the verified size. */
    fun modelReady(spec: ModelSpec): Boolean

    /**
     * 1.3.135 (D11): bytes missing from the model's **optional** files (0 = complete).
     * A ready OCR model can still be missing the 960 wide-line graph; the model page
     * offers 补充下载 for exactly this amount instead of re-downloading everything.
     */
    fun modelSupplementBytes(spec: ModelSpec): Long

    /** Free bytes on the volume that will hold the models (for the space pre-check). */
    fun modelFreeBytes(): Long

    /**
     * Starts a resumable download of every file of [spec]. Progress and the final
     * state come back through [listener] on the main thread. Files are verified by
     * size + SHA-256, then copied into [modelFolderLabel] for manual transfer.
     * Returns false when the same model is already transferring.
     */
    fun startModelDownload(spec: ModelSpec, listener: ModelTransferListener): Boolean

    /** Stops an in-flight download/import; the `.part` file is kept for resume. */
    fun cancelModelTransfer(modelId: String)

    /**
     * P6-4: copies user-picked files (`content://` URI strings) into the private
     * model folder and verifies them. Used when the file arrived from another
     * device instead of a download.
     */
    fun startModelImport(
        spec: ModelSpec,
        uris: List<String>,
        listener: ModelTransferListener,
    ): Boolean

    /** Re-copies an already-ready model into the public transfer folder. */
    fun saveModelToDownloads(spec: ModelSpec, listener: ModelTransferListener): Boolean

    /**
     * P6-4 fast path for the user's transfer workflow: imports the files that
     * already sit in [modelFolderLabel] (copied over from the other device).
     */
    fun startImportFromDownloads(spec: ModelSpec, listener: ModelTransferListener): Boolean

    /** Deletes the private copy only; the file in [modelFolderLabel] is kept. */
    fun removeModel(spec: ModelSpec)

    /**
     * P7-2 self-test: PP-OCRv6 Small on LiteRT (GPU FP32). Reports detector
     * statistics and per-line recognition text plus timings.
     */
    fun runPpOcrSelfTest(listener: (String) -> Unit): Boolean

    /**
     * P7-5 (`05` §8.22): LiteRT-LM self-test for the local vision model
     * (`filesDir/models/<modelId>/` — its `.litertlm` file; falls back to the copy
     * in `Download/绘光/AI模型/<modelId>/`). Reports load / time-to-first-token /
     * decode tokens-per-second and the sentence it produced. Debug page only —
     * the AI page is intentionally not wired to it yet.
     */
    fun runVlmSelfTest(modelId: String, listener: (String) -> Unit): Boolean

    /**
     * P7-4: reads the image behind a SAF/content [uri], runs the OCR model in
     * `filesDir/models/<modelId>/` and reports the recognised lines.
     * [backend] is "GPU" or "CPU" (fallback).
     */
    fun runOcrOnImage(uri: String, modelId: String, listener: (OcrImageResult) -> Unit): Boolean

    /**
     * P1.51: renders every page of a PDF (scanned documents have no text layer) to a
     * bitmap and runs the same OCR model per page. [onProgress] fires on the main
     * thread after each page; the final [OcrImageResult.text] has a blank line
     * between pages.
     */
    fun runOcrOnPdf(
        uri: String,
        modelId: String,
        onProgress: (done: Int, total: Int) -> Unit,
        listener: (OcrImageResult) -> Unit,
    ): Boolean

    /**
     * A1: the local **vision model** reads the image behind [uri] and streams
     * Markdown back. [onProgress] fires on the main thread with the accumulated
     * text as chunks arrive (the page shows it as live progress); [listener] fires
     * once with the final [VlmImageResult]. Whole-page reads take 20–35 s, so the
     * UI is a tap → progress → result flow, not a realtime input method.
     */
    fun runVlmOnImage(
        uri: String,
        modelId: String,
        onProgress: (partialText: String) -> Unit,
        listener: (VlmImageResult) -> Unit,
    ): Boolean

    /**
     * A1: the local vision model reads a picked **PDF** (first few pages rasterised
     * and fed as images) and streams Markdown back. Same streaming contract as
     * [runVlmOnImage]; the prompt asks for the page's hierarchy so a mind map can
     * be restored by 「导入至思维导图」.
     */
    fun runVlmOnPdf(
        uri: String,
        modelId: String,
        onProgress: (partialText: String) -> Unit,
        listener: (VlmImageResult) -> Unit,
    ): Boolean

    /**
     * P1.51 self-test: draws a Chinese page into a PDF and runs the page OCR over it
     * (the real entry starts at the system file picker, which cannot be automated).
     */
    fun runPdfOcrSelfTest(modelId: String, listener: (String) -> Unit): Boolean

    /**
     * P1.51: true when `models/<modelId>/` already holds the PP-OCRv6 graphs.
     *
     * A model copied in by hand (debug `run-as`, or the old P7 self-test) has no
     * `.installed` marker, so [modelReady] says "not downloaded" while the pipeline
     * runs fine. The AI page treats "marker **or** graphs present" as usable; the
     * loader still verifies every file's SHA-256 before running.
     */
    fun ocrModelPresent(modelId: String): Boolean

    /**
     * A1: true when a `.litertlm` VLM model is actually on disk for [modelId] —
     * either in the private `models/<id>/` folder or the transfer copy in
     * `Download/绘光/AI模型/<id>/`. Mirrors [ocrModelPresent]: the VLM self-test
     * falls back to the Downloads copy, so a model copied there by hand has no
     * `.installed` marker but still runs.
     */
    fun vlmModelPresent(modelId: String): Boolean

    /**
     * P8: text chat with a local **LiteRT-LM model** (`ModelRole.LLM`, or a VLM bundle
     * when [options] allow it).
     *
     * The platform keeps one engine + one conversation alive between turns (a
     * fresh load costs seconds to tens of seconds), so calling this again with the
     * same [modelId] continues the **same conversation**: the platform remembers
     * the history, the UI only sends the new user message. [onStatus] reports
     * coarse phases ("加载模型…" / "生成中…"); [onProgress] carries the accumulated
     * answer while it streams; [listener] fires once at the end. All callbacks are
     * on the main thread. Returns false when another reply is still running.
     */
    fun runLlmChat(
        modelId: String,
        prompt: String,
        options: LlmChatOptions = LlmChatOptions(),
        onStatus: (phase: String) -> Unit,
        onProgress: (partialText: String) -> Unit,
        listener: (LlmChatResult) -> Unit,
    ): Boolean

    /** P8: stops the streaming reply; the partial text is kept and reported. */
    fun stopLlmChat(): Boolean

    /** P8: forgets the conversation history (「新对话」); the loaded engine stays warm. */
    fun resetLlmChat()

    /**
     * P8: true when a `.litertlm` text model is on disk for [modelId] — private
     * `models/<id>/` first, then the transfer copy in `下载/绘光/AI模型/<id>/`.
     */
    fun llmModelPresent(modelId: String): Boolean

    /**
     * P1.51 D: tidies the transfer folder — flat files directly under
     * `Download/绘光/AI模型/` are matched to [specs] by size + SHA-256 and moved into
     * `<modelId>/`; exact duplicates are deleted. Unknown files are left alone.
     *
     * Both callbacks arrive on the main thread; the work (hash + copy) runs on a
     * worker thread and can take minutes for a folder with gigabytes in it.
     */
    fun organizeModelFolder(
        specs: List<ModelSpec>,
        onProgress: (String) -> Unit,
        listener: (String) -> Unit,
    ): Boolean

    /**
     * P1.56: whether the user granted 「所有文件访问」 (Settings → special app access).
     * Without it Android 13+ only lets the app see downloads it wrote itself, which
     * is why the old adb-pushed models could not be imported.
     */
    fun hasAllFilesAccess(): Boolean

    /**
     * Opens the system screen where the user grants [hasAllFilesAccess].
     * Returns true when it is already granted (nothing is opened).
     */
    fun requestAllFilesAccess(): Boolean

    /** P7-4: the recognised text is only useful if it can leave the dialog. */
    fun copyText(text: String): Boolean

    /**
     * 2026-12-09: opens [url] in the system browser — used by the model page's
     * 「打开下载页」 for models downloaded by hand (the user asked not to auto-download).
     * False when no handler is available.
     */
    fun openUrl(url: String): Boolean
}

/** One recognised text line (P7-4). */
data class OcrTextLine(val text: String, val score: Double?)

/** P7-4 OCR result for one picked image; P1.51 also for a whole PDF. */
data class OcrImageResult(
    val lines: List<OcrTextLine> = emptyList(),
    val totalMs: Double = 0.0,
    val backend: String = "",
    val width: Int = 0,
    val height: Int = 0,
    /** Pages actually OCR'd (1 for a single image). */
    val pages: Int = 1,
    /** Pages the source file has; greater than [pages] when a long PDF was cut off. */
    val pageTotal: Int = 1,
    /** Ready-to-show text (page breaks included). */
    val text: String = "",
    val error: String? = null,
)

/**
 * A1 (VLM 接进 AI 页): the local vision model reads one picked image and streams
 * Markdown back. [text] is the accumulated output; [done] is true on the final
 * callback; [error] is non-null when the model could not run. [totalMs] is wall
 * time in milliseconds, [backend] is "GPU" or "CPU".
 */
data class VlmImageResult(
    val text: String = "",
    val done: Boolean = false,
    val error: String? = null,
    val totalMs: Double = 0.0,
    val backend: String = "",
)

/**
 * 1.3.81: the knobs the 对话 page exposes. Everything here is per call so the
 * dedicated chat page can let the user change them at any time; the AI page's
 * 「文本整理」 tab passes a fixed conversion preset instead.
 *
 * Changing [maxContextTokens] or [allowVision] needs a new engine; changing the
 * sampler / [systemPrompt] / [maxOutputTokens] only rebuilds the conversation
 * (the loaded engine is reused). An empty [systemPrompt] means **no preset at
 * all** — the model's own chat template is all it gets.
 */
data class LlmChatOptions(
    val systemPrompt: String = "",
    val temperature: Double = 0.7,
    val topP: Double = 0.95,
    val topK: Int = 40,
    val maxOutputTokens: Int = 768,
    val maxContextTokens: Int = 4096,
    val enableThinking: Boolean = false,
    /** VLM bundles only: load with the vision backend (needed to send images). */
    val allowVision: Boolean = false,
    /**
     * VLM only: a picked `content://` image attached to **this** message. Decoded
     * and downscaled inside the platform; never crosses the boundary as a Bitmap.
     */
    val imageUri: String? = null,
)

/**
 * P8: one locally generated chat reply. [text] is the accumulated answer;
 * [done] is true when generation finished normally and [cancelled] is true when
 * the user pressed 「停止」 (the partial [text] is still valid). [loadMs] is 0 when
 * the model was already warm, [firstTokenMs] 0 when no token arrived.
 */
data class LlmChatResult(
    val text: String = "",
    val done: Boolean = false,
    val cancelled: Boolean = false,
    val error: String? = null,
    val totalMs: Double = 0.0,
    val firstTokenMs: Double = 0.0,
    val loadMs: Double = 0.0,
    val backend: String = "",
    val chunks: Int = 0,
)

/** P6-2: coarse stage of a model transfer. */
enum class ModelStage { DOWNLOADING, VERIFYING, EXPORTING, DONE, FAILED, CANCELLED }

/**
 * One progress sample. [downloadedBytes] / [totalBytes] are for the whole spec
 * (all files), so the UI can draw one bar per model.
 */
data class ModelTransfer(
    val modelId: String,
    val stage: ModelStage,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val fileIndex: Int = 0,
    val fileCount: Int = 0,
    val message: String = "",
)

fun interface ModelTransferListener {
    fun onUpdate(transfer: ModelTransfer)
}

/**
 * Outcome of an export. Exactly one of [path] / [error] is non-null.
 *
 * A path is the user-facing form `Download/绘光/<name>`; the UI may show it and
 * derive the actual file name with `substringAfterLast('/')` for sharing.
 */
/** One rendered page for [Platform.exportPdfPages] (A2 batch export). */
class PdfPage(val width: Int, val height: Int, val argb: IntArray)

data class ExportResult(
    val path: String? = null,
    val error: String? = null,
) {    val isSuccess: Boolean get() = path != null

    companion object {
        fun ok(path: String) = ExportResult(path = path)
        fun fail(error: String) = ExportResult(error = error)
    }
}

/**
 * 1.3.46 (D4): pixel size of the decoded avatar source waiting in the cache. Pure
 * data, so the crop screen in `:ui` can compute a source rectangle without ever
 * holding an `android.graphics.Bitmap`.
 */
data class AvatarSource(val width: Int, val height: Int)

/** Minimal key/value store so callers never touch `SharedPreferences`. */
interface Prefs {
    fun getInt(key: String, default: Int): Int
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getString(key: String, default: String): String
    fun putInt(key: String, value: Int)
    fun putBoolean(key: String, value: Boolean)
    fun putString(key: String, value: String)
}

/**
 * Device facts for the debug page. Plain data: the UI renders it without ever
 * importing `android.os`, and `:platform-android` fills it in.
 */
data class DeviceSnapshot(
    val totalMemory: String,
    val availableStorage: String,
    val abis: String,
    val smallestScreenWidthDp: Int,
    val isLowRamDevice: Boolean,
    val modelVerdict: String,
    val sdkInt: Int,
    val model: String,
    /** Same value as [totalMemory], numeric — model cards compare it to minRamGb. */
    val totalMemoryBytes: Long = 0L,
)

/**
 * The installed [Platform]. Defaults to [NoopPlatform] so previews and any code
 * path that runs before `MainActivity.onCreate` simply do nothing instead of
 * crashing; the real one is installed once, first thing in `onCreate`.
 */
object AppPlatform {
    private var impl: Platform = NoopPlatform

    val current: Platform get() = impl

    fun install(platform: Platform) {
        impl = platform
    }
}

private object NoopPlatform : Platform {
    override fun toast(message: String) = Unit
    override fun log(tag: String, message: String) = Unit
    override fun now(): Long = 0L
    override fun recentLog(maxLines: Int): String = ""
    override fun clearLog() = Unit
    override fun deviceLabel(): String = "unknown"
    override fun deviceSnapshot(memoryBudgetBytes: Long): DeviceSnapshot = DeviceSnapshot(
        totalMemory = "—",
        availableStorage = "—",
        abis = "—",
        smallestScreenWidthDp = 0,
        isLowRamDevice = false,
        modelVerdict = "—",
        sdkInt = 0,
        model = "unknown",
    )
    override fun copyLog(): Boolean = false
    override fun saveLog(): String? = null
    override fun exportText(fileName: String, mimeType: String, text: String): ExportResult =
        ExportResult.fail("当前平台不支持导出")

    override fun exportPng(fileName: String, width: Int, height: Int, argb: IntArray): ExportResult =
        ExportResult.fail("当前平台不支持导出")

    override fun exportPdf(
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String,
        date: String,
    ): ExportResult = ExportResult.fail("当前平台不支持导出")

    override fun exportPdfPages(fileName: String, pages: List<PdfPage>): ExportResult =
        ExportResult.fail("当前平台不支持导出")

    override fun exportTextInFolder(folder: String, fileName: String, mimeType: String, text: String): ExportResult =
        ExportResult.fail("当前平台不支持导出")

    override fun exportPdfInFolder(
        folder: String,
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String,
        date: String,
    ): ExportResult = ExportResult.fail("当前平台不支持导出")

    override fun exportBytes(fileName: String, mimeType: String, bytes: ByteArray): ExportResult =
        ExportResult.fail("当前平台不支持导出")

    override fun readTextFromUri(uri: String): String? = null

    override fun readBytesFromUri(uri: String): ByteArray? = null

    override fun readClipboard(): String? = null

    override fun readDocx(uri: String): String? = null

    override fun readPdf(uri: String): PdfExtract = PdfExtract(error = "当前平台不支持读取 PDF")

    override fun shareExport(fileName: String, mimeType: String): Boolean = false
    override fun readText(name: String): String? = null
    override fun writeText(name: String, text: String) = Unit
    override fun listTextFiles(): List<String> = emptyList()
    override fun deleteText(name: String) = Unit
    override fun prefs(name: String): Prefs = NoopPrefs
    override fun prepareAvatar(uri: String): AvatarSource? = null
    override fun avatarSourceBytes(): ByteArray? = null
    override fun commitAvatar(left: Int, top: Int, size: Int): Boolean = false
    override fun cancelAvatar() = Unit
    override fun loadAvatar(): ByteArray? = null
    override fun deleteAvatar() = Unit
    override fun saveHomeBackground(uri: String): Boolean = false
    override fun loadHomeBackground(): ByteArray? = null
    override fun deleteHomeBackground() = Unit

    override fun importNodeImage(docId: String, uri: String): NodeImage? = null
    override fun loadNodeImage(docId: String, fileName: String): ByteArray? = null
    override fun loadNodeImageThumbnail(docId: String, fileName: String): ByteArray? = null
    override fun sweepNodeImages(docId: String, usedFiles: Set<String>) = Unit
    override fun clearNodeImages(docId: String) = Unit

    override val modelFolderLabel: String = ""
    override fun modelReady(spec: ModelSpec): Boolean = false
    override fun modelSupplementBytes(spec: ModelSpec): Long = 0L
    override fun modelFreeBytes(): Long = 0L
    override fun startModelDownload(
        spec: ModelSpec,
        listener: ModelTransferListener,
    ): Boolean {
        listener.onUpdate(
            ModelTransfer(spec.id, ModelStage.FAILED, totalBytes = spec.totalBytes, message = "当前平台不支持下载"),
        )
        return false
    }

    override fun cancelModelTransfer(modelId: String) = Unit
    override fun startModelImport(
        spec: ModelSpec,
        uris: List<String>,
        listener: ModelTransferListener,
    ): Boolean {
        listener.onUpdate(
            ModelTransfer(spec.id, ModelStage.FAILED, totalBytes = spec.totalBytes, message = "当前平台不支持导入"),
        )
        return false
    }

    override fun saveModelToDownloads(
        spec: ModelSpec,
        listener: ModelTransferListener,
    ): Boolean {
        listener.onUpdate(
            ModelTransfer(spec.id, ModelStage.FAILED, totalBytes = spec.totalBytes, message = "当前平台不支持导出"),
        )
        return false
    }

    override fun startImportFromDownloads(
        spec: ModelSpec,
        listener: ModelTransferListener,
    ): Boolean {
        listener.onUpdate(
            ModelTransfer(spec.id, ModelStage.FAILED, totalBytes = spec.totalBytes, message = "当前平台不支持导入"),
        )
        return false
    }

    override fun removeModel(spec: ModelSpec) = Unit

    override fun runPpOcrSelfTest(listener: (String) -> Unit): Boolean {
        listener("当前平台不支持 PP-OCR 自检")
        return false
    }

    override fun runVlmSelfTest(modelId: String, listener: (String) -> Unit): Boolean {
        listener("当前平台不支持 VLM 自检")
        return false
    }

    override fun runOcrOnImage(uri: String, modelId: String, listener: (OcrImageResult) -> Unit): Boolean {
        listener(OcrImageResult(error = "当前平台不支持图片识别"))
        return false
    }

    override fun runOcrOnPdf(
        uri: String,
        modelId: String,
        onProgress: (done: Int, total: Int) -> Unit,
        listener: (OcrImageResult) -> Unit,
    ): Boolean {
        listener(OcrImageResult(error = "当前平台不支持 PDF 识别"))
        return false
    }

    override fun runVlmOnImage(
        uri: String,
        modelId: String,
        onProgress: (partialText: String) -> Unit,
        listener: (VlmImageResult) -> Unit,
    ): Boolean {
        listener(VlmImageResult(error = "当前平台不支持视觉识别"))
        return false
    }

    override fun runVlmOnPdf(
        uri: String,
        modelId: String,
        onProgress: (partialText: String) -> Unit,
        listener: (VlmImageResult) -> Unit,
    ): Boolean {
        listener(VlmImageResult(error = "当前平台不支持视觉识别"))
        return false
    }

    override fun runPdfOcrSelfTest(modelId: String, listener: (String) -> Unit): Boolean {
        listener("当前平台不支持 PDF 识别自检")
        return false
    }

    override fun ocrModelPresent(modelId: String): Boolean = false

    override fun vlmModelPresent(modelId: String): Boolean = false

    override fun runLlmChat(
        modelId: String,
        prompt: String,
        options: LlmChatOptions,
        onStatus: (phase: String) -> Unit,
        onProgress: (partialText: String) -> Unit,
        listener: (LlmChatResult) -> Unit,
    ): Boolean {
        listener(LlmChatResult(error = "当前平台不支持文本对话"))
        return false
    }

    override fun stopLlmChat(): Boolean = false

    override fun resetLlmChat() = Unit

    override fun llmModelPresent(modelId: String): Boolean = false

    override fun organizeModelFolder(
        specs: List<ModelSpec>,
        onProgress: (String) -> Unit,
        listener: (String) -> Unit,
    ): Boolean {
        listener("当前平台不支持整理模型目录")
        return false
    }

    override fun hasAllFilesAccess(): Boolean = false

    override fun requestAllFilesAccess(): Boolean = false

    override fun copyText(text: String): Boolean = false

    override fun openUrl(url: String): Boolean = false
}

private object NoopPrefs : Prefs {
    override fun getInt(key: String, default: Int) = default
    override fun getBoolean(key: String, default: Boolean) = default
    override fun getString(key: String, default: String) = default
    override fun putInt(key: String, value: Int) = Unit
    override fun putBoolean(key: String, value: Boolean) = Unit
    override fun putString(key: String, value: String) = Unit
}
