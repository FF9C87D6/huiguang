package com.huiguang.mindmap.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.13: the PDF → tree rules, without touching a real PDF or Android.
 *
 * The rules are the part most likely to be "tuned" later, so they get their own cases:
 * font-size ranking, numbering fallback, running-head removal, mojibake rejection.
 */
class PdfOutlineTest {

    private fun line(text: String, size: Float, page: Int = 1) = PdfLine(text, size, page)

    private fun extract(vararg lines: PdfLine) = PdfExtract(pageCount = 1, lines = lines.toList())

    @Test
    fun fontSizesBecomeHeadingLevels() {
        val e = extract(
            line("Doc Title", 24f),
            line("Chapter One", 16f),
            line("body text of chapter one", 10f),
            line("1.1 Details", 12f),
            line("body under details", 10f),
            line("Chapter Two", 16f),
            line("body of chapter two", 10f),
        )
        val root = PdfOutline.toTree(e)
        assertNotNull(root)
        assertEquals("Doc Title", root!!.text)
        val chapters = root.children.map { it.text }
        assertEquals(listOf("Chapter One", "Chapter Two"), chapters)

        val chapterOne = root.children.first()
        assertTrue(
            "body line should hang under the chapter",
            chapterOne.children.any { it.text == "body text of chapter one" },
        )
        val details = chapterOne.children.first { it.text == "1.1 Details" }
        assertTrue(
            "body under 1.1 should nest one level deeper",
            details.children.any { it.text == "body under details" },
        )
    }

    @Test
    fun uniformSizesFallBackToNumbering() {
        val e = extract(
            line("产品说明书", 11f),
            line("第一章 概述", 11f),
            line("这是第一章的正文内容", 11f),
            line("一、背景", 11f),
            line("背景正文", 11f),
            line("第二章 使用", 11f),
        )
        val root = PdfOutline.toTree(e, fallbackTitle = "产品说明书")
        assertNotNull(root)
        assertEquals("第一章 概述", root!!.text)
        val chapters = root.children.map { it.text }
        assertTrue("第二章 should hang off the root chapter", chapters.contains("第二章 使用"))
        // In a chaptered document 「一、」 is the level *inside* a chapter, so it nests
        // under the root chapter together with its body.
        val cn = root.children.first { it.text == "一、背景" }
        assertTrue(
            "「背景正文」should nest under 「一、背景」",
            cn.children.any { it.text == "背景正文" },
        )
    }

    @Test
    fun runningHeadsAreDropped() {
        val lines = ArrayList<PdfLine>()
        for (page in 1..4) {
            lines += line("绘光手册", 9f, page)
            lines += line("body on page $page", 10f, page)
        }
        val e = PdfExtract(pageCount = 4, lines = lines)
        val root = PdfOutline.toTree(e, fallbackTitle = "绘光手册")
        assertNotNull(root)
        val allText = generateSequence(root) { null }.toList()
        val flat = flatten(root!!)
        assertTrue("running head must not appear as a node", flat.none { it.text == "绘光手册" && it.id != root.id })
        assertTrue("body lines must survive", flat.any { it.text.startsWith("body on page") })
    }

    @Test
    fun mojibakeIsRefused() {
        val e = extract(
            line("\uFFFD\uFFFD\uFFFD\uFFFD\uFFFD\uFFFD", 10f),
            line("\uE000\uE001\uE002\uE003\uE004\uE005", 10f),
        )
        assertNull("a CID font without ToUnicode must be refused", PdfOutline.toTree(e))
    }

    @Test
    fun emptyOrMissingTextLayerIsRefused() {
        assertNull(PdfOutline.toTree(PdfExtract(pageCount = 3)))
        assertNull(PdfOutline.toTree(PdfExtract(pageCount = 3, lines = emptyList())))
        assertNull(
            PdfOutline.toTree(
                PdfExtract(pageCount = 1, lines = listOf(line("   ", 10f))),
            ),
        )
    }

    @Test
    fun radialLayoutIsReadByBranch() {
        // Centre at (300,400); four spokes with three lines each, plus the root.
        fun at(text: String, x: Float, y: Float) = PdfLine(text, 10f, 1, x, y)
        val lines = listOf(
            at("centre", 300f, 400f),
            at("up1", 300f, 330f), at("up2", 300f, 250f), at("up3", 300f, 170f),
            at("right1", 380f, 400f), at("right2", 460f, 400f), at("right3", 540f, 400f),
            at("down1", 300f, 470f), at("down2", 300f, 550f), at("down3", 300f, 630f),
            at("left1", 220f, 400f), at("left2", 140f, 400f), at("left3", 60f, 400f),
        )
        val md = PdfOutline.toMarkdown(PdfExtract(pageCount = 1, lines = lines))
        assertNotNull(md)
        val order = md!!.lines().map { it.trim() }
        listOf("up", "right", "down", "left").forEach { branch ->
            val a = order.indexOfFirst { it == "${branch}1" }
            val b = order.indexOfFirst { it == "${branch}2" }
            val c = order.indexOfFirst { it == "${branch}3" }
            assertTrue("$branch lines missing", a >= 0 && b >= 0 && c >= 0)
            assertTrue("$branch should read centre → out, got $a,$b,$c", a < b && b < c)
            assertTrue("$branch should stay contiguous", b == a + 1 && c == a + 2)
        }
    }

    @Test
    fun normalColumnKeepsItsOrder() {
        // A paragraph page: one column, many lines, all the same width. The heuristic
        // must NOT fire here, or a normal document would be read by angle and scrambled.
        val lines = (1..20).map { i ->
            PdfLine("line $i", 10f, 1, cx = 300f, cy = 100f + i * 20f)
        }
        val md = PdfOutline.toMarkdown(PdfExtract(pageCount = 1, lines = lines))
        assertNotNull(md)
        val order = md!!.lines()
            .filter { it.startsWith("line ") }
            .map { it.removePrefix("line ").toInt() }
        assertEquals((1..20).toList(), order)
    }

    private fun flatten(node: com.huiguang.mindmap.domain.MindNode): List<com.huiguang.mindmap.domain.MindNode> =
        listOf(node) + node.children.flatMap { flatten(it) }
}
