// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.multimedia

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CommonString
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.PrimaryButton

/** Save, at the end of an app bar (retained for PageFragment until Package 5 migrates it to ScreenTitleBar.primaryAction). */
@Composable
internal fun SaveButton(onSave: () -> Unit) {
    PrimaryButton(
        label = stringResource(CommonString.save),
        onClick = onSave,
        size = ButtonSize.Small,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}
