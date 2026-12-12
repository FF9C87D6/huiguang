package com.huiguang.mindmap.platform

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.huiguang.mindmap.ai.ModelFile
import com.huiguang.mindmap.ai.ModelSpec
import com.huiguang.mindmap.util.ModelStage
import com.huiguang.mindmap.util.ModelTransfer
import com.huiguang.mindmap.util.ModelTransferListener
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * P6-2 / P6-4: resumable model download + local import.
 *
 * Layout:
 * ```
 * filesDir/models/<id>/<file>            verified file (what the runtime will load)
 * filesDir/models/<id>/<file>.part       bytes downloaded so far (Range resume reads this)
 * filesDir/models/<id>/.installed        written only after every sha256 matched
 * Download/绘光/AI模型/<file>             copy for manual transfer to the other device
 * ```
 *
 * Design choices:
 *  - `HttpURLConnection` instead of okhttp: this module must keep resolving offline
 *    (okhttp in `:platform-android` would pull an uncached okio/stdlib line).
 *  - downloads run on a plain daemon thread, not WorkManager: the user watches the
 *    page while 3.4 GB comes down, and WorkManager + notifications would add a
 *    permission prompt for no gain in this round. The `.part` + `.installed` files
 *    make a future WorkManager wrapper a drop-in change.
 *  - every byte is SHA-256 checked before it becomes "ready"; a bad mirror can be
 *    detected without trusting Content-Length alone.
 */
object ModelStore {

    private const val PUBLIC_FOLDER = "绘光/AI模型"
    private const val BUFFER = 256 * 1024
    private const val UA = "Huiguang/1.0 (Android)"

    private val main = Handler(Looper.getMainLooper())
    private val jobs = ConcurrentHashMap<String, AtomicBoolean>()

    // ---------- status ----------

    fun ready(context: Context, spec: ModelSpec): Boolean {
        // 1.3.76: a complete file is usable even without `.installed`. Big models
        // imported by hand (or an import interrupted after the rename, before the
        // marker) used to show 「未下载」 on the model page while the AI page could
        // already run them — the AI page only needs the file. Size is still checked;
        // downloads/imports verify SHA before they get here.
        // 1.3.135 (D11): **optional** files do not gate readiness — the 960 rec graph
        // only widens long lines, so an install that predates it stays usable.
        val required = spec.files.filterNot { it.optional }
        val filesOk = required.all { present(context, spec, it) }
        if (!filesOk) return false
        return required.isNotEmpty()
    }

    /** True when this file is on disk at the expected size. */
    private fun present(context: Context, spec: ModelSpec, file: ModelFile): Boolean {
        val f = File(dir(context, spec.id), file.name)
        return f.isFile && (file.sizeBytes <= 0 || f.length() == file.sizeBytes)
    }

    /**
     * 1.3.135 (D11): bytes still missing from **optional** files. The model page uses
     * this to offer 「补充宽行识别包」 on an already-ready model; 0 = nothing to add.
     */
    fun supplementBytes(context: Context, spec: ModelSpec): Long = spec.files
        .filter { it.optional }
        .sumOf { if (present(context, spec, it)) 0L else it.sizeBytes }

    fun freeBytes(context: Context): Long = runCatching {
        StatFs(context.filesDir.absolutePath).availableBytes
    }.getOrDefault(0L)

    /** "下载/绘光/AI模型" — what the UI shows. */
    fun folderLabel(): String = "下载/$PUBLIC_FOLDER"

    /**
     * P1.51 round 2: every model gets its own subfolder under [PUBLIC_FOLDER].
     *
     * Flat copies used to collide: `characters.json` (and mmproj files with the same
     * name) from two models overwrote each other, and one-click import then fed the
     * wrong file. `models/<id>/` also makes "copy this model to the other device"
     * unambiguous.
     */
    fun modelFolderLabel(spec: ModelSpec): String = "${folderLabel()}/${spec.id}"

    private fun publicRelative(spec: ModelSpec): String =
        "${Environment.DIRECTORY_DOWNLOADS}/$PUBLIC_FOLDER/${spec.id}"

    private fun dir(context: Context, id: String): File =
        File(context.filesDir, "models/$id").apply { mkdirs() }

    // ---------- download ----------

    fun startDownload(context: Context, spec: ModelSpec, listener: ModelTransferListener): Boolean {
        val flag = AtomicBoolean(false)
        if (jobs.putIfAbsent(spec.id, flag) != null) return false
        Thread({
            try {
                downloadBlocking(context, spec, flag, listener)
            } catch (_: Cancelled) {
                emit(listener, spec, ModelStage.CANCELLED, message = "已暂停，可继续")
            } catch (e: Exception) {
                emit(listener, spec, ModelStage.FAILED, message = friendly(e))
            } finally {
                jobs.remove(spec.id)
            }
        }, "model-download-${spec.id}").apply { isDaemon = true }.start()
        return true
    }

    fun cancel(modelId: String) {
        jobs[modelId]?.set(true)
    }

    private fun downloadBlocking(
        context: Context,
        spec: ModelSpec,
        flag: AtomicBoolean,
        listener: ModelTransferListener,
    ) {
        // 1.3.135 (D11): decide by what is actually missing rather than by `ready` —
        // an already-ready model can still be missing the optional 960 graph, and
        // 「补充宽行识别包」 must go through this same path. Per-file skip below keeps
        // the other 34 MB untouched.
        val pending = spec.files.filterNot { present(context, spec, it) }
        if (pending.isEmpty()) {
            emit(listener, spec, ModelStage.DONE, spec.totalBytes, message = "已就绪")
            return
        }
        val dir = dir(context, spec.id)
        val missing = pending.sumOf { it.sizeBytes }
        val need = (missing * 1.15).toLong()
        val free = freeBytes(context)
        if (need > 0 && free < need) {
            throw IllegalStateException(
                "空间不足：还需要 ${formatSize(need - free)}（模型约 ${formatSize(missing)}）",
            )
        }

        var doneBytes = 0L
        emit(listener, spec, ModelStage.DOWNLOADING, 0L, message = "准备下载")

        spec.files.forEachIndexed { index, file ->
            checkCancelled(flag)
            val target = File(dir, file.name)
            if (target.isFile && target.length() == file.sizeBytes && verifyFile(target, file, flag) { }) {
                doneBytes += file.sizeBytes
                emit(listener, spec, ModelStage.DOWNLOADING, doneBytes)
                return@forEachIndexed
            }
            if (target.exists()) target.delete()
            downloadOne(context, spec, file, index, doneBytes, flag, listener)
            doneBytes += file.sizeBytes
            emit(listener, spec, ModelStage.DOWNLOADING, doneBytes)
        }

        writeMarker(context, spec)
        emit(listener, spec, ModelStage.EXPORTING, spec.totalBytes, message = "复制到 ${folderLabel()}")
        val copyError = copyAllToPublic(context, spec)
        emit(
            listener, spec, ModelStage.DONE, spec.totalBytes,
            message = copyError ?: "已就绪，已保存到 ${folderLabel()}",
        )
    }

    private fun downloadOne(
        context: Context,
        spec: ModelSpec,
        file: ModelFile,
        index: Int,
        baseBytes: Long,
        flag: AtomicBoolean,
        listener: ModelTransferListener,
    ) {
        val dir = dir(context, spec.id)
        val part = File(dir, file.name + ".part")
        val target = File(dir, file.name)
        val sources = listOf(file.url, file.mirrorUrl).filter { it.isNotBlank() }.distinct()
        var lastError: Exception? = null

        for ((sourceIndex, url) in sources.withIndex()) {
            checkCancelled(flag)
            try {
                if (part.exists() && part.length() > file.sizeBytes) part.delete()
                fetch(
                    url = url,
                    part = part,
                    expected = file.sizeBytes,
                    baseBytes = baseBytes,
                    spec = spec,
                    file = file,
                    index = index,
                    flag = flag,
                    listener = listener,
                )
                if (part.length() != file.sizeBytes) {
                    part.delete()
                    throw IllegalStateException("大小不符（${part.length()} / ${file.sizeBytes}）")
                }
                emit(listener, spec, ModelStage.VERIFYING, baseBytes, message = "校验 ${file.name}")
                if (!verifyFile(part, file, flag) { hashed ->
                        emit(
                            listener, spec, ModelStage.VERIFYING,
                            baseBytes + hashed,
                            message = "校验 ${file.name}",
                        )
                    }) {
                    part.delete()
                    throw IllegalStateException("SHA-256 不符：${file.name}")
                }
                if (!part.renameTo(target)) {
                    copyFile(part, target)
                    part.delete()
                }
                return
            } catch (e: Cancelled) {
                throw e
            } catch (e: Exception) {
                lastError = e
                // A content problem is not resumable; a network problem leaves `.part`
                // so the next tap resumes instead of starting over.
                if (sourceIndex == sources.lastIndex || isContentError(e)) part.delete()
            }
        }
        throw lastError ?: IllegalStateException("没有可用下载源")
    }

    private fun fetch(
        url: String,
        part: File,
        expected: Long,
        baseBytes: Long,
        spec: ModelSpec,
        file: ModelFile,
        index: Int,
        flag: AtomicBoolean,
        listener: ModelTransferListener,
    ) {
        var resume = if (part.exists()) part.length() else 0L
        if (resume > expected) {
            part.delete()
            resume = 0
        }

        var connection: HttpURLConnection? = null
        var current = url
        var code = 0
        for (hop in 0 until 6) {
            checkCancelled(flag)
            connection = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "*/*")
                if (resume > 0) setRequestProperty("Range", "bytes=$resume-")
            }
            code = connection.responseCode
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                connection = null
                if (location.isNullOrBlank()) throw IllegalStateException("HTTP_$code")
                current = URL(URL(current), location).toString()
                continue
            }
            break
        }
        val conn = connection ?: throw IllegalStateException("重定向异常")
        try {
            if (code != 200 && code != 206) throw IllegalStateException("HTTP_$code")
            val type = conn.contentType.orEmpty().lowercase(Locale.US)
            if (type.contains("text/html")) throw IllegalStateException("下载源返回网页，可能已失效")
            if (resume > 0 && code == 200) resume = 0

            var written = resume
            var lastEmit = 0L
            var lastPercent = -1
            FileOutputStream(part, resume > 0).use { out ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        checkCancelled(flag)
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        val percent = ((baseBytes + written) * 100 / spec.totalBytes).toInt()
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (percent != lastPercent && now - lastEmit > 200) {
                            lastPercent = percent
                            lastEmit = now
                            emit(
                                listener, spec, ModelStage.DOWNLOADING,
                                baseBytes + written,
                                index + 1, spec.files.size,
                                "${file.name} $percent%",
                            )
                        }
                    }
                }
            }
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun verifyFile(
        file: File,
        spec: ModelFile,
        flag: AtomicBoolean,
        onProgress: (Long) -> Unit,
    ): Boolean {
        // 2026-12-09: a "link only" model (spec from the catalog has size 0 / empty
        // SHA because the exact spec is not verified yet) is accepted as-is.
        if (spec.sizeBytes > 0 && file.length() != spec.sizeBytes) return false
        if (spec.sha256.isEmpty()) {
            onProgress(file.length())
            return true
        }
        val digest = MessageDigest.getInstance("SHA-256")
        var hashed = 0L
        var lastEmit = 0L
        FileInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                checkCancelled(flag)
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
                hashed += n
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastEmit > 500) {
                    lastEmit = now
                    onProgress(hashed)
                }
            }
        }
        onProgress(spec.sizeBytes)
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        return actual.equals(spec.sha256, ignoreCase = true)
    }

    // ---------- local import ----------

    fun startImport(
        context: Context,
        spec: ModelSpec,
        uris: List<String>,
        listener: ModelTransferListener,
    ): Boolean {
        val flag = AtomicBoolean(false)
        if (jobs.putIfAbsent(spec.id, flag) != null) return false
        Thread({
            try {
                importBlocking(context, spec, uris, flag, listener)
            } catch (_: Cancelled) {
                emit(listener, spec, ModelStage.CANCELLED, message = "已取消导入")
            } catch (e: Exception) {
                emit(listener, spec, ModelStage.FAILED, message = friendly(e))
            } finally {
                jobs.remove(spec.id)
            }
        }, "model-import-${spec.id}").apply { isDaemon = true }.start()
        return true
    }

    /**
     * Imports the copies already in `Download/绘光/AI模型` — the file the user
     * carried over from the other device. No file picker, one tap.
     */
    fun startImportFromDownloads(
        context: Context,
        spec: ModelSpec,
        listener: ModelTransferListener,
    ): Boolean {
        val flag = AtomicBoolean(false)
        if (jobs.putIfAbsent(spec.id, flag) != null) return false
        Thread({
            try {
                val uris = spec.files.map { file ->
                    checkCancelled(flag)
                    findPublicUri(context, spec, file.name)
                        ?: throw IllegalStateException(
                            "「${modelFolderLabel(spec)}」里找不到 ${file.name}；" +
                                "旧版平铺目录「${folderLabel()}」也找过了。如果文件明明在，" +
                                "那是 Android 不让绘光读别的应用写入的下载文件，" +
                                "请用「选择文件…」选一次",
                        )
                }
                importBlocking(context, spec, uris.map { it.toString() }, flag, listener)
            } catch (_: Cancelled) {
                emit(listener, spec, ModelStage.CANCELLED, message = "已取消导入")
            } catch (e: Exception) {
                emit(listener, spec, ModelStage.FAILED, message = friendly(e))
            } finally {
                jobs.remove(spec.id)
            }
        }, "model-import-downloads-${spec.id}").apply { isDaemon = true }.start()
        return true
    }

    /** Deletes the private copy; the transfer copy in Downloads is left alone. */
    fun remove(context: Context, spec: ModelSpec) {
        jobs[spec.id]?.set(true)
        File(context.filesDir, "models/${spec.id}").deleteRecursively()
    }

    private fun importBlocking(
        context: Context,
        spec: ModelSpec,
        uris: List<String>,
        flag: AtomicBoolean,
        listener: ModelTransferListener,
    ) {
        val resolver = context.contentResolver
        val matched = LinkedHashMap<String, Uri>() // spec file name -> content uri
        val unknown = mutableListOf<String>()
        for (raw in uris) {
            checkCancelled(flag)
            val uri = Uri.parse(raw)
            val displayName = queryName(context, uri)
            val file = spec.files.firstOrNull { it.name.equals(displayName, ignoreCase = true) }
                ?: spec.files.singleOrNull()
                ?: run {
                    unknown += displayName ?: raw
                    null
                }
            if (file != null) matched[file.name] = uri
        }
        if (unknown.isNotEmpty()) {
            throw IllegalStateException("文件不属于该模型：${unknown.joinToString("、")}")
        }
        val missing = spec.files.filter { it.name !in matched }
        if (missing.isNotEmpty()) {
            throw IllegalStateException("还缺：${missing.joinToString("、") { it.name }}")
        }

        val dir = dir(context, spec.id)
        var doneBytes = 0L
        emit(listener, spec, ModelStage.DOWNLOADING, 0L, message = "准备导入")
        spec.files.forEachIndexed { index, file ->
            checkCancelled(flag)
            val target = File(dir, file.name)
            if (target.isFile && (file.sizeBytes <= 0 || target.length() == file.sizeBytes) &&
                verifyFile(target, file, flag) { }
            ) {
                doneBytes += file.sizeBytes
                return@forEachIndexed
            }
            val part = File(dir, file.name + ".part")
            val uri = matched.getValue(file.name)
            copyUri(context, uri, part, doneBytes, index, spec, file, flag, listener)
            if (file.sizeBytes > 0 && part.length() != file.sizeBytes) {
                part.delete()
                throw IllegalStateException("${file.name} 大小不符（${part.length()} / ${file.sizeBytes}）")
            }
            emit(listener, spec, ModelStage.VERIFYING, doneBytes, message = "校验 ${file.name}")
            if (!verifyFile(part, file, flag) { hashed ->
                    emit(listener, spec, ModelStage.VERIFYING, doneBytes + hashed, message = "校验 ${file.name}")
                }) {
                part.delete()
                throw IllegalStateException("SHA-256 不符：${file.name}")
            }
            if (!part.renameTo(target)) {
                copyFile(part, target)
                part.delete()
            }
            doneBytes += file.sizeBytes
            emit(listener, spec, ModelStage.DOWNLOADING, doneBytes, index + 1, spec.files.size)
        }
        writeMarker(context, spec)
        emit(listener, spec, ModelStage.DONE, spec.totalBytes, message = "已导入并校验通过")
    }

    private fun copyUri(
        context: Context,
        uri: Uri,
        part: File,
        baseBytes: Long,
        index: Int,
        spec: ModelSpec,
        file: ModelFile,
        flag: AtomicBoolean,
        listener: ModelTransferListener,
    ) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法读取所选文件")
        input.use { source ->
            FileOutputStream(part, false).use { out ->
                val buffer = ByteArray(BUFFER)
                var written = 0L
                var lastEmit = 0L
                while (true) {
                    checkCancelled(flag)
                    val n = source.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    written += n
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - lastEmit > 200) {
                        lastEmit = now
                        emit(
                            listener, spec, ModelStage.DOWNLOADING,
                            baseBytes + written,
                            index + 1, spec.files.size,
                            "导入 ${file.name}",
                        )
                    }
                }
            }
        }
    }

    // ---------- export to public folder ----------

    fun startSaveToDownloads(
        context: Context,
        spec: ModelSpec,
        listener: ModelTransferListener,
    ): Boolean {
        val flag = AtomicBoolean(false)
        if (jobs.putIfAbsent(spec.id, flag) != null) return false
        Thread({
            try {
                if (!ready(context, spec)) throw IllegalStateException("模型未就绪，先下载或导入")
                emit(
                    listener, spec, ModelStage.EXPORTING, spec.totalBytes,
                    message = "复制到 ${modelFolderLabel(spec)}",
                )
                val error = copyAllToPublic(context, spec)
                emit(
                    listener, spec, ModelStage.DONE, spec.totalBytes,
                    message = error ?: "已保存到 ${modelFolderLabel(spec)}",
                )
            } catch (_: Cancelled) {
                emit(listener, spec, ModelStage.CANCELLED, message = "已取消")
            } catch (e: Exception) {
                emit(listener, spec, ModelStage.FAILED, message = friendly(e))
            } finally {
                jobs.remove(spec.id)
            }
        }, "model-export-${spec.id}").apply { isDaemon = true }.start()
        return true
    }

    /** Copies every file into MediaStore's `Download/绘光/AI模型`; returns an error or null. */
    private fun copyAllToPublic(context: Context, spec: ModelSpec): String? {
        val dir = dir(context, spec.id)
        var failure: String? = null
        for (file in spec.files) {
            val source = File(dir, file.name)
            if (!source.isFile) {
                // 1.3.135 (D11): an optional graph that was never installed is not an
                // error — "保存到下载" should still export what the model does have.
                if (!file.optional) failure = "缺少 ${file.name}"
                continue
            }
            runCatching { copyToPublic(context, spec, source) }
                .onFailure { failure = "写入下载目录失败：${it.message ?: it.javaClass.simpleName}" }
        }
        return failure
    }

    private fun copyToPublic(context: Context, spec: ModelSpec, source: File) {
        val resolver = context.contentResolver
        // One subfolder per model: same-named files (characters.json, mmproj…) from
        // different models must not overwrite each other.
        val relative = publicRelative(spec)
        // Replace an older copy instead of letting MediaStore create "name (1)".
        runCatching {
            resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf(source.name, "$relative/%"),
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    resolver.delete(
                        android.content.ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, id,
                        ),
                        null, null,
                    )
                }
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("系统下载目录不可用")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(source).use { it.copyTo(out, BUFFER) }
            } ?: throw IllegalStateException("无法打开输出流")
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    // ---------- helpers ----------

    private fun writeMarker(context: Context, spec: ModelSpec) {
        val marker = File(context.filesDir, spec.installedMarker)
        marker.parentFile?.mkdirs()
        // 1.3.135 (D11): only list files that are actually on disk — a marker that
        // claims the optional 960 graph would make a later 补充下载 look pointless.
        val text = spec.files
            .filter { File(dir(context, spec.id), it.name).isFile }
            .joinToString("\n") { "${it.name} ${it.sha256}" }
        val tmp = File(marker.parentFile, ".installed.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(marker)) {
            marker.delete()
            if (!tmp.renameTo(marker)) {
                tmp.copyTo(marker, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun queryName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor: Cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    /**
     * P1.51 round 2: look in the model's **own subfolder** first (new layout), then
     * in the old flat folder, so a model carried over from an older install still
     * imports without the user reorganising anything.
     */
    private fun findPublicUri(context: Context, spec: ModelSpec, name: String): Uri? =
        queryPublic(context, publicRelative(spec), name, subtree = true)
            ?: queryPublic(
                context,
                "${Environment.DIRECTORY_DOWNLOADS}/$PUBLIC_FOLDER",
                name,
                subtree = false,
            )

    private fun queryPublic(
        context: Context,
        relative: String,
        name: String,
        subtree: Boolean,
    ): Uri? = runCatching {
        val pathSelection = if (subtree) {
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?" to "$relative/%"
        } else {
            // Exactly the flat folder, not the subfolders: a same-named file from a
            // different model must not be picked (the SHA check would fail later).
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?" to "$relative/"
        }
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${pathSelection.first}",
            arrayOf(name, pathSelection.second),
            "${MediaStore.MediaColumns.DATE_ADDED} DESC",
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                android.content.ContentUris.withAppendedId(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, cursor.getLong(0),
                )
            } else {
                null
            }
        }
    }.getOrNull()

    private fun copyFile(from: File, to: File) {
        FileInputStream(from).use { input ->
            FileOutputStream(to, false).use { output ->
                input.copyTo(output, BUFFER)
            }
        }
    }

    private fun emit(
        listener: ModelTransferListener,
        spec: ModelSpec,
        stage: ModelStage,
        downloaded: Long = 0L,
        index: Int = 0,
        count: Int = spec.files.size,
        message: String = "",
    ) {
        val transfer = ModelTransfer(
            modelId = spec.id,
            stage = stage,
            downloadedBytes = downloaded,
            totalBytes = spec.totalBytes,
            fileIndex = index,
            fileCount = count,
            message = message,
        )
        main.post { runCatching { listener.onUpdate(transfer) } }
    }

    private fun checkCancelled(flag: AtomicBoolean) {
        if (flag.get()) throw Cancelled()
    }

    private fun isContentError(e: Exception): Boolean {
        val m = e.message.orEmpty()
        return m.startsWith("HTTP_4") || m.contains("SHA-256") || m.contains("大小不符") ||
            m.contains("网页")
    }

    private fun friendly(e: Exception): String = when {
        e.message.isNullOrBlank() -> e.javaClass.simpleName
        e.message!!.startsWith("空间不足") -> e.message!!
        e.message!!.startsWith("HTTP_") -> "网络错误（${e.message}），已下载部分保留，可重试"
        e.message!!.contains("SHA-256") -> "文件校验失败，请重新下载"
        else -> e.message!!
    }

    // ---------- P1.51 D: tidy the flat transfer folder ----------

    /** One row in the transfer folder, as MediaStore sees it. */
    private data class PublicRow(
        val id: Long,
        val name: String,
        val size: Long,
        val relative: String,
    )

    /**
     * Moves the old **flat** files in [PUBLIC_FOLDER] into `<modelId>/<canonical name>`
     * folders and deletes exact duplicates.
     *
     * Matching is size first, then SHA-256 — a file is only touched when its bytes
     * equal a catalogue entry, and a source row is deleted only after the target
     * exists with the same size (and the same SHA for a duplicate). Unknown files are
     * left alone.
     *
     * Files owned by another package (e.g. pushed through `adb`, owner
     * `com.android.shell`) are invisible to this app under scoped storage: they stay
     * and are simply not counted.
     */
    fun organize(
        context: Context,
        specs: List<ModelSpec>,
        onProgress: (String) -> Unit,
        listener: (String) -> Unit,
    ): Boolean {
        if (jobs.putIfAbsent("organize", AtomicBoolean(false)) != null) return false
        Thread({
            val report = try {
                organizeBlocking(context, specs, onProgress)
            } catch (e: Exception) {
                "整理失败：${e.message ?: e.javaClass.simpleName}"
            } finally {
                jobs.remove("organize")
            }
            main.post { runCatching { listener(report) } }
        }, "model-organize").apply { isDaemon = true }.start()
        return true
    }

    private fun organizeBlocking(
        context: Context,
        specs: List<ModelSpec>,
        onProgress: (String) -> Unit,
    ): String {
        val root = "${Environment.DIRECTORY_DOWNLOADS}/$PUBLIC_FOLDER"
        val rows = queryRows(context, root)
        if (rows.isEmpty()) {
            return if (!Environment.isExternalStorageManager()) {
                "根目录没有绘光能看到的文件：先开启「所有文件访问」再点一次「整理旧文件」"
            } else {
                "根目录已经整理干净（没有可见文件）"
            }
        }

        val known = specs.flatMap { spec -> spec.files.map { spec to it } }
        var moved = 0
        var deduped = 0
        var skipped = 0
        var failed = 0
        rows.forEachIndexed { index, row ->
            onProgress("处理中 ${index + 1}/${rows.size}：${row.name}")
            val source = android.content.ContentUris.withAppendedId(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, row.id,
            )
            // Size first: hashing 2.5 GB is only worth it when the size can match.
            val candidates = known.filter { (_, file) -> file.sizeBytes == row.size }
            if (candidates.isEmpty()) {
                skipped++
                return@forEachIndexed
            }
            val sha = hashUri(context, source)
            if (sha == null) {
                failed++
                return@forEachIndexed
            }
            val match = candidates.firstOrNull { (_, file) -> file.sha256.equals(sha, true) }
            if (match == null) {
                skipped++
                return@forEachIndexed
            }
            val (spec, file) = match
            val targetStore = "$root/${spec.id}"
            try {
                val existing = queryRows(context, targetStore).firstOrNull { it.name == file.name }
                if (existing != null) {
                    val existingUri = android.content.ContentUris.withAppendedId(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, existing.id,
                    )
                    if (hashUri(context, existingUri)?.equals(sha, true) == true) {
                        if (deleteRow(context, source)) deduped++ else failed++
                    } else {
                        skipped++
                    }
                    return@forEachIndexed
                }
                // A row can often be renamed into the subfolder without copying bytes.
                if (moveRow(context, source, targetStore, file.name)) {
                    val now = queryRows(context, targetStore)
                        .firstOrNull { it.name == file.name && it.size == file.sizeBytes }
                    if (now != null) {
                        moved++
                        return@forEachIndexed
                    }
                }
                copyRow(context, source, targetStore, file.name)
                val copied = queryRows(context, targetStore)
                    .firstOrNull { it.name == file.name && it.size == file.sizeBytes }
                if (copied == null) {
                    failed++
                    return@forEachIndexed
                }
                if (deleteRow(context, source)) moved++ else failed++
            } catch (e: Exception) {
                LogRecorder.i("MODEL", "organize ${row.name}: ${e.javaClass.simpleName}: ${e.message}")
                failed++
            }
        }
        val left = queryRows(context, root).size
        return buildString {
            append("整理完成：搬入子目录 $moved 个，删除重复 $deduped 个")
            if (skipped > 0) append("，认不出/跳过 $skipped 个")
            if (failed > 0) append("，失败 $failed 个（系统不让改的可以手动删）")
            append("；根目录还剩 $left 个可见文件")
        }
    }

    /** Rows directly under [relative] (`Download/绘光/AI模型/`), not in subfolders. */
    private fun queryRows(context: Context, relative: String): List<PublicRow> = runCatching {
        context.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.RELATIVE_PATH,
            ),
            // LIKE (then filter exactly): the `=` form returns nothing on this
            // provider for the Chinese folder, while LIKE is what the import path
            // already uses successfully.
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf("$relative/%"),
            null,
        )?.use { cursor ->
            val wanted = relative.trimEnd('/')
            buildList {
                while (cursor.moveToNext()) {
                    val path = cursor.getString(3) ?: ""
                    if (path.trimEnd('/') != wanted) continue
                    val size = cursor.getLong(2)
                    // A folder shows up as a row with a null/0 size; it is not a file.
                    if (cursor.isNull(2) || size <= 0L) continue
                    add(
                        PublicRow(
                            id = cursor.getLong(0),
                            name = cursor.getString(1) ?: "?",
                            size = size,
                            relative = path,
                        ),
                    )
                }
            }
        }.orEmpty()
    }.getOrDefault(emptyList())

    private fun hashUri(context: Context, uri: Uri): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = context.contentResolver.openInputStream(uri) ?: return null
        input.use { stream ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** Rename-in-place; true only when MediaStore accepted it. */
    private fun moveRow(
        context: Context,
        source: Uri,
        targetRelative: String,
        name: String,
    ): Boolean = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.RELATIVE_PATH, targetRelative)
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        }
        context.contentResolver.update(source, values, null, null) > 0
    }.getOrDefault(false)

    private fun copyRow(
        context: Context,
        source: Uri,
        targetRelative: String,
        name: String,
    ) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, targetRelative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("系统下载目录不可用")
        try {
            val input = resolver.openInputStream(source)
                ?: throw IllegalStateException("打不开源文件")
            input.use { src ->
                val output = resolver.openOutputStream(target)
                    ?: throw IllegalStateException("打不开目标文件")
                output.use { dst -> src.copyTo(dst, BUFFER) }
            }
            resolver.update(
                target,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
        } catch (e: Exception) {
            runCatching { resolver.delete(target, null, null) }
            throw e
        }
    }

    private fun deleteRow(context: Context, uri: Uri): Boolean =
        runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)

    private fun formatSize(bytes: Long): String {
        if (bytes >= 1 shl 30) return String.format(Locale.US, "%.1f GB", bytes / 1073741824.0)
        if (bytes >= 1 shl 20) return String.format(Locale.US, "%.0f MB", bytes / 1048576.0)
        return "${bytes / 1024} KB"
    }

    /** Control-flow marker for a user pause; never shown to the user. */
    private class Cancelled : Exception("cancelled")
}
