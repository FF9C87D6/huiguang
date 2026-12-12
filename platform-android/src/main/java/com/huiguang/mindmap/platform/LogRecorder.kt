package com.huiguang.mindmap.platform

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Tiny in-app log recorder.
 *
 * - keeps the last [MAX_LINES] lines in memory (settings page shows them)
 * - appends to files/logs/che.log with rotation, so a crash survives restart
 * - installs an uncaught-exception handler and records the full stack trace
 *
 * No third-party dependency, no permissions: saving to Downloads uses MediaStore.
 */
object LogRecorder {

    private const val MAX_LINES = 800
    private const val MAX_FILE_BYTES = 400 * 1024L
    private const val LOG_DIR = "logs"
    private const val LOG_NAME = "che.log"

    private val buffer = ArrayDeque<String>()
    private val lock = Any()
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    private var appContext: Context? = null
    private var installed = false

    fun init(context: Context) {
        if (installed) return
        installed = true
        appContext = context.applicationContext

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                append("E", "CRASH", "thread=${thread.name} ${throwable.javaClass.name}: ${throwable.message}")
                append("E", "CRASH", throwable.stackTraceToString())
                append("E", "CRASH", deviceSummary())
                flushToFile()
            }
            previous?.uncaughtException(thread, throwable)
        }

        i("APP", "start; ${deviceSummary()}; ${versionName()}")
    }

    fun i(tag: String, message: String) = append("I", tag, message)

    fun w(tag: String, message: String) = append("W", tag, message)

    fun e(tag: String, message: String) = append("E", tag, message)

    fun e(tag: String, throwable: Throwable) {
        append("E", tag, "${throwable.javaClass.name}: ${throwable.message}")
        append("E", tag, throwable.stackTraceToString())
    }

    fun recent(maxLines: Int = 300): String = synchronized(lock) {
        buffer.toList().takeLast(maxLines).joinToString("\n")
    }

    fun clear() {
        synchronized(lock) { buffer.clear() }
        runCatching { logFile()?.delete() }
    }

    fun copyToClipboard(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("绘光日志", recent(600)))
        true
    }.getOrDefault(false)

    /**
     * Saves the current log to Downloads/绘光日志/ (MediaStore, no permission needed on Q+).
     * Returns a human-readable location, or null on failure.
     */
    fun saveToDownloads(context: Context): String? = runCatching {
        val text = recent(MAX_LINES)
        val name = "che-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/绘光日志")
            }
            val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                ?: return null
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            "下载/绘光日志/$name"
        } else {
            val dir = File(context.getExternalFilesDir(null), "绘光日志").apply { mkdirs() }
            val file = File(dir, name).apply { writeText(text) }
            file.absolutePath
        }
    }.getOrNull()

    private fun append(level: String, tag: String, message: String) {
        val line = "${timeFormat.format(Date())} $level/$tag: $message"
        synchronized(lock) {
            buffer.addLast(line)
            while (buffer.size > MAX_LINES) buffer.removeFirst()
        }
        // Mirror to logcat too: `adb logcat -s Che` can then time opens and jumps
        // without driving the UI ("EDITOR open ..." is the marker).
        runCatching { android.util.Log.i("Huiguang", "$tag: $message") }
    }

    private fun flushToFile() {
        runCatching {
            val file = logFile() ?: return
            if (file.length() > MAX_FILE_BYTES) {
                val backup = File(file.parentFile, "$LOG_NAME.1")
                backup.delete()
                file.renameTo(backup)
            }
            val tail = synchronized(lock) { buffer.toList().takeLast(200).joinToString("\n") }
            file.appendText(tail + "\n")
        }
    }

    private fun logFile(): File? {
        val ctx = appContext ?: return null
        val dir = File(ctx.filesDir, LOG_DIR)
        if (!dir.exists() && !dir.mkdirs()) return null
        return File(dir, LOG_NAME)
    }

    private fun deviceSummary(): String =
        "model=${Build.MODEL}; sdk=${Build.VERSION.SDK_INT}; abi=${Build.SUPPORTED_ABIS.firstOrNull()}"

    private fun versionName(): String = runCatching {
        val ctx = appContext ?: return ""
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    }.getOrDefault("")
}
