package com.huiguang.mindmap.platform.ppocr

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * P7-3: DB post-processing + perspective crops, following the contract of the
 * validated PP-OCRv6 LiteRT release (`_litert_ocr_ref/examples/ocr.py`,
 * INTEGRATION.md §71-74). Pure Kotlin: input is interleaved RGB uint8, output is
 * text + polygon, no Android types.
 *
 * Deliberate deviations from the reference (documented, measured later):
 *  - the detector input is letterboxed (aspect kept, white padding) instead of
 *    the reference's "page is already 640x640" assumption;
 *  - the perspective crop samples bilinearly (OpenCV used INTER_CUBIC);
 *  - contours are connected components (8-connected), not cv2.findContours.
 */
internal object PpOcr {

    const val DET_SIDE = 640

    // Official v6 inference.yml thresholds -- do not tune these.
    const val BIN_THRESH = 0.2f
    const val BOX_THRESH = 0.45f
    const val UNCLIP_RATIO = 1.4f
    const val MAX_CANDIDATES = 3000
    const val MIN_SIZE = 3
    const val ROW_TOLERANCE = 10f

    data class Line(
        val text: String,
        val score: Double?,
        /** TL, TR, BR, BL in original-image pixels. */
        val quad: FloatArray,
        val detectMs: Double,
        val recognizeMs: Double,
    )

    class Page(val rgb: ByteArray, val scale: Float, val dx: Float, val dy: Float)

    /** Aspect-preserving fit into 640x640 with white padding. */
    fun letterbox(rgb: ByteArray, width: Int, height: Int): Page {
        require(rgb.size == width * height * 3) { "RGB byte count does not match dimensions" }
        val scale = min(DET_SIDE.toFloat() / width, DET_SIDE.toFloat() / height)
        val drawW = (width * scale).toInt().coerceAtLeast(1)
        val drawH = (height * scale).toInt().coerceAtLeast(1)
        val dx = (DET_SIDE - drawW) / 2
        val dy = (DET_SIDE - drawH) / 2
        val out = ByteArray(DET_SIDE * DET_SIDE * 3) { 255.toByte() }
        for (y in 0 until drawH) {
            val sy = (y / scale).toInt().coerceIn(0, height - 1)
            for (x in 0 until drawW) {
                val sx = (x / scale).toInt().coerceIn(0, width - 1)
                val src = (sy * width + sx) * 3
                val dst = ((y + dy) * DET_SIDE + (x + dx)) * 3
                out[dst] = rgb[src]
                out[dst + 1] = rgb[src + 1]
                out[dst + 2] = rgb[src + 2]
            }
        }
        return Page(out, scale, dx.toFloat(), dy.toFloat())
    }

    /**
     * Full pipeline: detector map -> boxes -> sorted -> crop -> CTC.
     * [runtime] must already be prepared for DET and the REC graphs it needs.
     */
    fun run(
        runtime: PpocrV6Gpu,
        vocabulary: List<String>,
        rgb: ByteArray,
        width: Int,
        height: Int,
        onDebug: (String) -> Unit = {},
    ): List<Line> {
        val detStart = System.nanoTime()
        val quads = detectQuads(runtime, rgb, width, height, onDebug)
        val detMs = (System.nanoTime() - detStart) / 1e6
        onDebug("boxes=${quads.size}")

        val lines = ArrayList<Line>(quads.size)
        for (quad in quads) {
            val rect = minAreaRect(quad)
            val natural = ceil(48.0 * rect.width / max(rect.height, 1f)).toInt()
            onDebug(
                "box w=${fmt1(rect.width)} h=${fmt1(rect.height)} natural=$natural " +
                    "at (${fmt1(quad[0])},${fmt1(quad[1])})",
            )

            val crop = cropQuad(rgb, width, height, quad) ?: continue
            val recStart = System.nanoTime()
            val text = recognizeLine(runtime, vocabulary, crop, onDebug)
            val recMs = (System.nanoTime() - recStart) / 1e6
            // Sparse false positives (shapes, page noise) survive detection but
            // decode to nothing; they are not text regions.
            if (text.first.isBlank()) {
                onDebug("drop: empty decode for box ${fmt1(quad[0])},${fmt1(quad[1])}")
                continue
            }
            lines.add(Line(text.first, text.second, quad, detMs, recMs))
        }
        return lines
    }

    private fun fmt1(value: Float): String = "%.1f".format(value)

    /** Above this size the page is detected tile by tile (see [detectQuads]). */
    private const val TILE_SRC = 1000
    private const val TILE_OVERLAP = 80

    /**
     * The detector only accepts 640x640, so a big canvas (a mind-map PNG export is
     * ~3200 px wide) would be shrunk to a fifth and its text becomes ~4 px. For
     * large images the page is scanned in overlapping 1000 px tiles, each
     * letterboxed to 640 on its own; a box is kept by the tile whose core
     * (non-overlap) area contains its centre.
     */
    private fun detectQuads(
        runtime: PpocrV6Gpu,
        rgb: ByteArray,
        width: Int,
        height: Int,
        onDebug: (String) -> Unit,
    ): List<FloatArray> {
        if (max(width, height) <= TILE_SRC) {
            val page = letterbox(rgb, width, height)
            return extractQuads(runtime.detect(page.rgb).probabilities, page, width, height, 0, 0)
        }
        val acc = ArrayList<FloatArray>()
        var tiles = 0
        var y = 0
        while (y < height) {
            val th = min(TILE_SRC, height - y)
            var x = 0
            while (x < width) {
                val tw = min(TILE_SRC, width - x)
                val tile = ByteArray(tw * th * 3)
                for (row in 0 until th) {
                    System.arraycopy(rgb, ((y + row) * width + x) * 3, tile, row * tw * 3, tw * 3)
                }
                val page = letterbox(tile, tw, th)
                val quads = extractQuads(
                    runtime.detect(page.rgb).probabilities,
                    page,
                    width,
                    height,
                    x,
                    y,
                )
                val coreLeft = if (x == 0) 0 else x + TILE_OVERLAP / 2
                val coreTop = if (y == 0) 0 else y + TILE_OVERLAP / 2
                val coreRight = if (x + tw >= width) width else x + tw - TILE_OVERLAP / 2
                val coreBottom = if (y + th >= height) height else y + th - TILE_OVERLAP / 2
                for (quad in quads) {
                    val cx = (quad[0] + quad[2] + quad[4] + quad[6]) / 4f
                    val cy = (quad[1] + quad[3] + quad[5] + quad[7]) / 4f
                    if (cx >= coreLeft && cx <= coreRight && cy >= coreTop && cy <= coreBottom) {
                        acc.add(quad)
                    }
                }
                tiles++
                if (x + tw >= width) break
                x += TILE_SRC - TILE_OVERLAP
            }
            if (y + th >= height) break
            y += TILE_SRC - TILE_OVERLAP
        }
        onDebug("tiled detection: $tiles tiles, ${acc.size} boxes")
        return acc
    }

    /**
     * A full-width line of an A4 page is far wider than the recognizer allows at
     * height 48 (natural aspect). Since 1.3.26 the cut points are chosen at the
     * **gaps between characters** (minimum ink column) instead of at fixed
     * fractions: a cut through whitespace decodes cleanly, while a cut through a
     * glyph makes it appear twice ("检" -> "检捡") or disappear. When no clean gap
     * exists (dense/rotated text) we fall back to the old overlapping slices.
     */
    private fun recognizeLine(
        runtime: PpocrV6Gpu,
        vocabulary: List<String>,
        crop: Crop,
        onDebug: (String) -> Unit,
    ): Pair<String, Double?> {
        val maxWidth = runtime.widestRecognizer
        val natural = ceil(48.0 * crop.width / crop.height).toInt()
        if (natural <= maxWidth) {
            val text = runtime.recognize(crop.rgb, crop.width, crop.height, vocabulary)
            return text.text to text.score
        }

        val maxSlicePx = (maxWidth * crop.height / 48.0).toInt().coerceAtLeast(8)
        val targetPx = (maxSlicePx * 0.88f).toInt().coerceAtLeast(8)
        val profile = inkProfile(crop)
        val cuts = chooseCuts(profile, crop.width, maxSlicePx, targetPx)
        val clean = cuts.dropLast(1).all { x -> profile[x.coerceIn(0, crop.width - 1)] <= 1 }
        onDebug("long line: natural=$natural max=$maxWidth cuts=${cuts.joinToString(",")} clean=$clean")
        if (!clean) return recognizeFixedSlices(runtime, vocabulary, crop, onDebug)

        val builder = StringBuilder()
        var scoreSum = 0.0
        var scoreCount = 0
        var from = 0
        for (cut in cuts) {
            val w = cut - from
            if (w < 4) {
                from = cut
                continue
            }
            val text = runtime.recognize(cropColumns(crop, from, w), w, crop.height, vocabulary)
            builder.append(text.text)
            text.score?.let { scoreSum += it; scoreCount++ }
            from = cut
        }
        return builder.toString() to if (scoreCount == 0) null else scoreSum / scoreCount
    }

    /** Per-column count of dark pixels — the slicer's notion of "there is a glyph here". */
    private fun inkProfile(crop: Crop): IntArray {
        val profile = IntArray(crop.width)
        for (y in 0 until crop.height) {
            val row = y * crop.width * 3
            for (x in 0 until crop.width) {
                val i = row + x * 3
                val r = crop.rgb[i].toInt() and 0xFF
                val g = crop.rgb[i + 1].toInt() and 0xFF
                val b = crop.rgb[i + 2].toInt() and 0xFF
                if ((r * 299 + g * 587 + b * 114) / 1000 < 160) profile[x]++
            }
        }
        return profile
    }

    /**
     * End positions of each slice. Starts from an even split, then slides each cut
     * to the emptiest column nearby (centre of the zero-ink run, so the glyph on
     * either side keeps a margin). Never returns a slice wider than [maxSlicePx].
     */
    private fun chooseCuts(profile: IntArray, width: Int, maxSlicePx: Int, targetPx: Int): List<Int> {
        val cuts = ArrayList<Int>()
        var start = 0
        while (width - start > maxSlicePx && cuts.size < 16) {
            val ideal = (start + targetPx).coerceAtMost(width - 1)
            val window = max(6, targetPx / 8)
            val lo = (ideal - window).coerceAtLeast(start + max(4, maxSlicePx / 3))
            val hi = (ideal + window).coerceAtMost(width - 2)
            var best = ideal.coerceIn((lo).coerceAtMost(hi), hi.coerceAtLeast(lo))
            var bestInk = Int.MAX_VALUE
            var bestDistance = Int.MAX_VALUE
            if (lo <= hi) {
                for (x in lo..hi) {
                    val ink = profile[x]
                    if (ink < bestInk || (ink == bestInk && abs(x - ideal) < bestDistance)) {
                        bestInk = ink
                        bestDistance = abs(x - ideal)
                        best = x
                    }
                }
            }
            if (bestInk <= 1) {
                var l = best
                var r = best
                while (l > start + 1 && profile[l - 1] <= 1) l--
                while (r < width - 2 && profile[r + 1] <= 1) r++
                best = (l + r) / 2
            }
            if (best <= start) break
            cuts.add(best)
            start = best
        }
        if (cuts.isEmpty() || cuts.last() != width) cuts.add(width)
        return cuts
    }

    /** Copy of `[from, from + w)` for every row of [crop]. */
    private fun cropColumns(crop: Crop, from: Int, w: Int): ByteArray {
        val sub = ByteArray(w * crop.height * 3)
        for (y in 0 until crop.height) {
            System.arraycopy(crop.rgb, (y * crop.width + from) * 3, sub, y * w * 3, w * 3)
        }
        return sub
    }

    /**
     * Old path (pre-1.3.26), kept for lines without a clean gap: fixed-width slices
     * with a 6 px overlap, then the repeated seam is dropped from the text.
     */
    private fun recognizeFixedSlices(
        runtime: PpocrV6Gpu,
        vocabulary: List<String>,
        crop: Crop,
        onDebug: (String) -> Unit,
    ): Pair<String, Double?> {
        val natural = ceil(48.0 * crop.width / crop.height).toInt()
        // 1.3.135 (D11): slice against the widest graph that is actually installed
        // (960 when the wide-line pack is there), not the 640 shipped default.
        val maxWidth = runtime.widestRecognizer
        val slices = ceil(natural.toDouble() / (maxWidth - 40)).toInt().coerceAtLeast(2)
        val sliceWidth = ceil(crop.width.toDouble() / slices).toInt()
        val overlap = 6
        onDebug("long line (fixed): natural=$natural -> $slices slices of ${sliceWidth}px")
        val builder = StringBuilder()
        var scoreSum = 0.0
        var scoreCount = 0
        var x = 0
        while (x < crop.width) {
            val from = (x - overlap).coerceAtLeast(0)
            val to = (x + sliceWidth + overlap).coerceAtMost(crop.width)
            val w = to - from
            if (w < 4) break
            val text = runtime.recognize(cropColumns(crop, from, w), w, crop.height, vocabulary)
            builder.append(joinWithoutRepeatedSeam(builder.toString(), text.text))
            text.score?.let { scoreSum += it; scoreCount++ }
            x += sliceWidth
        }
        return builder.toString() to if (scoreCount == 0) null else scoreSum / scoreCount
    }

    /**
     * Slices overlap by a few pixels so a character cut in half is still legible
     * on one side; the same character is then decoded twice. Drop the repeated
     * seam: the longest suffix of the text so far that is also a prefix of the
     * new slice (up to 8 chars) is kept once.
     */
    private fun joinWithoutRepeatedSeam(existing: String, next: String): String {
        if (existing.isEmpty()) return next
        val max = min(8, min(existing.length, next.length))
        for (length in max downTo 2) {
            if (existing.endsWith(next.substring(0, length))) {
                return next.substring(length)
            }
        }
        return next
    }

    /** DB: threshold -> components -> score -> min-area rect -> unclip -> sort. */
    fun extractQuads(
        probabilities: FloatArray,
        page: Page,
        originalWidth: Int,
        originalHeight: Int,
        offsetX: Int = 0,
        offsetY: Int = 0,
    ): List<FloatArray> {
        require(probabilities.size == DET_SIDE * DET_SIDE) { "DET output must be 640x640" }
        val mask = BooleanArray(probabilities.size)
        for (i in probabilities.indices) mask[i] = probabilities[i] > BIN_THRESH

        val visited = BooleanArray(mask.size)
        val boxes = ArrayList<Pair<FloatArray, Float>>()
        val queue = IntArray(mask.size)
        for (start in mask.indices) {
            if (!mask[start] || visited[start]) continue
            // Flood fill one component (8-connected).
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var sum = 0.0
            var count = 0
            val xs = ArrayList<Int>()
            val ys = ArrayList<Int>()
            var minX = DET_SIDE
            var minY = DET_SIDE
            var maxX = -1
            var maxY = -1
            while (head < tail) {
                val index = queue[head++]
                val x = index % DET_SIDE
                val y = index / DET_SIDE
                sum += probabilities[index].toDouble()
                count++
                xs.add(x)
                ys.add(y)
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        val ny = y + dy
                        if (nx < 0 || ny < 0 || nx >= DET_SIDE || ny >= DET_SIDE) continue
                        val ni = ny * DET_SIDE + nx
                        if (mask[ni] && !visited[ni]) {
                            visited[ni] = true
                            queue[tail++] = ni
                        }
                    }
                }
            }
            if (count == 0) continue
            val boxScore = (sum / count).toFloat()
            if (boxScore < BOX_THRESH) continue
            if (maxX - minX < MIN_SIZE - 1 && maxY - minY < MIN_SIZE - 1) continue

            val points = FloatArray(xs.size * 2) { i ->
                if (i % 2 == 0) xs[i / 2].toFloat() else ys[i / 2].toFloat()
            }
            val hull = convexHull(points)
            // hull is flattened x/y pairs: three points = six floats.
            if (hull.size < 6) continue
            val rect = minAreaRect(hull)
            if (min(rect.width, rect.height) < MIN_SIZE) continue

            // DB unclip: distance = area * ratio / perimeter.
            val area = rect.width * rect.height
            val perimeter = 2f * (rect.width + rect.height)
            val delta = if (perimeter <= 0f) 0f else area * UNCLIP_RATIO / perimeter
            val halfW = rect.width / 2f + delta
            val halfH = rect.height / 2f + delta

            // Rotated-rect corners in 640 space -> original pixels.
            val corners = FloatArray(8)
            for ((index, sign) in CORNER_SIGNS.withIndex()) {
                val u = sign[0] * halfW
                val v = sign[1] * halfH
                val px = rect.cx + u * rect.ux + v * rect.vx
                val py = rect.cy + u * rect.uy + v * rect.vy
                corners[index * 2] = (px - page.dx) / page.scale + offsetX
                corners[index * 2 + 1] = (py - page.dy) / page.scale + offsetY
            }
            val clamped = clampToImage(corners, originalWidth, originalHeight)
            boxes.add(clamped to boxScore)
        }

        val limited = if (boxes.size <= MAX_CANDIDATES) {
            boxes
        } else {
            boxes.sortedByDescending { it.second }.take(MAX_CANDIDATES)
        }
        val merged = mergeLineFragments(limited.map { it.first })
        val ordered = sortQuadBoxes(merged)
        return ordered
    }

    /**
     * The detector emits one polygon per connected blob, so a Chinese line whose
     * characters do not touch arrives as several fragments. Group fragments that
     * share a text line (vertical overlap + small horizontal gap) into one box.
     * Boxes are axis-aligned afterwards; the DB rotated rects are kept only when
     * a group stays a single fragment.
     */
    private fun mergeLineFragments(quads: List<FloatArray>): List<FloatArray> {
        if (quads.isEmpty()) return quads
        val boxes = quads.map { q ->
            floatArrayOf(
                minOf(q[0], q[2], q[4], q[6]),
                minOf(q[1], q[3], q[5], q[7]),
                maxOf(q[0], q[2], q[4], q[6]),
                maxOf(q[1], q[3], q[5], q[7]),
            )
        }
        val parent = IntArray(boxes.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }

        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        for (i in boxes.indices) {
            for (j in i + 1 until boxes.size) {
                val a = boxes[i]
                val b = boxes[j]
                val ah = a[3] - a[1]
                val bh = b[3] - b[1]
                val aw = a[2] - a[0]
                val bw = b[2] - b[0]
                if (ah <= 0f || bh <= 0f) continue
                val overlap = minOf(a[3], b[3]) - maxOf(a[1], b[1])
                if (overlap < 0.5f * minOf(ah, bh)) continue
                val gap = maxOf(a[0], b[0]) - minOf(a[2], b[2])
                val maxWidth = maxOf(aw, bw)
                if (gap > 0.6f * maxOf(ah, bh)) continue

                // 1.3.26: a short tail on the same baseline ("…不能多也不" + "能少")
                // must merge — the old blanket "3x width" rule split one logical line
                // into two OCR results. Only keep the guard when the fragment sits at
                // a different height or far away.
                val small = minOf(aw, bw)
                val large = maxOf(aw, bw)
                if (small < large / 3f) {
                    val sameHeight = minOf(ah, bh) >= 0.6f * maxOf(ah, bh)
                    if (!sameHeight || gap > 0.25f * maxOf(ah, bh)) continue
                }
                union(i, j)
            }
        }

        val groups = LinkedHashMap<Int, MutableList<Int>>()
        for (i in boxes.indices) groups.getOrPut(find(i)) { mutableListOf() }.add(i)
        val out = ArrayList<FloatArray>(groups.size)
        for (group in groups.values) {
            var l = Float.MAX_VALUE
            var t = Float.MAX_VALUE
            var r = -Float.MAX_VALUE
            var b = -Float.MAX_VALUE
            for (index in group) {
                val box = boxes[index]
                l = min(l, box[0])
                t = min(t, box[1])
                r = max(r, box[2])
                b = max(b, box[3])
            }
            if (r - l < 12f || b - t < 12f) continue
            out.add(floatArrayOf(l, t, r, t, r, b, l, b))
        }
        return out
    }

    private val CORNER_SIGNS = arrayOf(
        floatArrayOf(-1f, -1f), // top-left
        floatArrayOf(1f, -1f), // top-right
        floatArrayOf(1f, 1f), // bottom-right
        floatArrayOf(-1f, 1f), // bottom-left
    )

    private fun clampToImage(quad: FloatArray, width: Int, height: Int): FloatArray {
        val out = FloatArray(8)
        for (i in 0 until 4) {
            out[i * 2] = quad[i * 2].coerceIn(0f, (width - 1).toFloat())
            out[i * 2 + 1] = quad[i * 2 + 1].coerceIn(0f, (height - 1).toFloat())
        }
        return out
    }

    /** PaddleX SortQuadBoxes: y/x sort, then left-to-right inside 10px rows. */
    fun sortQuadBoxes(quads: List<FloatArray>): List<FloatArray> {
        val values = quads.sortedWith(
            compareBy({ it[1] }, { it[0] }),
        ).toMutableList()
        for (i in 0 until values.size - 1) {
            var j = i
            while (j >= 0) {
                val current = values[j]
                val following = values[j + 1]
                if (abs(following[1] - current[1]) < ROW_TOLERANCE && following[0] < current[0]) {
                    values[j] = following
                    values[j + 1] = current
                    j--
                } else {
                    break
                }
            }
        }
        return values
    }

    class Crop(val rgb: ByteArray, val width: Int, val height: Int)

    /** PaddleX min-area rect crop: order corners, perspective sample, rotate tall crops. */
    fun cropQuad(rgb: ByteArray, imageWidth: Int, imageHeight: Int, quad: FloatArray): Crop? {
        val rect = minAreaRect(quad)
        if (rect.width < 1f || rect.height < 1f) return null

        val points = cornersOf(rect)
        // PaddleX ordering: sort by x, then pick the taller column order.
        val sorted = points.sortedBy { it.first }
        val (a, d) = if (sorted[1].second > sorted[0].second) 0 to 1 else 1 to 0
        val (b, c) = if (sorted[3].second > sorted[2].second) 2 to 3 else 3 to 2
        val ordered = arrayOf(sorted[a], sorted[b], sorted[c], sorted[d])

        val topWidth = distance(ordered[0], ordered[1])
        val bottomWidth = distance(ordered[2], ordered[3])
        val leftHeight = distance(ordered[0], ordered[3])
        val rightHeight = distance(ordered[1], ordered[2])
        val width = max(topWidth, bottomWidth).toInt()
        val height = max(leftHeight, rightHeight).toInt()
        if (width < 1 || height < 1) return null

        val crop = warp(rgb, imageWidth, imageHeight, ordered, width, height)
        if (height.toFloat() / width >= 1.5f) {
            return rotate90CounterClockwise(crop, width, height)
        }
        return crop
    }

    private fun distance(a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val dx = a.first - b.first
        val dy = a.second - b.second
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * Inverse-bilinear (parallelogram) sampling from the source quad into a
     * width x height RGB crop, clamping at the border (BORDER_REPLICATE).
     */
    private fun warp(
        rgb: ByteArray,
        imageWidth: Int,
        imageHeight: Int,
        quad: Array<Pair<Float, Float>>,
        width: Int,
        height: Int,
    ): Crop {
        val out = ByteArray(width * height * 3)
        val ax = quad[1].first - quad[0].first
        val ay = quad[1].second - quad[0].second
        val bx = quad[3].first - quad[0].first
        val by = quad[3].second - quad[0].second
        for (y in 0 until height) {
            val v = if (height == 1) 0f else y.toFloat() / (height - 1)
            for (x in 0 until width) {
                val u = if (width == 1) 0f else x.toFloat() / (width - 1)
                val px = quad[0].first + u * ax + v * bx
                val py = quad[0].second + u * ay + v * by
                sampleBilinear(rgb, imageWidth, imageHeight, px, py, out, (y * width + x) * 3)
            }
        }
        return Crop(out, width, height)
    }

    private fun sampleBilinear(
        rgb: ByteArray,
        width: Int,
        height: Int,
        px: Float,
        py: Float,
        out: ByteArray,
        outOffset: Int,
    ) {
        val x0 = kotlin.math.floor(px).toInt()
        val y0 = kotlin.math.floor(py).toInt()
        val fx = px - x0
        val fy = py - y0
        val x1 = (x0 + 1).coerceIn(0, width - 1)
        val y1 = (y0 + 1).coerceIn(0, height - 1)
        val cx0 = x0.coerceIn(0, width - 1)
        val cy0 = y0.coerceIn(0, height - 1)
        for (channel in 0 until 3) {
            val p00 = (rgb[(cy0 * width + cx0) * 3 + channel].toInt() and 255).toFloat()
            val p10 = (rgb[(cy0 * width + x1) * 3 + channel].toInt() and 255).toFloat()
            val p01 = (rgb[(y1 * width + cx0) * 3 + channel].toInt() and 255).toFloat()
            val p11 = (rgb[(y1 * width + x1) * 3 + channel].toInt() and 255).toFloat()
            val top = p00 + (p10 - p00) * fx
            val bottom = p01 + (p11 - p01) * fx
            val value = top + (bottom - top) * fy
            out[outOffset + channel] = value.toInt().coerceIn(0, 255).toByte()
        }
    }

    private fun rotate90CounterClockwise(crop: Crop, width: Int, height: Int): Crop {
        // np.rot90: out[y][x] = in[x][width-1-y]; out size = height x width (rows x cols)
        val out = ByteArray(width * height * 3)
        val outW = height
        val outH = width
        for (y in 0 until outH) {
            for (x in 0 until outW) {
                val srcX = x
                val srcY = width - 1 - y
                val src = (srcY * width + srcX) * 3
                val dst = (y * outW + x) * 3
                out[dst] = crop.rgb[src]
                out[dst + 1] = crop.rgb[src + 1]
                out[dst + 2] = crop.rgb[src + 2]
            }
        }
        return Crop(out, outW, outH)
    }

    // ---------------------------------------------------------------- geometry

    class Rect(
        val cx: Float,
        val cy: Float,
        val ux: Float,
        val uy: Float,
        val vx: Float,
        val vy: Float,
        val width: Float,
        val height: Float,
    )

    private fun cornersOf(rect: Rect): List<Pair<Float, Float>> = listOf(
        rect.cx - rect.width / 2f * rect.ux - rect.height / 2f * rect.vx to
            rect.cy - rect.width / 2f * rect.uy - rect.height / 2f * rect.vy,
        rect.cx + rect.width / 2f * rect.ux - rect.height / 2f * rect.vx to
            rect.cy + rect.width / 2f * rect.uy - rect.height / 2f * rect.vy,
        rect.cx + rect.width / 2f * rect.ux + rect.height / 2f * rect.vx to
            rect.cy + rect.width / 2f * rect.uy + rect.height / 2f * rect.vy,
        rect.cx - rect.width / 2f * rect.ux + rect.height / 2f * rect.vx to
            rect.cy - rect.width / 2f * rect.uy + rect.height / 2f * rect.vy,
    )

    /** Monotone-chain convex hull, returns flattened [x0,y0,x1,y1,...]. */
    fun convexHull(points: FloatArray): FloatArray {
        val n = points.size / 2
        if (n < 3) return points
        val order = (0 until n).sortedWith(compareBy({ points[it * 2] }, { points[it * 2 + 1] }))
        val hull = ArrayList<Int>(n * 2)
        for (i in order) {
            while (hull.size >= 2 && cross(points, hull[hull.size - 2], hull[hull.size - 1], i) <= 0f) {
                hull.removeAt(hull.size - 1)
            }
            hull.add(i)
        }
        val lower = hull.size + 1
        for (i in order.reversed()) {
            while (hull.size >= lower && cross(points, hull[hull.size - 2], hull[hull.size - 1], i) <= 0f) {
                hull.removeAt(hull.size - 1)
            }
            hull.add(i)
        }
        if (hull.size > 1) hull.removeAt(hull.size - 1)
        val out = FloatArray(hull.size * 2)
        hull.forEachIndexed { index, point ->
            out[index * 2] = points[point * 2]
            out[index * 2 + 1] = points[point * 2 + 1]
        }
        return out
    }

    private fun cross(points: FloatArray, o: Int, a: Int, b: Int): Float {
        val ax = points[a * 2] - points[o * 2]
        val ay = points[a * 2 + 1] - points[o * 2 + 1]
        val bx = points[b * 2] - points[o * 2]
        val by = points[b * 2 + 1] - points[o * 2 + 1]
        return ax * by - ay * bx
    }

    /** Minimum-area enclosing rectangle via rotating calipers over hull edges. */
    fun minAreaRect(hull: FloatArray): Rect {
        require(hull.size >= 6) { "hull needs at least three points" }
        val n = hull.size / 2
        var bestArea = Float.MAX_VALUE
        var best = Rect(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f)
        for (i in 0 until n) {
            val j = (i + 1) % n
            val ex = hull[j * 2] - hull[i * 2]
            val ey = hull[j * 2 + 1] - hull[i * 2 + 1]
            val len = sqrt(ex * ex + ey * ey)
            if (len <= 1e-6f) continue
            val ux = ex / len
            val uy = ey / len
            val vx = -uy
            val vy = ux
            var minU = Float.MAX_VALUE
            var maxU = -Float.MAX_VALUE
            var minV = Float.MAX_VALUE
            var maxV = -Float.MAX_VALUE
            for (k in 0 until n) {
                val px = hull[k * 2]
                val py = hull[k * 2 + 1]
                val u = px * ux + py * uy
                val v = px * vx + py * vy
                if (u < minU) minU = u
                if (u > maxU) maxU = u
                if (v < minV) minV = v
                if (v > maxV) maxV = v
            }
            val w = maxU - minU
            val h = maxV - minV
            val area = w * h
            if (area < bestArea) {
                bestArea = area
                val cu = (minU + maxU) / 2f
                val cv = (minV + maxV) / 2f
                best = Rect(
                    cx = cu * ux + cv * vx,
                    cy = cu * uy + cv * vy,
                    ux = ux,
                    uy = uy,
                    vx = vx,
                    vy = vy,
                    width = w,
                    height = h,
                )
            }
        }
        return best
    }

    /** Rotation of the rect's primary axis, rad; kept for callers that log geometry. */
    fun angleOf(rect: Rect): Float = atan2(rect.uy, rect.ux)

    @Suppress("unused")
    private fun naturalWidth(width: Int, height: Int): Int {
        return ceil(48.0 * width / height).toInt()
    }
}
