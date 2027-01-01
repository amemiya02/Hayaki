// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.text.method.LinkMovementMethod
import android.widget.TextView
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.common.android.themes.interfaceTypeface
import com.ichi2.anki.libanki.Decks
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.preferences.SegmentedGroupCaption
import com.ichi2.anki.ui.formatCount
import com.ichi2.anki.ui.internationalization.trCase
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.segment
import com.ichi2.ui.CollectionMediaImageGetter
import java.io.File

@Composable
internal fun StudyOptionsScreen(
    state: StudyOptionsState,
    scrollState: ScrollState,
    inPane: Boolean,
    mediaDir: File?,
    onStart: () -> Unit,
    onCustomStudy: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    Row(
        Modifier
            .fillMaxSize()
            .background(paper.colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .semantics { testTagsAsResourceId = true },
    ) {
        if (inPane) {
            Spacer(
                Modifier
                    .fillMaxHeight()
                    .width(paper.shapes.hairline)
                    .background(paper.colors.outline)
                    .testTag("study_pane_rule"),
            )
        }
        if (state == StudyOptionsState.Loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Row
        }
        key(state.deckIdOrNull()) {
            Column(Modifier.fillMaxSize().padding(horizontal = paper.spacing.screenMargin, vertical = 12.dp)) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("study_options_scroll")
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val name = Decks.path(state.deckNameOrNull().orEmpty())
                    if (name.size > 1) {
                        Text(
                            name.dropLast(1).joinToString(" › "),
                            Modifier.padding(horizontal = 16.dp),
                            color = paper.colors.onBackgroundMuted,
                            style = paper.type.body,
                        )
                    }
                    // on a phone the app bar names the Deck
                    if (inPane) {
                        Text(
                            name.last(),
                            Modifier.padding(horizontal = 16.dp).semantics { heading() }.testTag("study_deck_title"),
                            color = paper.colors.onBackground,
                            style = paper.type.summary,
                        )
                    }
                    val counts = state.dataOrNull()
                    if (counts != null && (state !is StudyOptionsState.Congrats || state.isDynamic)) Counts(counts)
                    val description =
                        if (state.isFiltered()) {
                            stringResource(CommonString.dyn_deck_desc)
                        } else {
                            (state as? StudyOptionsState.StudyOptions)?.deckDescription.orEmpty()
                        }
                    if (description.isNotEmpty()) {
                        DeckDescription(
                            description,
                            mediaDir,
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
                if (state is StudyOptionsState.StudyOptions || (state is StudyOptionsState.Congrats && !state.isDynamic)) {
                    Button(
                        onClick = if (state is StudyOptionsState.StudyOptions) onStart else onCustomStudy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = paper.spacing.primaryButton).testTag("studyoptions_start"),
                        shape = paper.shapes.large,
                    ) {
                        Text(
                            if (state is StudyOptionsState.StudyOptions) {
                                stringResource(CommonString.studyoptions_start)
                            } else {
                                trCase().customStudy()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The Cards of today, then those of the whole Deck */
@Composable
private fun Counts(counts: DeckStudyData) {
    val colors = MaterialTheme.foundation.colors
    Column {
        SegmentedGroup(Modifier.testTag("study_counts")) {
            row { isFirst, isLast ->
                Column(Modifier.segment(isFirst, isLast).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    CountRow(TR.actionsNew(), counts.newCardsToday, counts.buriedNew, colors.countNew, "study_new")
                    CountRow(
                        TR.schedulingLearning(),
                        counts.lrnCardsToday,
                        counts.buriedLearning,
                        colors.countLearning,
                        "study_learning",
                    )
                    CountRow(TR.decksReviewHeader(), counts.revCardsToday, counts.buriedReview, colors.countDue, "study_review")
                }
            }
            row { isFirst, isLast ->
                Column(Modifier.segment(isFirst, isLast).padding(horizontal = 16.dp, vertical = 8.dp)) {
                    CountRow(stringResource(CommonString.studyoptions_total_new_label), counts.totalNewCards)
                    CountRow(stringResource(CommonString.studyoptions_total_label), counts.numberOfCardsInDeck)
                }
            }
        }
        if (counts.hasBuriedCards) SegmentedGroupCaption(AnnotatedString(TR.studyingCountsDiffer()))
    }
}

@Composable
private fun CountRow(
    label: String,
    value: Int,
    buried: Int = 0,
    color: Color = MaterialTheme.foundation.colors.onBackground,
    tag: String? = null,
) {
    val paper = MaterialTheme.foundation
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f), style = paper.type.rowTitle, color = paper.colors.onBackground)
        if (buried > 0) {
            Text(
                pluralStringResource(CommonPlurals.studyoptions_buried_count, buried, buried),
                style = paper.type.body,
                color = paper.colors.onBackgroundMuted,
            )
        }
        Text(
            LocalResources.current.formatCount(value),
            if (tag != null) Modifier.testTag(tag) else Modifier,
            color = if (value == 0) paper.colors.onBackgroundMuted else color,
            style = paper.type.studyTitle.copy(fontFeatureSettings = "tnum"),
        )
    }
}

/** Preserve clickable HTML spans and asynchronously resolved collection images. */
@Composable
private fun DeckDescription(
    html: String,
    mediaDir: File?,
    modifier: Modifier = Modifier,
) {
    val paper = MaterialTheme.foundation
    val scope = rememberCoroutineScope()
    key(html, mediaDir) {
        AndroidView(
            modifier = modifier.fillMaxWidth(),
            factory = { context ->
                TextView(context).apply {
                    id = R.id.studyoptions_deck_description
                    setTextAppearance(com.ichi2.anki.common.android.R.style.TextAppearance_Foundation_Body)
                    typeface = context.interfaceTypeface()
                    movementMethod = LinkMovementMethod.getInstance()
                    text =
                        StudyOptionsFragment.formatDescription(html, mediaDir?.let { CollectionMediaImageGetter(context, this, it, scope) })
                }
            },
            update = {
                it.setTextColor(paper.colors.onBackground.toArgb())
                it.setLinkTextColor(paper.colors.emphasis.toArgb())
            },
        )
    }
}
