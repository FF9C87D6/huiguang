package com.huiguang.mindmap.platform

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.content.SharedPreferences
import android.provider.Settings
import java.io.File
import android.widget.Toast
import com.huiguang.mindmap.ai.ModelSpec
import com.huiguang.mindmap.domain.NodeImage
import com.huiguang.mindmap.util.DeviceSnapshot
import com.huiguang.mindmap.util.ExportResult
import com.huiguang.mindmap.util.LlmChatResult
import com.huiguang.mindmap.util.ModelTransferListener
import com.huiguang.mindmap.util.OcrImageResult
import com.huiguang.mindmap.util.Platform
import com.huiguang.mindmap.util.Prefs
import com.huiguang.mindmap.util.VlmImageResult

/**
 * 1.3.111: ceiling for a picked document read as raw bytes (`.xmind`). Well above any
 * real mind-map file, low enough that a mistaken pick cannot exhaust the heap.
 */
private const val MAX_IMPORT_BYTES = 64 * 1024 * 1024

/**
 * Android implementation of [Platform]. This folder is the only place besides
 * `util/LogRecorder` that may touch the Android runtime for app services; `ui/`
 * and `domain/` talk to the interface instead.
 */
class AndroidPlatform(context: Context) : Platform {

    private val appContext: Context = context.applicationContext

    override fun toast(message: String) {
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }

    override fun log(tag: String, message: String) {
        LogRecorder.i(tag, message)
    }

    override fun now(): Long = SystemClock.uptimeMillis()

    override fun recentLog(maxLines: Int): String = LogRecorder.recent(maxLines)

    override fun clearLog() {
        LogRecorder.clear()
    }

    override fun deviceLabel(): String = "SDK_INT=${Build.VERSION.SDK_INT} · ${Build.MODEL}"

    override fun deviceSnapshot(memoryBudgetBytes: Long): DeviceSnapshot =
        readDeviceSnapshot(appContext, memoryBudgetBytes)

    override fun copyLog(): Boolean = LogRecorder.copyToClipboard(appContext)

    override fun saveLog(): String? = LogRecorder.saveToDownloads(appContext)

    override fun exportText(fileName: String, mimeType: String, text: String): ExportResult =
        ExportWriter.saveText(appContext, fileName, mimeType, text)

    override fun exportTextInFolder(folder: String, fileName: String, mimeType: String, text: String): ExportResult =
        ExportWriter.saveTextInFolder(appContext, folder, fileName, mimeType, text)

    override fun exportPng(fileName: String, width: Int, height: Int, argb: IntArray): ExportResult =
        ExportWriter.savePng(appContext, fileName, width, height, argb)

    override fun exportBytes(fileName: String, mimeType: String, bytes: ByteArray): ExportResult =
        ExportWriter.saveBytes(appContext, fileName, mimeType, bytes)

    override fun exportPdfPages(fileName: String, pages: List<com.huiguang.mindmap.util.PdfPage>): ExportResult =
        ExportWriter.savePdfPages(appContext, fileName, pages)

    override fun readTextFromUri(uri: String): String? = runCatching {
        appContext.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        }
    }.getOrNull()

    /**
     * 1.3.111: raw bytes for the XMind reader (zip). Capped at [MAX_IMPORT_BYTES]:
     * an `.xmind` is a few MB at most, and a wrong pick must not try to pull a
     * whole video into a ByteArray on a phone.
     */
    override fun readBytesFromUri(uri: String): ByteArray? = runCatching {
        appContext.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(chunk)
                if (read <= 0) break
                if (out.size() + read > MAX_IMPORT_BYTES) return@use null
                out.write(chunk, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()

    /** 1.3.111: clipboard text for home 「导入 → 粘贴文本」. Foreground-only on 13+. */
    override fun readClipboard(): String? = runCatching {
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip ?: return@runCatching null
        if (clip.itemCount == 0) return@runCatching null
        val text = clip.getItemAt(0).coerceToText(appContext)?.toString()
        text?.takeIf { it.isNotBlank() }
    }.getOrNull()

    override fun readDocx(uri: String): String? = DocxTextReader.extract(appContext, uri)

    override fun readPdf(uri: String): com.huiguang.mindmap.util.PdfExtract =
        PdfTextReader.read(appContext, uri)

    override fun exportPdf(
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String,
        date: String,
    ): ExportResult = ExportWriter.savePdf(appContext, fileName, width, height, argb, title, date)

    override fun exportPdfInFolder(
        folder: String,
        fileName: String,
        width: Int,
        height: Int,
        argb: IntArray,
        title: String,
        date: String,
    ): ExportResult =
        ExportWriter.savePdfInFolder(appContext, folder, fileName, width, height, argb, title, date)

    override fun shareExport(fileName: String, mimeType: String): Boolean =
        ExportWriter.share(appContext, fileName, mimeType)

    override fun readText(name: String): String? = runCatching {
        File(appContext.filesDir, name).takeIf { it.exists() }?.readText()
    }.getOrNull()

    override fun writeText(name: String, text: String) {
        // Atomic replace: a crash halfway through must never leave a truncated file,
        // otherwise a single bad write could eat the user's whole library.
        runCatching {
            val target = File(appContext.filesDir, name)
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "$name.tmp")
            if (tmp.exists()) tmp.delete()
            tmp.writeText(text)
            if (!tmp.renameTo(target)) {
                // POSIX rename replaces atomically; this branch is the last resort for
                // filesystems that refuse to rename over an existing file.
                target.delete()
                if (!tmp.renameTo(target)) tmp.delete()
            }
        }
    }

    override fun listTextFiles(): List<String> =
        appContext.filesDir.listFiles()
            ?.filter { it.isFile }
            ?.map { it.name }
            .orEmpty()

    override fun deleteText(name: String) {
        runCatching { File(appContext.filesDir, name).delete() }
    }

    override fun prefs(name: String): Prefs =
        AndroidPrefs(appContext.getSharedPreferences(name, Context.MODE_PRIVATE))

    // N9 (本地名片): one private JPEG; decoding/cropping stays in ProfileStore so
    // `:ui` can keep using Compose's own decoder on the returned bytes.
    // 1.3.46: prepare (decode → cache) → commit (crop the chosen square) is two calls,
    // so the crop screen never needs a Bitmap across the boundary.
    override fun prepareAvatar(uri: String): com.huiguang.mindmap.util.AvatarSource? =
        ProfileStore.prepare(appContext, uri)

    override fun avatarSourceBytes(): ByteArray? = ProfileStore.sourceBytes(appContext)

    override fun commitAvatar(left: Int, top: Int, size: Int): Boolean =
        ProfileStore.commit(appContext, left, top, size)

    override fun cancelAvatar() = ProfileStore.cancel(appContext)

    override fun loadAvatar(): ByteArray? = ProfileStore.load(appContext)

    override fun deleteAvatar() = ProfileStore.delete(appContext)

    // ---------- U3 (N3): home backdrop ----------

    override fun saveHomeBackground(uri: String): Boolean =
        HomeBackgroundStore.save(appContext, uri)

    override fun loadHomeBackground(): ByteArray? = HomeBackgroundStore.load(appContext)

    override fun deleteHomeBackground() = HomeBackgroundStore.delete(appContext)

    // ---------- D6 (1.3.51): node images ----------

    override fun importNodeImage(docId: String, uri: String): NodeImage? =
        NodeImageStore.importImage(appContext, docId, uri)

    override fun loadNodeImage(docId: String, fileName: String): ByteArray? =
        NodeImageStore.load(appContext, docId, fileName)

    override fun loadNodeImageThumbnail(docId: String, fileName: String): ByteArray? =
        NodeImageStore.loadThumbnail(appContext, docId, fileName)

    override fun sweepNodeImages(docId: String, usedFiles: Set<String>) =
        NodeImageStore.sweep(appContext, docId, usedFiles)

    override fun clearNodeImages(docId: String) = NodeImageStore.clear(appContext, docId)

    // P6-2 / P6-4: model download + local import live in ModelStore; the UI only
    // sees the plain-data listener in :core.
    override val modelFolderLabel: String get() = ModelStore.folderLabel()

    override fun modelReady(spec: ModelSpec): Boolean = ModelStore.ready(appContext, spec)

    override fun modelSupplementBytes(spec: ModelSpec): Long =
        ModelStore.supplementBytes(appContext, spec)

    override fun modelFreeBytes(): Long = ModelStore.freeBytes(appContext)

    override fun startModelDownload(spec: ModelSpec, listener: ModelTransferListener): Boolean =
        ModelStore.startDownload(appContext, spec, listener)

    override fun cancelModelTransfer(modelId: String) = ModelStore.cancel(modelId)

    override fun startModelImport(
        spec: ModelSpec,
        uris: List<String>,
        listener: ModelTransferListener,
    ): Boolean = ModelStore.startImport(appContext, spec, uris, listener)

    override fun saveModelToDownloads(
        spec: ModelSpec,
        listener: ModelTransferListener,
    ): Boolean = ModelStore.startSaveToDownloads(appContext, spec, listener)

    override fun startImportFromDownloads(
        spec: ModelSpec,
        listener: ModelTransferListener,
    ): Boolean = ModelStore.startImportFromDownloads(appContext, spec, listener)

    override fun removeModel(spec: ModelSpec) = ModelStore.remove(appContext, spec)

    override fun runPpOcrSelfTest(listener: (String) -> Unit): Boolean {
        PpOcrSelfTest.run(appContext, listener)
        return true
    }

    override fun runVlmSelfTest(modelId: String, listener: (String) -> Unit): Boolean =
        VlmSelfTest.run(appContext, modelId, listener)

    override fun runOcrOnImage(uri: String, modelId: String, listener: (OcrImageResult) -> Unit): Boolean =
        ImageOcr.run(appContext, uri, modelId, listener)

    override fun runVlmOnImage(
        uri: String,
        modelId: String,
        onProgress: (partialText: String) -> Unit,
        listener: (VlmImageResult) -> Unit,
    ): Boolean = VlmImage.run(appContext, uri, modelId, onProgress, listener)

    override fun runVlmOnPdf(
        uri: String,
        modelId: String,
        onProgress: (partialText: String) -> Unit,
        listener: (VlmImageResult) -> Unit,
    ): Boolean = VlmImage.runPdf(appContext, uri, modelId, onProgress, listener)

    override fun runOcrOnPdf(
        uri: String,
        modelId: String,
        onProgress: (done: Int, total: Int) -> Unit,
        listener: (OcrImageResult) -> Unit,
    ): Boolean = PdfOcr.run(appContext, uri, modelId, onProgress, listener)

    override fun runPdfOcrSelfTest(modelId: String, listener: (String) -> Unit): Boolean {
        PdfOcrSelfTest.run(appContext, modelId, listener)
        return true
    }

    override fun ocrModelPresent(modelId: String): Boolean =
        modelId.isNotBlank() &&
            ImageOcr.modelFilesPresent(ImageOcr.modelDir(appContext, modelId))

    override fun vlmModelPresent(modelId: String): Boolean =
        modelId.isNotBlank() && VlmSelfTest.isPresent(appContext, modelId)

    // P8: text chat. The engine/conversation cache lives in LlmChat so a second
    // message does not pay the multi-second load again.
    override fun runLlmChat(
        modelId: String,
        prompt: String,
        options: com.huiguang.mindmap.util.LlmChatOptions,
        onStatus: (phase: String) -> Unit,
        onProgress: (partialText: String) -> Unit,
        listener: (LlmChatResult) -> Unit,
    ): Boolean = LlmChat.run(appContext, modelId, prompt, options, onStatus, onProgress, listener)

    override fun stopLlmChat(): Boolean = LlmChat.stop()

    override fun resetLlmChat() = LlmChat.reset()

    override fun llmModelPresent(modelId: String): Boolean =
        modelId.isNotBlank() && LlmChat.isPresent(appContext, modelId)

    override fun organizeModelFolder(
        specs: List<ModelSpec>,
        onProgress: (String) -> Unit,
        listener: (String) -> Unit,
    ): Boolean = ModelStore.organize(appContext, specs, onProgress, listener)

    override fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    override fun requestAllFilesAccess(): Boolean {
        if (hasAllFilesAccess()) return true
        val perApp = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            .setData(Uri.parse("package:${appContext.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { appContext.startActivity(perApp) }.isSuccess) return false
        val allApps = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(allApps) }
        return false
    }

    override fun copyText(text: String): Boolean = runCatching {
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("绘光", text))
        true
    }.getOrDefault(false)

    override fun openUrl(url: String): Boolean = runCatching {
        if (url.isBlank()) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
        true
    }.getOrDefault(false)
}

private class AndroidPrefs(private val prefs: SharedPreferences) : Prefs {
    override fun getInt(key: String, default: Int): Int = prefs.getInt(key, default)

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    override fun getString(key: String, default: String): String = prefs.getString(key, default).orEmpty()

    override fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
}
