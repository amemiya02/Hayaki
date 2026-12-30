// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.instanteditor

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.ichi2.anki.instanteditor.InstantEditorViewModelTest.Companion.runInstantEditorViewModelTest
import com.ichi2.testutils.JvmTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class InstantEditorViewModelParameterizedTest : JvmTest() {
    @get:Rule
    val instantTaskExecutor = InstantTaskExecutorRule()

    @JvmField // required for Parameter
    @Parameterized.Parameter(0)
    var input: String? = null

    @JvmField // required for Parameter
    @Parameterized.Parameter(1)
    var expected: String? = null

    @Test
    fun `buildClozeText punctuation handling`() =
        runInstantEditorViewModelTest {
            val result = buildClozeText(input!!)
            assertEquals(expected, result)
            val undone = buildClozeText(result)
            assertEquals("applying buildClozeText twice should not change the input", input, undone)
        }

    companion object {
        @Parameterized.Parameters(name = "{0} -> {1}")
        @JvmStatic // required for initParameters
        fun initParameters(): Collection<Array<out Any>> =
            listOf(
                arrayOf("Student's", "{{c1::Student's}}"),
                arrayOf("Note(s)", "{{c1::Note(s)}}"),
                arrayOf("20%", "{{c1::20}}%"),
                arrayOf("hello-world", "{{c1::hello-world}}"),
                arrayOf("hello_world", "{{c1::hello_world}}"),
                arrayOf("(hello)", "({{c1::hello}})"),
                arrayOf("[hello]", "[{{c1::hello}}]"),
                arrayOf("{hello}", "{{{c1::hello}}}"),
                arrayOf("test,", "{{c1::test}},"),
                arrayOf("{{c1::test}},", "test,"),
                arrayOf("3.14", "{{c1::3.14}}"),
                arrayOf("and/or", "{{c1::and/or}}"),
                arrayOf("10:30", "{{c1::10:30}}"),
                arrayOf("U.S.", "{{c1::U.S}}."),
                arrayOf("f(g(x)),", "{{c1::f(g(x))}},"),
                arrayOf("https://example.com/a?b=1", "{{c1::https://example.com/a?b=1}}"),
                arrayOf("\uD83D\uDE00", "{{c1::\uD83D\uDE00}}"),
                arrayOf("...", "{{c1::...}}"),
                arrayOf("};", "{{c1::};}}"),
                arrayOf("}", "{{c1::}}}"),
                arrayOf("-}}.", "{{c1::-}}}}."),
                arrayOf("「東京」", "「{{c1::東京}}」"),
                arrayOf("今天很冷，我想回家。", "{{c1::今天很冷，我想回家}}。"),
                // a second "::" would make the rest a hint, and "}}" would end the cloze
                arrayOf("std::vector", "{{c1::std}}::vector"),
                arrayOf("{{a}}{{b}}", "{{{{c1::a}}}}{{b}}"),
                arrayOf("""\frac{a}{b}""", """\{{c1::frac{a}{b}}}"""),
            )
    }
}
