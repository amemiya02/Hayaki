// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.libanki.sched.Counts.Queue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class StudyTextTest : RobolectricTest() {
    @Test
    fun `the number of a count has its own colour and weight`() {
        val strong = targetContext.resources.queueCountText(Queue.NEW, 12, Color.Blue)
        val quiet = targetContext.resources.queueCountText(Queue.NEW, 0, Color.Gray, FontWeight.Normal)

        assertEquals("12 new", strong.text)
        assertEquals(SpanStyle(color = Color.Blue, fontWeight = FontWeight.SemiBold), strong.spanStyles.single().item)
        assertEquals("12", strong.text.substring(strong.spanStyles.single().start, strong.spanStyles.single().end))
        assertEquals("0 new", quiet.text)
        assertEquals(SpanStyle(color = Color.Gray, fontWeight = FontWeight.Normal), quiet.spanStyles.single().item)
    }

    @Test
    fun `a figure has a space that does not break before its Chinese or Japanese unit`() {
        assertEquals("14\u00A0分钟", withUnitSpaces("14分钟"))
        assertEquals("2\u00A0小时 5\u00A0分钟", withUnitSpaces("2小时5分钟"))
        assertEquals("2\u00A0時間 5\u00A0分", withUnitSpaces("2 時間 5 分"))
        assertEquals("2 hr, 5 min", withUnitSpaces("2 hr, 5 min"))
    }

    @Test
    fun `thousands are grouped`() {
        assertEquals("1,234", targetContext.resources.formatCount(1234))
        assertEquals("1,234 new", targetContext.resources.queueCount(Queue.NEW, 1234))
    }
}
