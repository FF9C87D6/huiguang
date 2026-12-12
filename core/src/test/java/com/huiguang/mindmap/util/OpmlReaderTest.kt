package com.huiguang.mindmap.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 1.3.111: the OPML reader, without a file or Android.
 *
 * The interesting parts are the depth walk (an `<outline>` may contain another
 * `<outline>`, and self-closing leaves are common) and the "several top-level
 * outlines" case, where a synthetic root has to keep everything.
 */
class OpmlReaderTest {

    private fun opml(body: String) = """
        <?xml version="1.0" encoding="UTF-8"?>
        <opml version="2.0">
          <head><title>Test</title></head>
          <body>
        $body
          </body>
        </opml>
    """.trimIndent()

    @Test
    fun nestingBecomesTree() {
        val root = OpmlReader.read(
            opml(
                """
                <outline text="Root">
                  <outline text="A">
                    <outline text="A1"/>
                    <outline text="A2"/>
                  </outline>
                  <outline text="B"/>
                </outline>
                """.trimIndent(),
            ),
        )
        assertNotNull(root)
        assertEquals("Root", root!!.text)
        assertEquals(listOf("A", "B"), root.children.map { it.text })
        assertEquals(listOf("A1", "A2"), root.children.first().children.map { it.text })
    }

    @Test
    fun severalTopLevelOutlinesGetSyntheticRoot() {
        val root = OpmlReader.read(
            opml(
                """
                <outline text="One"/>
                <outline text="Two"><outline text="Two-A"/></outline>
                """.trimIndent(),
            ),
            fallbackTitle = "导图",
        )
        assertNotNull(root)
        assertEquals("导图", root!!.text)
        assertEquals(listOf("One", "Two"), root.children.map { it.text })
        assertEquals(listOf("Two-A"), root.children.last().children.map { it.text })
    }

    @Test
    fun titleAttributeIsAFallbackForText() {
        val root = OpmlReader.read(opml("""<outline title="Only a title"/>"""))
        assertEquals("Only a title", root?.text)
    }

    @Test
    fun entitiesAreUnescapedAndAttributeOrderDoesNotMatter() {
        val root = OpmlReader.read(
            opml("""<outline _note="x" text="Tom &amp; Jerry &lt;1&gt;"/>"""),
        )
        assertEquals("Tom & Jerry <1>", root?.text)
    }

    @Test
    fun idsAreUniqueSoTheOutlineViewCanKeyOnThem() {
        val root = OpmlReader.read(
            opml(
                """
                <outline text="Root">
                  <outline text="A"><outline text="A1"/></outline>
                  <outline text="B"/>
                </outline>
                """.trimIndent(),
            ),
        )!!
        val ids = ArrayList<String>()
        fun walk(node: com.huiguang.mindmap.domain.MindNode) {
            ids.add(node.id)
            node.children.forEach(::walk)
        }
        walk(root)
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun noOutlineIsNullOrEmpty() {
        assertNull(OpmlReader.read("<opml version=\"2.0\"><body/></opml>"))
        assertNull(OpmlReader.read("not xml at all"))
        assertNull(OpmlReader.read(""))
    }
}
