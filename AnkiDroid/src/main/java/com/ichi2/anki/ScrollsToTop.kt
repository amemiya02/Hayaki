// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import com.ichi2.compose.theme.foundation
import kotlinx.coroutines.launch

/** The page of a tab. A second tap on the tab leads back to its top. */
interface ScrollsToTop {
    /** @return whether there was a way to go */
    fun scrollToTop(): Boolean
}

/** The way to the top of a list which is only composed while its tab is open */
internal class TopOfList {
    private var scrollOpenList: (() -> Boolean)? = null

    fun scroll(): Boolean = scrollOpenList?.invoke() == true

    @Composable
    fun Follow(list: LazyListState) {
        val scope = rememberCoroutineScope()
        val motion = MaterialTheme.foundation.motion
        DisposableEffect(list, motion) {
            scrollOpenList = {
                val isAway = list.canScrollBackward
                if (isAway) scope.launch { if (motion.enabled) list.animateScrollToItem(0) else list.scrollToItem(0) }
                isAway
            }
            onDispose { scrollOpenList = null }
        }
    }
}
