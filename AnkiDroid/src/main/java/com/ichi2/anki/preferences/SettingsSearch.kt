// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

internal fun highlightSearchMatch(
    text: String,
    query: String,
) = buildAnnotatedString {
    append(text)
    for (term in query.searchTerms()) {
        var start = text.indexOf(term, ignoreCase = true)
        while (start >= 0) {
            val end = start + term.length
            addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, end)
            start = text.indexOf(term, startIndex = end, ignoreCase = true)
        }
    }
}
