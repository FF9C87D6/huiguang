package com.huiguang.mindmap.domain

/**
 * Dependency-free regression checks for the **pure** core: `MindTree`'s edits and
 * `MindLayout`'s four arrangements.
 *
 * Why not JUnit: this project builds offline and the Gradle cache has no test
 * framework (adding one costs a network build). The rule here is the same one the
 * `OutlineParser` self-check uses — a plain object that returns its failures, wired
 * to the debug page. When the build goes online once, these cases can be ported to
 * JUnit by replacing `check(...)` with `assertTrue(...)`; the bodies stay as they are.
 *
 * Every case is a **pure** function call: no Android types, no Compose, so a failure
 * is always a logic bug, never an environment problem.
 */
object SelfCheck {

    /** One named group of assertions. */
    data class Case(val name: String, val failures: List<String>) {
        val ok: Boolean get() = failures.isEmpty()
    }

    /** Runs everything; ~a millisecond, no allocation-heavy trees (max 40 nodes). */
    fun run(): List<Case> = listOf(
        treeEdits(),
        treeMoves(),
        layoutMind(),
        layoutOtherStructures(),
        layoutCollapsed(),
        layoutExplicitSize(),
        nodeImages(),
    )

    /** Human-readable report, e.g. `SelfCheck 6/6 ok`. */
    fun summary(): String {
        val cases = run()
        val ok = cases.count { it.ok }
        val lines = mutableListOf("SelfCheck $ok/${cases.size} ok")
        cases.forEach { case ->
            lines += if (case.ok) "  ✓ ${case.name}" else "  ✗ ${case.name}: ${case.failures.joinToString("; ")}"
        }
        return lines.joinToString("\n")
    }

    // ---------- fixtures ----------

    private fun node(id: String, text: String = id, children: List<MindNode> = emptyList()) =
        MindNode(id = id, text = text, children = children)

    /** root → a (a1, a2), b, c */
    private fun sample(): MindNode = node(
        "root",
        "root",
        listOf(
            node("a", "a", listOf(node("a1"), node("a2"))),
            node("b"),
            node("c"),
        ),
    )

    private fun check(name: String, body: (Mismatch) -> Unit): Case {
        val m = Mismatch(name)
        runCatching { body(m) }.onFailure { m.fail("threw ${it.javaClass.simpleName}: ${it.message}") }
        return Case(name, m.failures)
    }

    /** Tiny assertion collector — keeps every failure, not just the first. */
    class Mismatch(private val name: String) {
        val failures = mutableListOf<String>()

        fun fail(message: String) {
            failures += message
        }

        fun eq(what: String, expected: Any?, actual: Any?) {
            if (expected != actual) fail("$what: expected $expected, got $actual")
        }

        fun isTrue(what: String, value: Boolean) {
            if (!value) fail(what)
        }

        fun isNull(what: String, value: Any?) {
            if (value != null) fail("$what: expected null, got $value")
        }
    }

    // ---------- MindTree ----------

    private fun treeEdits(): Case = check("tree/edits") { m ->
        val base = sample()
        val withChild = MindTree.insertChild(base, "a", node("a3"))
        m.eq("insertChild returns a tree", MindTree.count(withChild!!), 7)
        m.eq("appended last", MindTree.find(withChild, "a")!!.children.last().id, "a3")

        val atFront = MindTree.insertChild(base, "a", node("a0"), index = 0)!!
        m.eq("index 0 inserts first", MindTree.find(atFront, "a")!!.children.first().id, "a0")

        val above = MindTree.insertSibling(base, "b", node("b0"), above = true)!!
        m.eq("sibling above", MindTree.findParent(above, "b0")!!.children.map { it.id }, listOf("a", "b0", "b", "c"))

        val below = MindTree.insertSibling(base, "b", node("b1"), above = false)!!
        m.eq("sibling below", MindTree.findParent(below, "b1")!!.children.map { it.id }, listOf("a", "b", "b1", "c"))

        m.isNull("sibling of root is refused", MindTree.insertSibling(base, "root", node("x"), above = true))
        m.isNull("removing root is refused", MindTree.remove(base, "root"))

        val cut = MindTree.remove(base, "a")!!
        m.eq("remove drops the subtree", MindTree.count(cut), 3)
        m.isNull("removed node is gone", MindTree.find(cut, "a1"))

        val renamed = MindTree.rename(base, "b", "B!")!!
        m.eq("rename changes text", MindTree.find(renamed, "b")!!.text, "B!")
        m.eq("rename keeps the count", MindTree.count(renamed), MindTree.count(base))
        m.isNull("rename of a missing node is refused", MindTree.rename(base, "nope", "x"))

        m.eq("descendantCount", MindTree.descendantCount(MindTree.find(base, "a")!!), 2)
        m.eq("count", MindTree.count(base), 6)
    }

    private fun treeMoves(): Case = check("tree/moves") { m ->
        val base = sample()
        val swapped = MindTree.moveSibling(base, "c", 0)!!
        m.eq("moveSibling", MindTree.findParent(swapped, "c")!!.children.map { it.id }, listOf("c", "a", "b"))

        val into = MindTree.moveInto(base, "b", "a")!!
        m.eq("moveInto appends", MindTree.findParent(into, "b")!!.id, "a")
        m.eq("moveInto keeps the count", MindTree.count(into), MindTree.count(base))

        m.isNull("moveInto itself", MindTree.moveInto(base, "a", "a"))
        m.isNull("moveInto a descendant", MindTree.moveInto(base, "a", "a1"))
        m.isNull("moveInto from root", MindTree.moveInto(base, "root", "a"))
    }

    // ---------- MindLayout ----------

    /** Fixed content size, so geometry assertions are stable. */
    private fun measure(node: MindNode, maxWidth: Float): Pair<Float, Float> = 100f to 40f

    private fun layout(root: MindNode, structure: Structure) =
        MindLayout.layout(root, density = 1f, structure = structure, measure = ::measure)

    private fun layoutMind(): Case = check("layout/mind") { m ->
        val boxes = layout(sample(), Structure.MIND)
        m.eq("every visible node gets a box", boxes.size, 6)
        val root = boxes["root"]!!
        val a = boxes["a"]!!
        m.isTrue("child sits right of the root", a.left >= root.right)
        // Siblings must not overlap vertically (the whole point of the row gap).
        val b = boxes["b"]!!
        val c = boxes["c"]!!
        m.isTrue("siblings stack without overlap", b.bottom <= c.top || c.bottom <= b.top)
        m.isTrue("all boxes have width", boxes.values.all { it.width > 0f && it.height > 0f })
    }

    private fun layoutOtherStructures(): Case = check("layout/tree-org-timeline") { m ->
        val tree = sample()
        val t = layout(tree, Structure.TREE)
        m.isTrue("TREE indents children", t["a1"]!!.left > t["a"]!!.left)
        m.isTrue("TREE root is top-left", t["root"]!!.left <= t["a"]!!.left)

        val o = layout(tree, Structure.ORG)
        m.isTrue("ORG puts children below the root", o["a"]!!.top >= o["root"]!!.bottom)
        m.isTrue("ORG spreads siblings horizontally", o["a"]!!.left != o["b"]!!.left)

        val tl = layout(tree, Structure.TIMELINE)
        m.isTrue("TIMELINE lays the spine out horizontally", tl["a"]!!.left >= tl["root"]!!.right)
        m.isTrue("TIMELINE hangs branches below", tl["a1"]!!.top >= tl["a"]!!.bottom)
    }

    private fun layoutCollapsed(): Case = check("layout/collapsed") { m ->
        val folded = MindTree.setCollapsed(sample(), "a", true)!!
        val boxes = layout(folded, Structure.MIND)
        m.eq("children of a folded node are not laid out", boxes.containsKey("a1"), false)
        m.isTrue("the folded node itself is still there", boxes.containsKey("a"))

        // 1.2.2 regression: folding the ROOT used to throw (spans had no children).
        val foldedRoot = MindTree.setCollapsed(sample(), "root", true)!!
        val rootOnly = layout(foldedRoot, Structure.MIND)
        m.eq("folding the root shows only the root", rootOnly.keys, setOf("root"))

        val foldedTimeline = MindTree.setCollapsed(sample(), "root", true)!!
        m.eq(
            "folding the root is safe in every structure",
            Structure.entries.associateWith { s -> runCatching { layout(foldedTimeline, s) }.isSuccess },
            Structure.entries.associateWith { true },
        )
    }

    private fun layoutExplicitSize(): Case = check("layout/explicit-size") { m ->
        val styled = MindTree.setStyle(
            sample(),
            "b",
            NodeStyle(widthDp = 200, heightDp = 120),
        )!!
        val boxes = layout(styled, Structure.MIND)
        val b = boxes["b"]!!
        m.isTrue("explicit width is used", b.width >= 200f - 0.5f)
        m.isTrue("explicit height is used", b.height >= 120f - 0.5f)
        m.isTrue("auto nodes stay smaller", boxes["c"]!!.width < b.width)
    }

    // ---------- D6 node image ----------

    private fun nodeImages(): Case = check("node/image") { m ->
        val image = NodeImage(file = "a.jpg", width = 1280, height = 720)
        val base = sample()
        val withImage = MindTree.setImage(base, "b", image)!!
        m.eq("setImage stores the image", MindTree.find(withImage, "b")!!.image, image)
        m.eq("setImage keeps the node count", MindTree.count(withImage), MindTree.count(base))
        val cleared = MindTree.clearImage(withImage, "b")!!
        m.isNull("clearImage removes it", MindTree.find(cleared, "b")!!.image)
        m.isNull("setImage on a missing node is refused", MindTree.setImage(base, "nope", image))

        // 1280 px at density 2 = 640 dp wide → capped to 240 dp; 16:9 → 135 dp high.
        val (wideW, wideH) = MindLayout.imageSizeDp(image, density = 2f)
        m.isTrue("wide image capped to IMAGE_MAX_W", wideW <= LayoutConfig.IMAGE_MAX_W + 0.01f)
        m.isTrue("wide image keeps its aspect ratio", kotlin.math.abs(wideW / wideH - 16f / 9f) < 0.02f)

        // A tall photo is capped by height instead, otherwise a card becomes a column.
        val (tallW, tallH) = MindLayout.imageSizeDp(
            NodeImage("t.jpg", width = 600, height = 1600),
            density = 1f,
        )
        m.isTrue("tall image capped to IMAGE_MAX_H", tallH <= LayoutConfig.IMAGE_MAX_H + 0.01f)
        m.isTrue("tall image is still drawn", tallW > 0f)

        // The measuring callback is UI-side; this proves a node with an image gets a
        // taller box when the caller adds the image to the content height.
        val boxes = MindLayout.layout(withImage, density = 1f, structure = Structure.MIND) { node, maxWidth ->
            val img = node.image
            val imgH = if (img == null) {
                0f
            } else {
                MindLayout.imageSizeDp(img, density = 1f, maxWidthDp = maxWidth).second +
                    LayoutConfig.IMAGE_GAP
            }
            100f to 40f + imgH
        }
        m.isTrue("an image makes the card taller", boxes["b"]!!.height > boxes["c"]!!.height)
    }
}
