package com.huiguang.mindmap.util

/**
 * 1.3.13: a PDF's **text layer**, as plain data.
 *
 * The platform reads it (Apache PDFBox for Android, in `:platform-android`), the rules
 * in [PdfOutline] turn it into a tree, and `:ui` only ever sees these types — no
 * `android.*` and no PDF library type in the UI layer.
 *
 * [sizePt] is the font size the line was **drawn** with, which is the only reliable
 * heading signal a PDF text layer carries (a PDF has no "this is a heading" flag).
 */
data class PdfLine(
    val text: String,
    val sizePt: Float,
    val page: Int,
    /** Centre of the line on the page, in PDF points (y grows downward, like the page). */
    val cx: Float = 0f,
    val cy: Float = 0f,
)

/** Everything [PdfOutline] needs from one `.pdf` file. */
data class PdfExtract(
    val fileName: String? = null,
    val pageCount: Int = 0,
    val lines: List<PdfLine> = emptyList(),
    /** Set when the file could not be opened/parsed at all. */
    val error: String? = null,
) {
    /** True when there is enough text to build a map from. */
    val hasTextLayer: Boolean get() = error == null && lines.any { it.text.isNotBlank() }
}
