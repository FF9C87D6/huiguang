package com.huiguang.mindmap.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Export file naming shared by every format: `<title>_<yyyyMMdd>.<ext>`, with the
 * characters Android's MediaStore / a Windows PC refuse replaced by `_`.
 */
object ExportNames {

    fun fileName(title: String, extension: String, nowMillis: Long = System.currentTimeMillis()): String {
        val raw = title.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.', ' ')
        val base = raw.ifBlank { "未命名导图" }.take(40)
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowMillis))
        return "${base}_$date.$extension"
    }

    /**
     * D12: the date line printed in the PDF footer (`2026-12-11`). Same clock as
     * [fileName], so the sheet and the file name always agree.
     */
    fun displayDate(nowMillis: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
}
