// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.misc

import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

/**
 * Keep the release device check's selection valid as device tests are renamed or removed: the
 * device runs the tests it finds, and reports "OK" without a word about the others.
 */
class ReleaseDeviceTestsTest {
    @Test
    fun `release device check selects existing device tests`() {
        // Unit tests run in the AnkiDroid module directory.
        val script = File("../.github/run_hayaki_release_device.sh").readText()
        val selected =
            Regex("""(com(?:\.[a-z]\w*)+\.[A-Z]\w*Test)\b(?:#(\w+))?""")
                .findAll(script)
                .map { it.groupValues[1] to it.groupValues[2] }
                .toList()

        assertTrue(selected.isNotEmpty(), "No device tests selected in run_hayaki_release_device.sh")
        for ((className, method) in selected) {
            val source = File("src/androidTest/java/${className.replace('.', '/')}.kt")
            assertTrue(source.exists(), "$className no longer exists; update run_hayaki_release_device.sh")
            assertTrue(
                Regex("""@Test\s+fun ${method.ifEmpty { """\w+""" }}\(""").containsMatchIn(source.readText()),
                "$className has no test '$method'; update run_hayaki_release_device.sh",
            )
        }
    }
}
