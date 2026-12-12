package com.huiguang.mindmap.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.22 (tech-debt round B): JUnit coverage for the pure tree edits.
 *
 * `SelfCheck` already runs the same API on device (debug page); these tests make a
 * regression fail in the build instead of on a tablet. Fixtures mirror SelfCheck's
 * `sample()`: root -> a (a1, a2), b, c.
 */
class MindTreeTest {

    private fun node(id: String, text: String = id, children: List<MindNode> = emptyList()) =
        MindNode(id = id, text = text, children = children)

    private fun sample(): MindNode = node(
        "root",
        children = listOf(
            node("a", children = listOf(node("a1"), node("a2"))),
            node("b"),
            node("c"),
        ),
    )

    private fun idsOf(parent: MindNode): List<String> = parent.children.map { it.id }

    @Test
    fun `insertChild appends last by default`() {
        val next = MindTree.insertChild(sample(), "a", node("a3"))!!
        assertEquals(listOf("a1", "a2", "a3"), idsOf(MindTree.find(next, "a")!!))
        assertEquals(7, MindTree.count(next))
    }

    @Test
    fun `insertChild at an index and out of range`() {
        val first = MindTree.insertChild(sample(), "a", node("a0"), index = 0)!!
        assertEquals(listOf("a0", "a1", "a2"), idsOf(MindTree.find(first, "a")!!))
        val last = MindTree.insertChild(sample(), "a", node("a9"), index = 99)!!
        assertEquals(listOf("a1", "a2", "a9"), idsOf(MindTree.find(last, "a")!!))
        assertNull(MindTree.insertChild(sample(), "missing", node("x")))
    }

    @Test
    fun `insertSibling above and below, but never beside the root`() {
        val above = MindTree.insertSibling(sample(), "b", node("b0"), above = true)!!
        assertEquals(listOf("a", "b0", "b", "c"), idsOf(MindTree.findParent(above, "b0")!!))
        val below = MindTree.insertSibling(sample(), "b", node("b1"), above = false)!!
        assertEquals(listOf("a", "b", "b1", "c"), idsOf(MindTree.findParent(below, "b1")!!))
        assertNull(MindTree.insertSibling(sample(), "root", node("x"), above = true))
    }

    @Test
    fun `remove drops the whole subtree and refuses the root`() {
        val cut = MindTree.remove(sample(), "a")!!
        assertEquals(3, MindTree.count(cut))
        assertNull(MindTree.find(cut, "a1"))
        assertNull(MindTree.remove(sample(), "root"))
        assertNull(MindTree.remove(sample(), "missing"))
    }

    @Test
    fun `moveInto appends and refuses illegal targets`() {
        val moved = MindTree.moveInto(sample(), "b", "a")!!
        assertEquals("a", MindTree.findParent(moved, "b")!!.id)
        assertEquals(listOf("a1", "a2", "b"), idsOf(MindTree.find(moved, "a")!!))
        assertEquals(MindTree.count(sample()), MindTree.count(moved))

        assertNull("into itself", MindTree.moveInto(sample(), "a", "a"))
        assertNull("into a descendant", MindTree.moveInto(sample(), "a", "a1"))
        assertNull("the root cannot move", MindTree.moveInto(sample(), "root", "a"))
        assertNull("already the last child", MindTree.moveInto(sample(), "a2", "a"))
    }

    @Test
    fun `moveSibling reorders and reports no-op`() {
        val toFront = MindTree.moveSibling(sample(), "c", 0)!!
        assertEquals(listOf("c", "a", "b"), idsOf(toFront))
        val toEnd = MindTree.moveSibling(sample(), "a", 99)!!
        assertEquals(listOf("b", "c", "a"), idsOf(toEnd))
        assertNull("same slot", MindTree.moveSibling(sample(), "b", 1))
        assertNull("root has no parent", MindTree.moveSibling(sample(), "root", 0))
    }

    @Test
    fun `rename only touches the target`() {
        val renamed = MindTree.rename(sample(), "b", "B!")!!
        assertEquals("B!", MindTree.find(renamed, "b")!!.text)
        assertEquals("a", MindTree.find(renamed, "a")!!.text)
        assertEquals(MindTree.count(sample()), MindTree.count(renamed))
        assertNull(MindTree.rename(sample(), "missing", "x"))
    }

    @Test
    fun `find, findParent and isDescendant`() {
        assertEquals("a1", MindTree.find(sample(), "a1")!!.id)
        assertNull(MindTree.find(sample(), "nope"))
        assertEquals("a", MindTree.findParent(sample(), "a1")!!.id)
        assertNull(MindTree.findParent(sample(), "root"))
        assertTrue(MindTree.isDescendant(MindTree.find(sample(), "a")!!, "a2"))
        assertFalse(MindTree.isDescendant(MindTree.find(sample(), "a")!!, "b"))
    }

    @Test
    fun `count and descendantCount`() {
        assertEquals(6, MindTree.count(sample()))
        assertEquals(2, MindTree.descendantCount(MindTree.find(sample(), "a")!!))
        assertEquals(0, MindTree.descendantCount(MindTree.find(sample(), "b")!!))
    }

    @Test
    fun `table edits keep the grid rectangular`() {
        val table = NodeTable(listOf(listOf("h1", "h2"), listOf("1", "2")))
        val withTable = MindTree.setTable(sample(), "b", table)!!
        assertEquals(2, MindTree.find(withTable, "b")!!.table!!.colCount)

        val edited = MindTree.editCell(withTable, "b", 1, 0, "x")!!
        assertEquals("x", MindTree.find(edited, "b")!!.table!!.rows[1][0])

        val added = MindTree.addTableColumn(edited, "b", 1)!!
        assertEquals(3, MindTree.find(added, "b")!!.table!!.colCount)
        assertEquals(
            listOf("h1", "", "h2"),
            MindTree.find(added, "b")!!.table!!.rows[0],
        )

        val row = MindTree.addTableRow(added, "b", 0)!!
        assertEquals(3, MindTree.find(row, "b")!!.table!!.rowCount)
        assertEquals(listOf("", "", ""), MindTree.find(row, "b")!!.table!!.rows[0])

        val removed = MindTree.removeTableColumn(row, "b", 0)!!
        assertEquals(2, MindTree.find(removed, "b")!!.table!!.colCount)
    }

    @Test
    fun `table limits are enforced`() {
        val four = NodeTable(List(2) { List(4) { "" } })
        val withFour = MindTree.setTable(sample(), "b", four)!!
        assertNull("five columns are not allowed", MindTree.addTableColumn(withFour, "b", 0))

        val oneRow = MindTree.setTable(sample(), "b", NodeTable(listOf(listOf("only"))))!!
        assertNull("the last row cannot be removed", MindTree.removeTableRow(oneRow, "b", 0))
        assertNull("the last column cannot be removed", MindTree.removeTableColumn(oneRow, "b", 0))
    }

    @Test
    fun `style and collapsed edits round-trip`() {
        val styled = MindTree.setStyle(sample(), "c", NodeStyle(widthDp = 200, heightDp = 120))!!
        assertEquals(200, MindTree.find(styled, "c")!!.style.widthDp)
        val folded = MindTree.setCollapsed(styled, "a", true)!!
        assertTrue(MindTree.find(folded, "a")!!.collapsed)
        assertFalse(MindTree.find(folded, "b")!!.collapsed)
        assertNull(MindTree.setStyle(sample(), "missing", NodeStyle()))
        assertNull(MindTree.setCollapsed(sample(), "missing", true))
    }
}
