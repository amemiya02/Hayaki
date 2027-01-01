// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import android.content.res.Resources
import android.icu.text.MeasureFormat
import android.icu.text.MeasureFormat.FormatWidth
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.libanki.sched.Counts.Queue
import java.text.NumberFormat
import java.util.Locale
import com.ichi2.anki.common.android.R as CommonR

private val Resources.locale: Locale get() = configuration.locales[0]

/**
 * A length of time in the interface's language: "14 min", "2 hr, 5 min". Screen readers get it in
 * full words, with [width] [FormatWidth.WIDE]: "14 minutes".
 */
internal fun Resources.minutesText(
    minutes: Int,
    width: FormatWidth = FormatWidth.SHORT,
): String {
    val measures =
        buildList {
            if (minutes >= 60) add(Measure(minutes / 60, MeasureUnit.HOUR))
            if (minutes < 60 || minutes % 60 > 0) add(Measure(minutes % 60, MeasureUnit.MINUTE))
        }
    return withUnitSpaces(MeasureFormat.getInstance(locale, width).formatMeasures(*measures.toTypedArray()))
}

private const val CJK = "[\\u3040-\\u30FF\\u3400-\\u9FFF]"
private val FIGURE_BEFORE_UNIT = Regex("(\\d)[\\s\\u00A0]*(?=$CJK)")
private val FIGURE_AFTER_UNIT = Regex("($CJK)(?=\\d)")

/**
 * "2 小时 5 分钟": a figure and its Chinese or Japanese unit have a space between them, as in the texts of
 * `res/values-zh-rCN` and `res/values-ja`, and never part at the end of a line. Android's own data has no
 * space there in Chinese and one that breaks in Japanese.
 */
internal fun withUnitSpaces(text: String): String = text.replace(FIGURE_BEFORE_UNIT, "$1\u00A0").replace(FIGURE_AFTER_UNIT, "$1 ")

/** "about 14 minutes", for screen readers */
internal fun Resources.spokenMinutesLeft(minutes: Int): String =
    getString(CommonR.string.today_time, minutesText(minutes.coerceAtLeast(1), FormatWidth.WIDE))

/**
 * "12 new": the Cards left in [queue], under the Engine's name for it. A caption sets the name in
 * lower case, and each language puts the number where it belongs.
 */
internal fun Resources.queueCount(
    queue: Queue,
    count: Int,
): String = getString(CommonR.string.queue_count, formatCount(count), queueWord(queue))

internal fun Resources.queueWord(queue: Queue): String = queue.title().lowercase(locale)

/** [queueCount] with the number in [color] and [weight]; the rest takes the style of the text around it. */
internal fun Resources.queueCountText(
    queue: Queue,
    count: Int,
    color: Color,
    weight: FontWeight = FontWeight.SemiBold,
): AnnotatedString {
    val text = queueCount(queue, count)
    val number = formatCount(count)
    val start = text.indexOf(number)
    return buildAnnotatedString {
        append(text)
        addStyle(SpanStyle(color = color, fontWeight = weight), start, start + number.length)
    }
}

/** "12 new, 4 learning, 20 due", for screen readers */
internal fun Resources.spokenCounts(counts: Counts): String =
    Queue.entries.joinToString(getString(CommonR.string.spoken_separator)) { queueCount(it, counts.of(it)) }

/** Facts read as one item, each its own sentence */
internal fun Resources.spokenSentences(sentences: List<String>): String =
    sentences.joinToString("") { getString(CommonR.string.spoken_sentence, it) }.trimEnd()

/** "1,234", grouped as the interface's language does it */
internal fun Resources.formatCount(count: Int): String = NumberFormat.getIntegerInstance(locale).format(count)
