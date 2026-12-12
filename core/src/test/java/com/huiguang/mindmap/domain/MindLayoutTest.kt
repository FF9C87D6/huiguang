package com.huiguang.mindmap.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.22 (tech-debt round B): JUnit coverage for the four pure layouts.
 *
 * The measure callback returns a fixed 100x40 content size, so geometry assertions
 * are stable across machines. `SelfCheck` runs the same invariants on device.
 */
class MindLayoutTest {

    private fun node(id: String, text: String = id, children: List<MindNode> = emptyList()) =
        MindNode(id = id, text = text, children = children)

    /** root -> a (a1, a2), b, c */
    private fun sample(): MindNode = node(
        "root",
        children = listOf(
            node("a", children = listOf(node("a1"), node("a2"))),
            node("b"),
            node("c"),
        ),
    )

    private fun layout(root: MindNode, structure: Structure = Structure.MIND): Map<String, NodeBox> =
        MindLayout.layout(root, density = 1f, structure = structure) { _, _ -> 100f to 40f }

    @Test
    fun `every visible node gets a positive box`() {
        val boxes = layout(sample())
        assertEquals(setOf("root", "a", "a1", "a2", "b", "c"), boxes.keys)
        assertTrue(boxes.values.all { it.width > 0f && it.height > 0f })
    }

    @Test
    fun `the root is centred at the origin`() {
        val root = layout(sample())["root"]!!
        assertEquals(0f, root.centerX, 0.01f)
        assertEquals(0f, root.centerY, 0.01f)
        assertTrue("width mirrors around centre", root.left < 0f && root.right > 0f)
    }

    @Test
    fun `auto-sided children grow to the right`() {
        val boxes = layout(sample())
        val root = boxes["root"]!!
        assertEquals(1, boxes["a"]!!.direction)
        assertTrue(boxes["a"]!!.left >= root.right)
        assertTrue(boxes["b"]!!.left >= root.right)
    }

    @Test
    fun `siblings stack without overlapping`() {
        val boxes = layout(sample())
        val b = boxes["b"]!!
        val c = boxes["c"]!!
        assertTrue("b and c overlap", b.bottom <= c.top || c.bottom <= b.top)
    }

    @Test
    fun `all four structures box the same ids`() {
        val expected = setOf("root", "a", "a1", "a2", "b", "c")
        Structure.entries.forEach { structure ->
            assertEquals("structure $structure", expected, layout(sample(), structure).keys)
        }
    }

    @Test
    fun `a collapsed node hides its descendants`() {
        val folded = MindTree.setCollapsed(sample(), "a", true)!!
        val boxes = layout(folded)
        assertTrue(boxes.containsKey("a"))
        assertTrue("a1 must be hidden", !boxes.containsKey("a1"))
        assertTrue("a2 must be hidden", !boxes.containsKey("a2"))
    }

    @Test
    fun `folding the root is safe in every structure`() {
        val folded = MindTree.setCollapsed(sample(), "root", true)!!
        Structure.entries.forEach { structure ->
            assertEquals("structure $structure", setOf("root"), layout(folded, structure).keys)
        }
    }

    @Test
    fun `explicit node size wins over measured content`() {
        val styled = MindTree.setStyle(sample(), "b", NodeStyle(widthDp = 200, heightDp = 120))!!
        val boxes = layout(styled)
        val b = boxes["b"]!!
        assertTrue("explicit width", b.width >= 199.5f)
        assertTrue("explicit height", b.height >= 119.5f)
        assertTrue("auto node stays smaller", boxes["c"]!!.width < b.width)
    }

    @Test
    fun `bounds is the union of the boxes`() {
        val boxes = layout(sample())
        val bounds = MindLayout.bounds(boxes.values)!!
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        boxes.values.forEach {
            l = minOf(l, it.left)
            t = minOf(t, it.top)
            r = maxOf(r, it.right)
            bottom = maxOf(bottom, it.bottom)
        }
        assertEquals(l, bounds[0], 0.01f)
        assertEquals(t, bounds[1], 0.01f)
        assertEquals(r, bounds[2], 0.01f)
        assertEquals(bottom, bounds[3], 0.01f)
        assertNull("empty layout has no bounds", MindLayout.bounds(emptyList()))
    }

    @Test
    fun `layout is deterministic`() {
        assertEquals(layout(sample()), layout(sample()))
        assertEquals(layout(sample(), Structure.TREE), layout(sample(), Structure.TREE))
        assertNotNull(layout(sample(), Structure.ORG)["a1"])
        assertNotNull(layout(sample(), Structure.TIMELINE)["a1"])
    }
}
