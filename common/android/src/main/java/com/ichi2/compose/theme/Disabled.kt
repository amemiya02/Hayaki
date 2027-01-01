// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics

/** What is disabled keeps its place, its shape and its border. Its text and icons fade to this part of the ink, */
const val DISABLED_CONTENT_ALPHA = 0.38f

/** and a filled container becomes this part of it. */
const val DISABLED_CONTAINER_ALPHA = 0.12f

/** A text that fades with its control says so itself: what checks the contrast looks at the text, and not at the control around it */
fun Modifier.enabledText(enabled: Boolean): Modifier = if (enabled) this else semantics { disabled() }
