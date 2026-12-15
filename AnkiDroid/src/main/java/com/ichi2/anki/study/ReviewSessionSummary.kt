// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import android.content.Intent
import android.os.Parcelable
import androidx.core.content.IntentCompat
import kotlinx.parcelize.Parcelize

/** The ratings recorded and answer time spent in this visit to the reviewer. */
@Parcelize
data class ReviewSessionSummary(
    val again: Int,
    val hard: Int,
    val good: Int,
    val easy: Int,
    val elapsedMillis: Long,
) : Parcelable {
    val reviewCount: Int get() = again + hard + good + easy

    /** The share of the answers rated Good or Easy, from 0 to 1 */
    val goodOrEasyShare: Float get() = if (reviewCount == 0) 0f else (good + easy).toFloat() / reviewCount

    internal fun toIntent(): Intent = Intent().putExtra(EXTRA_SESSION_SUMMARY, this)

    companion object {
        internal const val EXTRA_SESSION_SUMMARY = "com.ichi2.anki.reviewSessionSummary"

        fun fromIntent(intent: Intent?): ReviewSessionSummary? =
            intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_SESSION_SUMMARY, ReviewSessionSummary::class.java) }
    }
}
