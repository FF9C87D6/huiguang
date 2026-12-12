package com.huiguang.mindmap.util

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 1.3.111: the XMind reader (Zen format: a zip whose `content.json` holds the sheets).
 *
 * The zip is built in memory, so the test never needs a real `.xmind` next to the
 * sources — and it can cover the two failure modes that matter on a device: not a
 * zip at all, and a zip without `content.json` (XMind 8's legacy XML).
 */
class XmindReaderTest {

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun content(sheets: String) = zip("content.json" to sheets, "metadata.json" to "{}")

    @Test
    fun rootTopicBecomesRootAndAttachedChildrenBecomeBranches() {
        val bytes = content(
            """
            [{
              "id": "sheet-1",
              "rootTopic": {
                "id": "t0",
                "title": "年度计划",
                "children": {
                  "attached": [
                    { "id": "t1", "title": "工作", "children": { "attached": [
                        { "id": "t1a", "title": "季度目标" }
                    ]}},
                    { "id": "t2", "title": "生活" }
                  ]
                }
              }
            }]
            """.trimIndent(),
        )
        val root = XmindReader.read(bytes)
        assertNotNull(root)
        assertEquals("年度计划", root!!.text)
        assertEquals(listOf("工作", "生活"), root.children.map { it.text })
        assertEquals(listOf("季度目标"), root.children.first().children.map { it.text })
    }

    @Test
    fun missingTitleFallsBackToTheGivenName() {
        val bytes = content("""[{"rootTopic": {"id": "t0"}}]""")
        assertEquals("导入的导图", XmindReader.read(bytes)?.text)
    }

    @Test
    fun idsAreUnique() {
        val bytes = content(
            """
            [{"rootTopic": {"title": "R", "children": {"attached": [
              {"title": "A"}, {"title": "B"}
            ]}}}]
            """.trimIndent(),
        )
        val root = XmindReader.read(bytes)!!
        val ids = listOf(root.id) + root.children.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun notAZipOrNoUsableContentJsonIsNull() {
        assertNull(XmindReader.read(byteArrayOf(1, 2, 3, 4)))
        // XMind 8 wrote `content.xml`; the Zen reader only knows `content.json`.
        assertNull(XmindReader.read(zip("content.xml" to "<xmind-content/>")))
        assertNull(XmindReader.read(zip("content.json" to "not json")))
    }
}
