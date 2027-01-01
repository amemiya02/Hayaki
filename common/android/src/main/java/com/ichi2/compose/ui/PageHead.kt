// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.compose.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ichi2.compose.theme.foundation

/**
 * The head of a page that speaks: one that is empty or failed, Finished, or one that asks for a permission. It stands at the
 * start of the page's margin, 24dp below the top bar, and is never centred in an empty screen.
 *
 * @param lines what the title means for the person, up to three lines in all
 * @param actions a page's main button of 56dp, or tonal ones of 40dp
 */
@Composable
fun PageHead(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    lines: List<String> = emptyList(),
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val foundation = MaterialTheme.foundation
    Column(modifier.padding(top = 24.dp)) {
        Box(
            Modifier.size(foundation.spacing.pageMark).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(24.dp), tint = foundation.colors.onBackgroundMuted)
        }
        Text(
            title,
            Modifier.padding(top = 16.dp).semantics { heading() },
            style = foundation.type.pageTitle,
            color = foundation.colors.onBackground,
        )
        lines.forEachIndexed { index, line ->
            Text(
                line,
                Modifier.padding(top = if (index == 0) 8.dp else 0.dp),
                style = foundation.type.lead,
                color = foundation.colors.onBackgroundMuted,
            )
        }
        if (actions != null) {
            Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
    }
}
