// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.text.TextUtils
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.common.android.themes.interfaceTypeface
import com.ichi2.anki.libanki.Decks
import com.ichi2.anki.preferences.SegmentedGroup
import com.ichi2.anki.preferences.SegmentedGroupCaption
import com.ichi2.anki.study.BarSegment
import com.ichi2.anki.study.SegmentedBar
import com.ichi2.anki.ui.formatCount
import com.ichi2.anki.ui.internationalization.trCase
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.DockedAction
import com.ichi2.compose.ui.Placeholder
import com.ichi2.compose.ui.TextAction
import com.ichi2.compose.ui.TonalButton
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
    onHeadingHeightPx: (Int) -> Unit = {},
    startCustomActions: List<CustomAccessibilityAction> = emptyList(),
    descriptionExpanded: Boolean = false,
    onExpandDescription: (() -> Unit)? = null,
) {
    val paper = MaterialTheme.foundation
    Column(
        Modifier
            .fillMaxSize()
            .background(paper.colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .semantics { testTagsAsResourceId = true },
    ) {
        if (state == StudyOptionsState.Loading) {
            StudyOptionsLoadingPlaceholder(inPane = inPane)
            return@Column
        }
        key(state.deckIdOrNull()) {
            val counts = state.dataOrNull()
            val showDockedStart = state is StudyOptionsState.StudyOptions
            val showDockedCustomStudy = state is StudyOptionsState.Congrats && !state.isDynamic
            val hasDockedAction = showDockedStart || showDockedCustomStudy
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("study_options_scroll")
                    .verticalScroll(scrollState)
                    .padding(horizontal = paper.spacing.screenMargin)
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                val path = Decks.path(state.deckNameOrNull().orEmpty())
                val parents = path.dropLast(1).joinToString(" › ").takeIf { it.isNotEmpty() }
                if (!inPane) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { onHeadingHeightPx(it.height) },
                    ) {
                        if (parents != null) {
                            Text(
                                text = parents,
                                color = paper.colors.onBackgroundMuted,
                                style = paper.type.caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = path.lastOrNull().orEmpty(),
                            modifier = Modifier.semantics { heading() }.testTag("study_deck_title"),
                            color = paper.colors.onBackground,
                            style = paper.type.pageTitle,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                } else if (parents != null) {
                    Text(
                        text = parents,
                        color = paper.colors.onBackgroundMuted,
                        style = paper.type.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }

                if (counts != null && (state !is StudyOptionsState.Congrats || state.isDynamic)) {
                    StudyOptionsCounts(counts)
                }

                val description =
                    if (state.isFiltered()) {
                        stringResource(CommonString.dyn_deck_desc)
                    } else {
                        (state as? StudyOptionsState.StudyOptions)?.deckDescription.orEmpty()
                    }
                if (description.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    DeckDescription(
                        html = description,
                        mediaDir = mediaDir,
                        expanded = descriptionExpanded,
                        onExpand = onExpandDescription,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            if (showDockedStart && counts != null) {
                val totalToday = counts.newCardsToday + counts.lrnCardsToday + counts.revCardsToday
                val label =
                    if (totalToday > 0) {
                        pluralStringResource(R.plurals.study_options_start_count, totalToday, totalToday)
                    } else {
                        stringResource(CommonString.studyoptions_start)
                    }
                val actionModifier =
                    Modifier
                        .testTag("studyoptions_start")
                        .then(
                            if (startCustomActions.isNotEmpty()) {
                                Modifier.semantics { customActions = startCustomActions }
                            } else {
                                Modifier
                            },
                        )
                DockedAction(
                    label = label,
                    onClick = onStart,
                    modifier = actionModifier,
                )
            } else if (showDockedCustomStudy) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                        .padding(start = paper.spacing.screenMargin, top = 12.dp, end = paper.spacing.screenMargin, bottom = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    TonalButton(
                        label = trCase().customStudy(),
                        onClick = onCustomStudy,
                        size = ButtonSize.Large,
                        modifier =
                            Modifier
                                .widthIn(max = DOCKED_MAX_WIDTH)
                                .fillMaxWidth()
                                .heightIn(min = paper.spacing.answerButton)
                                .testTag("studyoptions_start"),
                    )
                }
            } else if (!hasDockedAction) {
                Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)))
            }
        }
    }
}

/** Today's three figures with their 6dp bar in a 20dp Surface card, then totals as 56dp rows. */
@Composable
private fun StudyOptionsCounts(counts: DeckStudyData) {
    val foundation = MaterialTheme.foundation
    val signals = LocalHayakiSignals.current
    val isLargeText = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
    Column(Modifier.testTag("study_counts"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(foundation.shapes.group)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val figures =
                listOf(
                    TodayFigure(TR.actionsNew(), counts.newCardsToday, counts.buriedNew, signals.new, "study_new"),
                    TodayFigure(TR.schedulingLearning(), counts.lrnCardsToday, counts.buriedLearning, signals.learning, "study_learning"),
                    TodayFigure(TR.decksReviewHeader(), counts.revCardsToday, counts.buriedReview, signals.due, "study_review"),
                )
            if (isLargeText) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (figure in figures) TodayFigureBlock(figure)
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (figure in figures) TodayFigureBlock(figure, Modifier.weight(1f))
                }
            }
            SegmentedBar(
                segments =
                    listOf(
                        BarSegment(counts.newCardsToday, signals.new),
                        BarSegment(counts.lrnCardsToday, signals.learning),
                        BarSegment(counts.revCardsToday, signals.due),
                    ),
            )
        }
        Column {
            SegmentedGroup {
                row { isFirst, isLast ->
                    TotalRow(
                        label = stringResource(CommonString.studyoptions_total_new_label),
                        value = counts.totalNewCards,
                        isFirst = isFirst,
                        isLast = isLast,
                    )
                }
                row { isFirst, isLast ->
                    TotalRow(
                        label = stringResource(CommonString.studyoptions_total_label),
                        value = counts.numberOfCardsInDeck,
                        isFirst = isFirst,
                        isLast = isLast,
                    )
                }
            }
            if (counts.hasBuriedCards) SegmentedGroupCaption(AnnotatedString(TR.studyingCountsDiffer()))
        }
    }
}

private data class TodayFigure(
    val label: String,
    val value: Int,
    val buried: Int,
    val color: Color,
    val tag: String,
)

@Composable
private fun TodayFigureBlock(
    figure: TodayFigure,
    modifier: Modifier = Modifier,
) {
    val paper = MaterialTheme.foundation
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = LocalResources.current.formatCount(figure.value),
            modifier = Modifier.testTag(figure.tag),
            color = if (figure.value == 0) paper.colors.onBackgroundMuted else figure.color,
            style = paper.type.summary.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
        Text(
            text = figure.label,
            style = paper.type.caption,
            color = paper.colors.onBackgroundMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (figure.buried > 0) {
            Text(
                text = pluralStringResource(R.plurals.study_options_buried_plus, figure.buried, figure.buried),
                style = paper.type.caption.copy(fontFeatureSettings = "tnum"),
                color = paper.colors.onBackgroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TotalRow(
    label: String,
    value: Int,
    isFirst: Boolean,
    isLast: Boolean,
) {
    val paper = MaterialTheme.foundation
    Row(
        modifier =
            Modifier
                .segment(isFirst, isLast)
                .heightIn(min = paper.spacing.listRow)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, Modifier.weight(1f), style = paper.type.rowTitle, color = paper.colors.onBackground)
        Text(
            text = LocalResources.current.formatCount(value),
            color = if (value == 0) paper.colors.onBackgroundMuted else paper.colors.onBackground,
            style = paper.type.studyTitle.copy(fontFeatureSettings = "tnum"),
        )
    }
}

/** Loading state using the exact same layout with still placeholders — no spinner. */
@Composable
private fun StudyOptionsLoadingPlaceholder(inPane: Boolean) {
    val paper = MaterialTheme.foundation
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = paper.spacing.screenMargin)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!inPane) {
            Placeholder(width = 180.dp, height = 28.dp)
            Spacer(Modifier.height(8.dp))
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(paper.shapes.group)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(3) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Placeholder(width = 40.dp, height = 22.dp)
                        Placeholder(width = 56.dp, height = 12.dp)
                    }
                }
            }
            Placeholder(width = 240.dp, height = 6.dp, modifier = Modifier.fillMaxWidth())
        }
        SegmentedGroup {
            row { isFirst, isLast ->
                Row(
                    Modifier
                        .segment(isFirst, isLast)
                        .heightIn(min = paper.spacing.listRow)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Placeholder(width = 112.dp, height = 14.dp)
                    Placeholder(width = 36.dp, height = 14.dp)
                }
            }
            row { isFirst, isLast ->
                Row(
                    Modifier
                        .segment(isFirst, isLast)
                        .heightIn(min = paper.spacing.listRow)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Placeholder(width = 96.dp, height = 14.dp)
                    Placeholder(width = 44.dp, height = 14.dp)
                }
            }
        }
    }
}

/** Preserve clickable HTML spans and asynchronously resolved collection images, capped at 8 lines until expanded. */
@Composable
private fun DeckDescription(
    html: String,
    mediaDir: File?,
    expanded: Boolean = false,
    onExpand: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val paper = MaterialTheme.foundation
    val scope = rememberCoroutineScope()
    var localExpanded by remember(html) { mutableStateOf(expanded) }
    val isExpanded = if (onExpand != null) expanded else localExpanded
    var truncated by remember(html) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        key(html, mediaDir) {
            AndroidView(
                modifier = Modifier.fillMaxWidth(),
                factory = { context ->
                    TextView(context).apply {
                        id = R.id.studyoptions_deck_description
                        setTextAppearance(com.ichi2.anki.common.android.R.style.TextAppearance_Foundation_Body)
                        typeface = context.interfaceTypeface()
                        movementMethod = LinkMovementMethod.getInstance()
                        text =
                            StudyOptionsFragment.formatDescription(
                                html,
                                mediaDir?.let { CollectionMediaImageGetter(context, this, it, scope) },
                            )
                    }
                },
                update = { view ->
                    view.setTextColor(paper.colors.onBackground.toArgb())
                    view.setLinkTextColor(paper.colors.emphasis.toArgb())
                    view.maxLines = if (isExpanded) Int.MAX_VALUE else DESCRIPTION_MAX_LINES
                    view.ellipsize = if (isExpanded) null else TextUtils.TruncateAt.END
                    view.post {
                        val layout = view.layout
                        if (!isExpanded && layout != null && layout.lineCount > 0) {
                            truncated =
                                layout.lineCount > DESCRIPTION_MAX_LINES ||
                                layout.getEllipsisCount(layout.lineCount - 1) > 0
                        }
                    }
                },
            )
        }
        if (truncated && !isExpanded) {
            TextAction(
                label = stringResource(R.string.study_options_expand_description),
                onClick = {
                    if (onExpand != null) onExpand() else localExpanded = true
                },
            )
        }
    }
}

private const val DESCRIPTION_MAX_LINES = 8
private const val LARGE_TEXT_SCALE = 1.75f
private val DOCKED_MAX_WIDTH = 640.dp
