package com.huiguang.mindmap.util

import com.huiguang.mindmap.domain.MindNode
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.PI

/**
 * 1.3.13: **PDF text layer → mind map**, by rules (no model, no network).
 *
 * A PDF has no semantic structure, so the two things we do have are used, in order:
 *
 * 1. **Font size.** The body size is the size most characters were drawn with; lines
 *    noticeably larger become headings, and the *ranking* of sizes becomes the
 *    heading level. This is what a text-layer PDF actually encodes.
 * 2. **Numbering.** `第N章 / 第N节 / 一、/ （一）/ 1.2.3 / 1.` gives the level when the
 *    font sizes are uniform (many exports use one size for everything).
 *
 * Everything else becomes a leaf under the current heading. Running heads / page
 * numbers (a short line repeated on most pages) are dropped, and text that comes out
 * as mojibake (a CID font with no `ToUnicode`) is rejected so the caller can offer the
 * OCR path instead of building a garbage map.
 */
object PdfOutline {

    /** Hard caps: a PDF is user input, the map must not explode. */
    private const val MAX_NODES = 400
    private const val MAX_HEADING_CHARS = 60

    /** Deepest Markdown level the PDF rules emit (### inside the # title). */
    private const val MAX_MD_LEVEL = 3

    /** Fewer lines than this is never worth a layout heuristic. */
    private const val RADIAL_MIN_LINES = 12

    /** Branch sectors around the centre (12 = 30° each). */
    private const val RADIAL_SECTORS = 12

    /** Out of 8 directions, this many must hold text before a page counts as radial. */
    private const val RADIAL_MIN_SECTORS = 6

    /** 第N章 / 第N篇 / 第N部 — the only numbering that resets at level 1. */
    private val CHAPTER = Regex("^第[一二三四五六七八九十百零〇两\\d]+[章篇部]")

    /**
     * 1.3.14: the same rules, emitted as **Markdown** instead of a tree.
     *
     * This is what a PDF import now feeds into the AI page's generation window: the
     * user can fix typos / reshape headings there, then press 「转 Markdown」 or
     * 「导入至思维导图」. Emitting Markdown (not raw lines) keeps the font-size
     * hierarchy the PDF actually had instead of flattening it before the user sees it.
     */
    fun toMarkdown(extract: PdfExtract, fallbackTitle: String = "导入的 PDF"): String? {
        if (!extract.hasTextLayer) return null
        val cleaned = orderForReading(dropRunningHeads(extract.lines))
        if (cleaned.isEmpty() || isMojibake(cleaned)) return null

        val bodySize = bodySizeOf(cleaned)
        val hasChapter = cleaned.any { CHAPTER.containsMatchIn(it.text.trim()) }
        val levels = headingLevels(cleaned, bodySize, hasChapter)
        val firstHeading = cleaned.firstOrNull { levels[it]?.let { l -> l > 0 } == true }
        val title = (firstHeading?.text ?: fallbackTitle).trim().take(MAX_HEADING_CHARS)
            .ifBlank { fallbackTitle }

        val out = StringBuilder()
        out.append("# ").append(title).append('\n')
        for (line in cleaned) {
            if (line === firstHeading) continue
            val text = line.text.trim()
            if (text.isEmpty()) continue
            val level = levels[line] ?: 0
            if (level in 1..MAX_MD_LEVEL && text.length <= MAX_HEADING_CHARS) {
                out.append("#".repeat(level + 1)).append(' ').append(text).append('\n')
            } else {
                out.append(text).append('\n')
            }
        }
        return out.toString().trimEnd() + "\n"
    }

    /**
     * Builds a tree, or null when the extract is unusable (no text layer / mojibake).
     * [fallbackTitle] is used when no first heading can be found (usually the file name).
     */
    fun toTree(extract: PdfExtract, fallbackTitle: String = "导入的 PDF"): MindNode? {
        if (!extract.hasTextLayer) return null
        val cleaned = orderForReading(dropRunningHeads(extract.lines))
        if (cleaned.isEmpty() || isMojibake(cleaned)) return null

        val bodySize = bodySizeOf(cleaned)
        val hasChapter = cleaned.any { CHAPTER.containsMatchIn(it.text.trim()) }
        val levels = headingLevels(cleaned, bodySize, hasChapter)

        // Root: the first heading, else the file name. Its own level is not consumed —
        // a document whose first chapter is the title should not lose that chapter.
        val firstHeading = cleaned.firstOrNull { levels[it]?.let { l -> l > 0 } == true }
        val rootText = (firstHeading?.text ?: fallbackTitle).trim().take(MAX_HEADING_CHARS)
            .ifBlank { fallbackTitle }
        val root = MindNode(id = "p0", text = rootText)
        // The root counts as level 1, so a level-1 heading in the body attaches *to* it
        // instead of becoming a sibling of the root.
        val builder = Builder(root, initialLevel = 1)

        var index = 0
        for (line in cleaned) {
            val text = line.text.trim()
            if (text.isEmpty()) continue
            if (line === firstHeading) continue
            val level = levels[line] ?: 0
            val heading = level > 0 && text.length <= MAX_HEADING_CHARS
            if (heading) {
                index++
                builder.addHeading("p$index", text, level)
            } else {
                // Body text: one leaf per sentence-ish line, but paragraphs that were
                // hard-wrapped would explode into dozens of leaves — merge short lines.
                index++
                builder.addBody("p$index", text)
            }
            if (builder.count >= MAX_NODES) break
        }
        return builder.build()
    }

    // ---------- reading order ----------

    /**
     * 1.3.15: reading order for **"centre + spokes"** layouts (mind-map style PDFs,
     * the ones 幕布 / XMind export).
     *
     * `PDFTextStripper(sortByPosition = true)` sorts by y then x, which interleaves
     * spokes: a line from the left branch lands between two lines of the right branch.
     * When the page looks radial (text all around a centre, centre near the middle of
     * the bounding box), lines are ordered **by sector around that centre, then
     * outward**, so each branch stays together and reads centre → leaf.
     *
     * Non-radial pages (ordinary documents, slides, single-column text) keep the
     * stripper's order untouched — the heuristic has to be strict or it would scramble
     * normal documents.
     */
    private fun orderForReading(lines: List<PdfLine>): List<PdfLine> {
        val ordered = ArrayList<PdfLine>(lines.size)
        lines.groupBy { it.page }.toSortedMap().forEach { (_, page) ->
            ordered += if (looksRadial(page)) radialOrder(page) else page
        }
        return ordered
    }

    private fun looksRadial(page: List<PdfLine>): Boolean {
        if (page.size < RADIAL_MIN_LINES) return false
        val xs = page.map { it.cx }
        val ys = page.map { it.cy }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()
        val w = maxX - minX
        val h = maxY - minY
        if (w <= 0f || h <= 0f) return false
        val cx = xs.average().toFloat()
        val cy = ys.average().toFloat()
        // 1) the centroid must sit near the middle of the box (a tree/column layout
        //    pushes it to an edge);
        val relX = (cx - minX) / w
        val relY = (cy - minY) / h
        if (relX !in 0.25f..0.75f || relY !in 0.25f..0.75f) return false
        // 2) the text must **surround** it. A normal paragraph page also fills four
        //    quadrants (lines above and below the middle), so quadrants are not enough:
        //    a column clusters its angles near straight up/down, a mind map spreads
        //    them over most of the circle. Require 6 of 8 sectors to hold text.
        val sectors = HashSet<Int>()
        page.forEach { line ->
            var a = atan2((line.cy - cy).toDouble(), (line.cx - cx).toDouble()) + PI / 2
            if (a < 0) a += 2 * PI
            sectors += (a / (2 * PI) * 8).toInt().coerceIn(0, 7)
        }
        return sectors.size >= RADIAL_MIN_SECTORS
    }

    private fun radialOrder(page: List<PdfLine>): List<PdfLine> {
        val cx = page.map { it.cx }.average().toFloat()
        val cy = page.map { it.cy }.average().toFloat()
        fun distance(line: PdfLine): Double =
            hypot((line.cx - cx).toDouble(), (line.cy - cy).toDouble())
        // Screen y grows downward, so atan2 already turns clockwise; the +π/2 shift
        // makes sector 0 the branch straight above the centre.
        fun sector(line: PdfLine): Int {
            var a = atan2((line.cy - cy).toDouble(), (line.cx - cx).toDouble()) + PI / 2
            if (a < 0) a += 2 * PI
            return (a / (2 * PI) * RADIAL_SECTORS).toInt().coerceIn(0, RADIAL_SECTORS - 1)
        }
        return page.sortedWith(compareBy({ sector(it) }, { distance(it) }))
    }

    // ---------- cleaning ----------

    /** A short line repeated on most pages is a running head or a page number. */
    private fun dropRunningHeads(lines: List<PdfLine>): List<PdfLine> {
        if (lines.isEmpty()) return lines
        val pages = lines.map { it.page }.distinct().size.coerceAtLeast(1)
        if (pages < 3) return lines.filter { it.text.isNotBlank() }
        val counts = HashMap<String, Int>()
        lines.forEach { line ->
            val key = line.text.trim()
            if (key.length in 1..40) counts[key] = (counts[key] ?: 0) + 1
        }
        val threshold = (pages * 0.6f).toInt().coerceAtLeast(2)
        val junk = counts.filterValues { it >= threshold }.keys
        return lines.filter { it.text.isNotBlank() && it.text.trim() !in junk }
    }

    /**
     * CID fonts without a `ToUnicode` map extract as `\u0000` / replacement chars /
     * private-use glyphs. If a sizeable share of the text is like that, refuse: a map
     * of boxes would be worse than telling the user to OCR the pages.
     */
    private fun isMojibake(lines: List<PdfLine>): Boolean {
        var total = 0
        var bad = 0
        lines.forEach { line ->
            line.text.forEach { ch ->
                total++
                if (ch == '\u0000' || ch == '\uFFFD' || (ch.code in 0xE000..0xF8FF)) bad++
            }
        }
        return total > 0 && bad * 100 / total > 8
    }

    /** Weighted by characters, so one giant title does not become "the body". */
    private fun bodySizeOf(lines: List<PdfLine>): Float {
        val bySize = HashMap<Int, Int>()
        lines.forEach { line ->
            val key = (line.sizePt * 10).toInt()
            bySize[key] = (bySize[key] ?: 0) + line.text.length
        }
        val best = bySize.maxByOrNull { it.value } ?: return 10f
        return best.key / 10f
    }

    // ---------- levels ----------

    /**
     * Heading level per line: 0 = body. Sizes above the body are bucketed by ratio;
     * when no size stands out, numbering decides.
     */
    private fun headingLevels(
        lines: List<PdfLine>,
        bodySize: Float,
        hasChapter: Boolean,
    ): Map<PdfLine, Int> {
        val distinctAbove = lines
            .map { it.sizePt }
            .filter { it > bodySize * 1.08f }
            .distinct()
            .sortedDescending()

        val out = HashMap<PdfLine, Int>()
        lines.forEach { line ->
            val ratio = if (bodySize > 0f) line.sizePt / bodySize else 1f
            val bySize = when {
                ratio >= 1.55f -> 1
                ratio >= 1.28f -> 2
                ratio >= 1.08f -> 3
                else -> 0
            }
            // A size bucket only counts when it is actually a minority of the text;
            // otherwise a "large print" document would put everything in headings.
            val rank = distinctAbove.indexOf(line.sizePt)
            val cleanedRank = if (bySize > 0 && rank >= 0) (rank + 1).coerceAtMost(3) else 0
            val byNumber = numberingLevel(line.text, hasChapter)
            out[line] = when {
                cleanedRank > 0 -> cleanedRank
                byNumber > 0 -> byNumber
                else -> 0
            }
        }
        return out
    }

    /**
     * `第N章` → 1, `第N节` → 2, `一、` → 2 in a chaptered document (1 otherwise),
     * `（一）` → 3 (2 otherwise), `1.` → 1, `1.2` → 2, `1.2.3` → 3.
     *
     * [hasChapter] matters: a document that uses 第N章 rarely also uses `1.` for the
     * top level — there `一、` is the level *inside* a chapter.
     */
    private fun numberingLevel(raw: String, hasChapter: Boolean): Int {
        val text = raw.trim()
        if (text.isEmpty() || text.length > MAX_HEADING_CHARS) return 0
        val section = Regex("^第[一二三四五六七八九十百零〇两\\d]+[节条]")
        val cn = Regex("^[一二三四五六七八九十]+、")
        val paren = Regex("^[（(][一二三四五六七八九十]+[)）]")
        val dotted = Regex("^\\d+(\\.\\d+)*[.、]?\\s")
        return when {
            CHAPTER.containsMatchIn(text) -> 1
            section.containsMatchIn(text) -> 2
            cn.containsMatchIn(text) -> if (hasChapter) 2 else 1
            paren.containsMatchIn(text) -> if (hasChapter) 3 else 2
            dotted.containsMatchIn(text) -> {
                val head = text.takeWhile { it.isDigit() || it == '.' }.count { it == '.' } + 1
                head.coerceIn(1, 3)
            }
            else -> 0
        }
    }

    // ---------- assembly ----------

    /**
     * Stack-based assembly: a heading of level L attaches to the nearest heading with a
     * smaller level. Body lines attach to the current heading (merged when two short
     * lines in a row look like one wrapped paragraph).
     */
    private class Builder(private var root: MindNode, initialLevel: Int = 1) {
        private val stack = ArrayDeque<Pair<Int, String>>()   // (level, id)

        init {
            // The root itself occupies level [initialLevel], so a level-1 heading in the
            // body attaches *to* the root instead of becoming its sibling.
            stack.addLast(initialLevel to root.id)
        }

        var count: Int = 1
            private set

        fun addHeading(id: String, text: String, level: Int) {
            while (stack.isNotEmpty() && stack.last().first >= level) stack.removeLast()
            val parentId = stack.lastOrNull()?.second ?: root.id
            root = insert(root, parentId, MindNode(id = id, text = text))
            stack.addLast(level to id)
            count++
        }

        fun addBody(id: String, text: String) {
            val parentId = stack.lastOrNull()?.second ?: root.id
            // Continue the previous leaf when it is short (hard-wrapped paragraph).
            val existing = lastLeafOf(parentId)
            if (existing != null && existing.text.length < 40 && text.length < 40) {
                root = rename(root, existing.id, existing.text + text)
                return
            }
            root = insert(root, parentId, MindNode(id = id, text = text))
            count++
        }

        fun build(): MindNode = root

        private fun lastLeafOf(parentId: String): MindNode? = find(root, parentId)?.children?.lastOrNull()
    }

    // ---------- tiny tree helpers (kept local: MindTree lives in domain) ----------

    private fun find(root: MindNode, id: String): MindNode? {
        if (root.id == id) return root
        root.children.forEach { child -> find(child, id)?.let { return it } }
        return null
    }

    private fun insert(root: MindNode, parentId: String, node: MindNode): MindNode {
        if (root.id == parentId) return root.copy(children = root.children + node)
        return root.copy(children = root.children.map { insert(it, parentId, node) })
    }

    private fun rename(root: MindNode, id: String, text: String): MindNode {
        if (root.id == id) return root.copy(text = text)
        return root.copy(children = root.children.map { rename(it, id, text) })
    }

    /** Unused today, kept for the "drop tiny headings" rule when sizes cluster. */
    private fun nearlyEqual(a: Float, b: Float): Boolean = abs(a - b) < 0.6f
}
