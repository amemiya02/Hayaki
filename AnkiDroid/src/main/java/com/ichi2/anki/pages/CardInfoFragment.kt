// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.os.Bundle
import android.view.View
import androidx.annotation.VisibleForTesting
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.R
import org.json.JSONObject

class CardInfoFragment : PageFragment() {
    override val pagePath: String by lazy {
        val cardId = requireArguments().getLong(ARG_CARD_ID)
        "card-info/$cardId"
    }

    override fun onCreateWebViewClient(savedInstanceState: Bundle?): PageWebViewClient =
        PageWebViewClient().apply {
            onPageFinishedCallbacks.add { webView ->
                webView.evaluateJavascript(
                    buildRatingLabelsScript(
                        again = TR.studyingAgain(),
                        hard = TR.studyingHard(),
                        good = TR.studyingGood(),
                        easy = TR.studyingEasy(),
                    ),
                    null,
                )
            }
        }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        pageTitle = getString(R.string.card_info_screen_title)
    }

    companion object {
        const val ARG_CARD_ID = "cardId"
        const val ARG_TITLE = "title"

        @VisibleForTesting
        internal fun buildRatingLabelsScript(
            again: String,
            hard: String,
            good: String,
            easy: String,
        ): String {
            val map =
                JSONObject(
                    mapOf(
                        "1" to again,
                        "2" to hard,
                        "3" to good,
                        "4" to easy,
                    ),
                ).toString()
            return """
                (function() {
                    var labels = $map;
                    function labelRatings() {
                        var cells = document.querySelectorAll('.revlog-table .column:nth-child(3) .column-content > div');
                        for (var i = 0; i < cells.length; i++) {
                            var cell = cells[i];
                            if (cell.dataset.hayakiRating) continue;
                            var raw = (cell.textContent || '').trim();
                            if (Object.prototype.hasOwnProperty.call(labels, raw)) {
                                cell.dataset.hayakiRating = raw;
                                cell.textContent = labels[raw];
                            }
                        }
                        return cells.length > 0;
                    }
                    if (labelRatings()) return;
                    var observer = new MutationObserver(function() {
                        if (labelRatings()) observer.disconnect();
                    });
                    if (document.body) {
                        observer.observe(document.body, { childList: true, subtree: true, characterData: true });
                    }
                    setTimeout(function() { observer.disconnect(); }, 10000);
                })();
                """.trimIndent()
        }
    }
}
