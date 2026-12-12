package com.huiguang.mindmap.domain

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.13: the JUnit face of [SelfCheck].
 *
 * The cases themselves live in `SelfCheck.kt` because the app builds offline and the
 * debug page needs them without a test runner. This test only asserts that every case
 * passes, so the two can never drift: add a check to `SelfCheck` and it is covered by
 * `./gradlew :core:testReleaseUnitTest` automatically.
 */
class SelfCheckTest {

    @Test
    fun everyCoreSelfCheckPasses() {
        val cases = SelfCheck.run()
        assertTrue("no checks were run", cases.isNotEmpty())
        val broken = cases.filterNot { it.ok }
        assertTrue(
            "core self-check failures:\n" + broken.joinToString("\n") { c ->
                "${c.name}: ${c.failures.joinToString("; ")}"
            },
            broken.isEmpty(),
        )
    }
}
