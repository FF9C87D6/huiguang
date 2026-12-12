package com.huiguang.mindmap.platform

import android.content.Context
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * D10: extracts the plain text from a Word `.docx` (a zip whose `word/document.xml`
 * holds the body). One paragraph per line, runs inside a paragraph concatenated.
 *
 * Deliberately minimal — only `<w:p>` / `<w:t>` (the handoff's scope). Heading
 * styles, tables, and inline fields are not reconstructed; the AI page's 「转
 * Markdown」 rules can add hierarchy afterwards. Returns null when the URI cannot
 * be opened or the zip has no `word/document.xml`.
 */
internal object DocxTextReader {

    fun extract(context: Context, uri: String): String? {
        val input = runCatching {
            context.contentResolver.openInputStream(Uri.parse(uri))
        }.getOrNull() ?: return null

        return runCatching {
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        return@use parseDocument(zip)
                    }
                    entry = zip.nextEntry
                }
                null
            }
        }.getOrNull()
    }

    private fun parseDocument(stream: InputStream): String {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)

        val out = StringBuilder()
        val paragraph = StringBuilder()
        var inText = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "w:p" -> paragraph.setLength(0)
                    "w:t" -> inText = true
                }

                XmlPullParser.TEXT -> if (inText) paragraph.append(parser.text)

                XmlPullParser.END_TAG -> when (parser.name) {
                    "w:t" -> inText = false
                    "w:p" -> {
                        val line = paragraph.toString().trim()
                        if (line.isNotEmpty()) {
                            if (out.isNotEmpty()) out.append('\n')
                            out.append(line)
                        }
                    }
                }
            }
            event = parser.next()
        }
        return out.toString()
    }
}
