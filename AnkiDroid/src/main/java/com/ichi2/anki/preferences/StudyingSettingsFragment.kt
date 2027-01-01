// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import anki.collection.opChanges
import anki.config.Preferences
import anki.zz_hayaki.RwkvModel
import anki.zz_hayaki.RwkvStatusResponse
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonPlurals
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.analytics.Analytics
import com.ichi2.anki.common.analytics.AnalyticsEvent
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.observability.ChangeManager
import com.ichi2.anki.preferences.components.PreferenceStepperCard
import com.ichi2.anki.preferences.reviewer.ReviewerMenuSettingsFragment
import com.ichi2.anki.scheduling.RwkvScheduling
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.anki.utils.ext.sharedPrefs
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.DialogActionStyle
import com.ichi2.compose.ui.dialogs.DialogChoice
import com.ichi2.compose.ui.dialogs.PaperDialog
import com.ichi2.compose.ui.dialogs.SingleChoiceDialog
import com.ichi2.utils.FragmentFactoryUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.toDuration

class StudyingSettingsFragment : Fragment() {
    private var collectionSettings by mutableStateOf<Preferences?>(null)
    private var rwkvStatus by mutableStateOf<RwkvStatusResponse?>(null)
    private var rwkvDailyList by mutableStateOf(false)
    private var rwkvPolling: Job? = null
    private val collectionWrites = Mutex()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        Analytics.sendAnalyticsScreenView("prefs.studyScreen")
        val parent = parentFragment as? PreferencesFragment
        return settingsComposeView(R.id.settings_studying) {
            val rwkvDownload by RwkvScheduling.download.collectAsStateWithLifecycle()
            StudyingSettings(
                preferences = sharedPrefs(),
                collection = collectionSettings,
                searchTarget = settingsSearchTarget,
                onBack = settingsBackAction,
                onOpenTimebox = { parent?.openSubpage(TimeboxSettingsFragment()) },
                onOpenToolbar = { parent?.openSubpage(ReviewerMenuSettingsFragment()) },
                onRelated = { parent?.openSubpage(FragmentFactoryUtils.instantiate(requireActivity(), it.destination.java.name)) },
                onChangeRollover = { hours -> editCollection { setDayOffset(requireContext(), hours) } },
                onChangeLearnAhead = { minutes ->
                    editCollection { CollectionPreferences.setLearnAheadLimit(minutes.toDuration(DurationUnit.MINUTES)) }
                },
                rwkvStatus = rwkvStatus,
                rwkvDownload = rwkvDownload,
                onChangeRwkv = { enabled ->
                    changeRwkv {
                        RwkvScheduling.setEnabled(enabled)
                        if (enabled) prepareRwkv()
                    }
                },
                onRetryRwkv = { changeRwkv { prepareRwkv() } },
                rwkvDailyList = rwkvDailyList,
                onChangeRwkvDailyList = { enabled -> changeRwkv { RwkvScheduling.setDailyList(enabled) } },
                onChangeRwkvModel = { model ->
                    changeRwkv(R.string.rwkv_model_save_error) { if (RwkvScheduling.setModel(model).enabled) prepareRwkv() }
                },
                onChangeCollectionSwitch = { setting, checked ->
                    editCollection {
                        when (setting) {
                            StudySetting.REMAINING -> CollectionPreferences.setShowRemainingDueCounts(checked)
                            StudySetting.AUDIO -> CollectionPreferences.setHideAudioPlayButtons(!checked)
                            StudySetting.ESTIMATES -> CollectionPreferences.setShowIntervalsOnButtons(checked)
                            else -> error("Not a collection setting: ${setting.name}")
                        }
                    }
                },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        editCollection {}
        pollRwkv()
    }

    override fun onPause() {
        rwkvPolling?.cancel()
        super.onPause()
    }

    /** Refreshes the RWKV status once, and polls every second only while preparing. */
    private fun pollRwkv() {
        rwkvPolling?.cancel()
        rwkvPolling =
            launchCatchingTask {
                var wasPreparing = false
                while (isActive) {
                    val status = RwkvScheduling.status()
                    rwkvStatus = status
                    rwkvDailyList = RwkvScheduling.dailyList()
                    val preparing =
                        status.enabled &&
                            (status.state == RwkvStatusResponse.State.PREPARING || status.state == RwkvStatusResponse.State.NOT_PREPARED)
                    if (!preparing) {
                        if (wasPreparing && status.state == RwkvStatusResponse.State.READY) {
                            notifyStudyQueuesChanged()
                        }
                        break
                    }
                    wasPreparing = true
                    delay(1.seconds)
                    // After a failed download nothing changes before another try, here or by the Decks
                    RwkvScheduling.download.first { it != RwkvScheduling.Download.FAILED }
                }
            }
    }

    private fun changeRwkv(
        @StringRes error: Int = R.string.rwkv_scheduling_save_error,
        change: suspend () -> Unit,
    ) {
        launchCatchingTask {
            try {
                change()
                notifyStudyQueuesChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "RWKV scheduling")
                // A download still ends with its own error after the page was left
                ensureActive()
                // If only the download failed, the change is saved: the status row tells, and offers another try
                if (e !is IOException) showThemedToast(requireContext(), error, shortLength = true)
            }
            pollRwkv()
        }
    }

    private fun notifyStudyQueuesChanged() {
        ChangeManager.notifySubscribers(opChanges { studyQueues = true }, initiator = this)
    }

    /** Shows the change and then the download while it runs. */
    private suspend fun prepareRwkv() {
        pollRwkv()
        RwkvScheduling.prepare(requireContext())
    }

    private fun editCollection(edit: suspend () -> Unit) {
        launchCatchingTask {
            collectionWrites.withLock {
                edit()
                collectionSettings = withCol { getPreferences() }
            }
        }
    }
}

internal enum class StudySection(
    @StringRes val title: Int,
) {
    SCHEDULING(CommonString.pref_cat_scheduling),
    SCREEN(R.string.settings_study_screen),
    ANSWERS(CommonString.answer_buttons),
    TOOLBAR(CommonString.toolbar),
}

internal enum class StudySetting(
    val section: StudySection,
    @StringRes val key: Int,
    @StringRes val title: Int = 0,
    @StringRes val summary: Int = 0,
    @ArrayRes val choices: Int = 0,
    @ArrayRes val values: Int = 0,
    val defaultChecked: Boolean = false,
) {
    ROLLOVER(StudySection.SCHEDULING, R.string.day_offset_preference, CommonString.day_offset_with_description),
    LEARN_AHEAD(StudySection.SCHEDULING, R.string.learn_cutoff_preference, CommonString.learn_cutoff),
    TIMEBOX(StudySection.SCHEDULING, R.string.time_limit_preference, CommonString.time_limit),
    KEEP_ON(
        StudySection.SCREEN,
        R.string.keep_screen_on_preference,
        CommonString.pref_keep_screen_on,
        CommonString.pref_keep_screen_on_summ,
    ),
    CENTER(
        StudySection.SCREEN,
        R.string.center_vertically_preference,
        CommonString.vertical_centering,
        CommonString.vertical_centering_summ,
    ),
    FRAME(
        StudySection.SCREEN,
        R.string.reviewer_frame_style_key,
        CommonString.reviewer_frame_style,
        choices = R.array.reviewer_frame_style_entries,
        values = R.array.reviewer_frame_style_values,
    ),
    HIDE_BARS(
        StudySection.SCREEN,
        R.string.hide_system_bars_key,
        CommonString.hide_system_bars,
        choices = R.array.hide_system_bars_entries,
        values = R.array.hide_system_bars_values,
    ),
    CUTOUT(StudySection.SCREEN, R.string.ignore_display_cutout_key, CommonString.ignore_display_cutout),
    FEEDBACK(StudySection.SCREEN, R.string.show_answer_feedback_key, CommonString.show_answer_feedback, defaultChecked = true),
    REMAINING(StudySection.SCREEN, R.string.show_progress_preference),
    AUDIO(StudySection.SCREEN, R.string.show_audio_play_buttons_key),
    ANSWERS(
        StudySection.ANSWERS,
        R.string.show_answer_buttons_key,
        CommonString.show_answer_buttons,
        defaultChecked = true,
    ),
    ESTIMATES(StudySection.ANSWERS, R.string.show_estimates_preference),
    HIDE_HARD_EASY(StudySection.ANSWERS, R.string.hide_hard_and_easy_key, CommonString.hide_hard_and_easy),
    TOOLBAR_ACTIONS(StudySection.TOOLBAR, R.string.reviewer_menu_settings_key, CommonString.toolbar_actions),
    TOOLBAR_POSITION(
        StudySection.TOOLBAR,
        R.string.reviewer_toolbar_position_key,
        CommonString.toolbar_position,
        choices = R.array.reviewer_toolbar_position_entries,
        values = R.array.reviewer_toolbar_position_values,
    ),
    ;

    fun label(resources: Resources): String =
        when (this) {
            REMAINING -> TR.preferencesShowRemainingCardCount()
            AUDIO -> TR.preferencesShowPlayButtonsOnCardsWith()
            ESTIMATES -> TR.preferencesShowNextReviewTimeAboveAnswer()
            else -> resources.getString(title)
        }
}

internal fun Context.studyingSearchEntries(path: String): List<SettingsSearchEntry> =
    StudySetting.entries.map { setting ->
        val subpage =
            when (setting) {
                StudySetting.TIMEBOX -> TimeboxSettingsFragment::class
                StudySetting.TOOLBAR_ACTIONS -> ReviewerMenuSettingsFragment::class
                else -> null
            }
        SettingsSearchEntry(
            title = setting.label(resources),
            path = "$path › ${getString(setting.section.title)}",
            destination = subpage ?: StudyingSettingsFragment::class,
            key = if (subpage == null) getString(setting.key) else null,
            details =
                listOfNotNull(setting.summary.takeIf { it != 0 }?.let(::getString)) +
                    (
                        setting.choices
                            .takeIf { it != 0 }
                            ?.let(resources::getStringArray)
                            ?.toList()
                            .orEmpty()
                    ),
        )
    }

@Composable
private fun StudyingSettings(
    preferences: SharedPreferences,
    collection: Preferences?,
    searchTarget: String?,
    onBack: (() -> Unit)?,
    onOpenTimebox: () -> Unit,
    onOpenToolbar: () -> Unit,
    onRelated: (SettingsGroup) -> Unit,
    onChangeRollover: (Int) -> Unit,
    onChangeLearnAhead: (Int) -> Unit,
    rwkvStatus: RwkvStatusResponse?,
    rwkvDownload: RwkvScheduling.Download,
    onChangeRwkv: (Boolean) -> Unit,
    onRetryRwkv: () -> Unit,
    rwkvDailyList: Boolean,
    onChangeRwkvDailyList: (Boolean) -> Unit,
    onChangeRwkvModel: (RwkvModel) -> Unit,
    onChangeCollectionSwitch: (StudySetting, Boolean) -> Unit,
) {
    val configuration = LocalConfiguration.current
    val resources = LocalResources.current
    var preferencesVersion by remember { mutableIntStateOf(0) }
    var dialog by rememberSaveable { mutableStateOf<StudySetting?>(null) }
    val deviceValues =
        remember(preferences, preferencesVersion, configuration, resources) {
            StudySetting.entries.filter { it !in collectionSwitches && it !in collectionOrNavigationRows }.associateWith { setting ->
                val key = resources.getString(setting.key)
                if (setting.values != 0) {
                    val values = resources.getStringArray(setting.values)
                    values.indexOf(preferences.getString(key, values.first())).coerceAtLeast(0)
                } else {
                    if (preferences.getBoolean(key, setting.defaultChecked)) 1 else 0
                }
            }
        }

    fun isChecked(setting: StudySetting) = (deviceValues[setting] ?: 0) != 0

    SettingsScrollPage(stringResource(R.string.settings_studying), onBack) {
        for (section in StudySection.entries) {
            SettingsSection(stringResource(section.title)) {
                for (setting in StudySetting.entries.filter { it.section == section }) {
                    row(key = setting) { isFirst, isLast ->
                        val key = stringResource(setting.key)
                        val title = setting.label(resources)
                        val openDialog = {
                            Analytics.send(AnalyticsEvent.SettingTapped(key))
                            dialog = setting
                        }
                        SettingsSearchTarget(searchTarget == key) { modifier, highlighted ->
                            when (setting) {
                                StudySetting.ROLLOVER, StudySetting.LEARN_AHEAD, StudySetting.TIMEBOX -> {
                                    val value =
                                        when (setting) {
                                            StudySetting.ROLLOVER ->
                                                collection?.scheduling?.rollover?.let {
                                                    pluralStringResource(CommonPlurals.day_offset_summ, it, it)
                                                }
                                            StudySetting.LEARN_AHEAD ->
                                                collection?.scheduling?.learnAheadSecs?.div(60)?.let {
                                                    pluralStringResource(CommonPlurals.pref_summ_minutes, it, it)
                                                }
                                            else ->
                                                collection?.reviewing?.timeLimitSecs?.div(60)?.let {
                                                    if (it <= 0) {
                                                        stringResource(CommonString.disabled)
                                                    } else {
                                                        pluralStringResource(CommonPlurals.pref_summ_minutes, it, it)
                                                    }
                                                }
                                        }
                                    SegmentedRow(
                                        title = title,
                                        value = value,
                                        onClick =
                                            if (setting == StudySetting.TIMEBOX) {
                                                {
                                                    Analytics.send(AnalyticsEvent.SettingTapped(key))
                                                    onOpenTimebox()
                                                }
                                            } else {
                                                openDialog
                                            },
                                        enabled = setting == StudySetting.TIMEBOX || collection != null,
                                        highlighted = highlighted,
                                        isFirst = isFirst,
                                        isLast = isLast,
                                        modifier = modifier,
                                        trailing = if (setting == StudySetting.TIMEBOX) ({ SettingsChevron() }) else null,
                                    )
                                }
                                StudySetting.TOOLBAR_ACTIONS ->
                                    SegmentedRow(
                                        title,
                                        onClick = {
                                            Analytics.send(AnalyticsEvent.SettingTapped(key))
                                            onOpenToolbar()
                                        },
                                        isFirst = isFirst,
                                        isLast = isLast,
                                        modifier = modifier,
                                        trailing = { SettingsChevron() },
                                    )
                                StudySetting.FRAME, StudySetting.HIDE_BARS, StudySetting.TOOLBAR_POSITION ->
                                    SegmentedRow(
                                        title,
                                        value = resources.getStringArray(setting.choices)[deviceValues.getValue(setting)],
                                        onClick = openDialog,
                                        highlighted = highlighted,
                                        isFirst = isFirst,
                                        isLast = isLast,
                                        modifier = modifier,
                                    )
                                else -> {
                                    val collectionValue =
                                        when (setting) {
                                            StudySetting.REMAINING -> collection?.reviewing?.showRemainingDueCounts
                                            StudySetting.AUDIO -> collection?.reviewing?.hideAudioPlayButtons?.not()
                                            StudySetting.ESTIMATES -> collection?.reviewing?.showIntervalsOnButtons
                                            else -> null
                                        }
                                    val isCollectionSetting = setting in collectionSwitches
                                    val enabled =
                                        when (setting) {
                                            StudySetting.CUTOUT -> deviceValues.getValue(StudySetting.HIDE_BARS) != 0
                                            StudySetting.ESTIMATES -> isChecked(StudySetting.ANSWERS) && collectionValue != null
                                            StudySetting.HIDE_HARD_EASY -> isChecked(StudySetting.ANSWERS)
                                            else -> !isCollectionSetting || collectionValue != null
                                        }
                                    SegmentedSwitchRow(
                                        title = title,
                                        summary = setting.summary.takeIf { it != 0 }?.let { stringResource(it) },
                                        checked = collectionValue ?: isChecked(setting),
                                        onChange = {
                                            Analytics.send(AnalyticsEvent.SettingTapped(key))
                                            if (isCollectionSetting) {
                                                onChangeCollectionSwitch(setting, it)
                                            } else {
                                                preferences.edit { putBoolean(key, it) }
                                                preferencesVersion++
                                            }
                                        },
                                        enabled = enabled,
                                        highlighted = highlighted,
                                        isFirst = isFirst,
                                        isLast = isLast,
                                        modifier = modifier,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (section == StudySection.SCHEDULING) {
                RwkvSection(
                    rwkvStatus,
                    rwkvDownload,
                    onChangeRwkv,
                    onChangeRwkvModel,
                    rwkvDailyList,
                    onChangeRwkvDailyList,
                    onRetryRwkv,
                )
            }
        }
        SettingsSection(stringResource(CommonString.related_settings_title)) {
            for (group in listOf(SettingsGroup.CONTROLS, SettingsGroup.ACCESSIBILITY)) {
                row { isFirst, isLast ->
                    SegmentedRow(stringResource(group.title), { onRelated(group) }, isFirst, isLast, trailing = { SettingsChevron() })
                }
            }
        }
    }

    val dismiss = { dialog = null }
    when (val selected = dialog) {
        null -> Unit
        StudySetting.ROLLOVER ->
            if (collection != null) {
                val hours = (0..23).map { DialogChoice(pluralStringResource(CommonPlurals.day_offset_summ, it, it)) }
                SingleChoiceDialog(
                    selected.label(resources),
                    hours,
                    selectedIndex = collection.scheduling.rollover,
                    onSelect = {
                        onChangeRollover(it)
                        dismiss()
                    },
                    onDismissRequest = dismiss,
                )
            }
        StudySetting.LEARN_AHEAD ->
            if (collection != null) {
                LearnAheadLimitDialog(collection.scheduling.learnAheadSecs / 60, onChangeLearnAhead, dismiss)
            }
        else -> {
            val key = stringResource(selected.key)
            val choices = resources.getStringArray(selected.choices)
            val values = resources.getStringArray(selected.values)
            SingleChoiceDialog(
                selected.label(resources),
                choices.map { DialogChoice(it) },
                selectedIndex = deviceValues.getValue(selected),
                onSelect = { index ->
                    preferences.edit { putString(key, values[index]) }
                    preferencesVersion++
                    dismiss()
                },
                onDismissRequest = dismiss,
            )
        }
    }
}

private val collectionOrNavigationRows =
    setOf(StudySetting.ROLLOVER, StudySetting.LEARN_AHEAD, StudySetting.TIMEBOX, StudySetting.TOOLBAR_ACTIONS)
private val collectionSwitches = setOf(StudySetting.REMAINING, StudySetting.AUDIO, StudySetting.ESTIMATES)

@Composable
private fun LearnAheadLimitDialog(
    minutes: Int,
    onSave: (Int) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var value by rememberSaveable { mutableIntStateOf(minutes.coerceIn(0..999)) }
    PaperDialog(
        title = stringResource(CommonString.learn_cutoff),
        onDismissRequest = onDismissRequest,
        actions =
            listOf(
                DialogAction(stringResource(CommonString.dialog_cancel), onDismissRequest),
                DialogAction(
                    stringResource(CommonString.dialog_ok),
                    {
                        onSave(value)
                        onDismissRequest()
                    },
                    DialogActionStyle.Filled,
                ),
            ),
    ) {
        PreferenceStepperCard(
            title = pluralStringResource(CommonPlurals.timebox_minutes_suffix, value),
            value = value,
            onValueChange = { value = it },
            validRange = 0..999,
            unitSuffix = { "" },
        )
    }
}

private val rwkvModels = listOf(RwkvModel.RWKV_MODEL_BIG, RwkvModel.RWKV_MODEL_SMALL, RwkvModel.RWKV_MODEL_TINY)

@StringRes
private fun RwkvModel.nameRes(): Int =
    when (this) {
        RwkvModel.RWKV_MODEL_BIG -> R.string.rwkv_model_big
        RwkvModel.RWKV_MODEL_TINY -> R.string.rwkv_model_tiny
        else -> R.string.rwkv_model_small
    }

@StringRes
private fun RwkvModel.summaryRes(): Int =
    when (this) {
        RwkvModel.RWKV_MODEL_BIG -> R.string.rwkv_model_big_summary
        RwkvModel.RWKV_MODEL_TINY -> R.string.rwkv_model_tiny_summary
        else -> R.string.rwkv_model_small_summary
    }

/** The RWKV scheduling switch, its model and its status (ADR-0009). */
@Composable
private fun RwkvSection(
    status: RwkvStatusResponse?,
    download: RwkvScheduling.Download,
    onChange: (Boolean) -> Unit,
    onChangeModel: (RwkvModel) -> Unit,
    dailyList: Boolean,
    onChangeDailyList: (Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    var pickingModel by rememberSaveable { mutableStateOf(false) }
    SettingsSection(caption = AnnotatedString(stringResource(R.string.rwkv_scheduling_summary))) {
        row { isFirst, isLast ->
            SegmentedSwitchRow(
                title = stringResource(R.string.rwkv_scheduling_title),
                checked = status?.enabled == true,
                onChange = onChange,
                isFirst = isFirst,
                isLast = isLast,
                enabled = status != null,
            )
        }
        if (status?.enabled != true) return@SettingsSection
        row { isFirst, isLast ->
            // The Engine owns the choice: the row shows status.model and never a local copy.
            SegmentedRow(
                title = stringResource(R.string.rwkv_model_title),
                summary = stringResource(status.model.summaryRes()),
                value = stringResource(status.model.nameRes()),
                onClick = { pickingModel = true },
                isFirst = isFirst,
                isLast = isLast,
            )
        }
        row { isFirst, isLast ->
            SegmentedSwitchRow(
                title = stringResource(R.string.rwkv_daily_list_title),
                summary = stringResource(R.string.rwkv_daily_list_summary),
                checked = dailyList,
                onChange = onChangeDailyList,
                isFirst = isFirst,
                isLast = isLast,
            )
        }
        row { isFirst, isLast -> RwkvStatusRow(status, download, onRetry, isFirst, isLast) }
    }
    if (pickingModel && status?.enabled == true) {
        val dismiss = { pickingModel = false }
        SingleChoiceDialog(
            stringResource(R.string.rwkv_model_title),
            rwkvModels.map { DialogChoice(stringResource(it.nameRes()), stringResource(it.summaryRes())) },
            selectedIndex = rwkvModels.indexOf(status.model).let { if (it >= 0) it else 1 },
            onSelect = {
                dismiss()
                onChangeModel(rwkvModels[it])
            },
            onDismissRequest = dismiss,
            hint = stringResource(R.string.rwkv_model_hint),
        )
    }
}

@Composable
private fun RwkvStatusRow(
    status: RwkvStatusResponse,
    download: RwkvScheduling.Download,
    onRetry: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
) {
    if (status.state == RwkvStatusResponse.State.NOT_PREPARED && download == RwkvScheduling.Download.FAILED) {
        SegmentedRow(
            title = stringResource(R.string.rwkv_status_download_failed),
            summary = stringResource(R.string.rwkv_status_download_failed_summary),
            onClick = onRetry,
            isFirst = isFirst,
            isLast = isLast,
        )
        return
    }
    val failed = status.state == RwkvStatusResponse.State.FAILED
    val text =
        when {
            failed -> stringResource(R.string.rwkv_status_failed, status.error)
            status.state == RwkvStatusResponse.State.READY -> stringResource(R.string.rwkv_status_ready)
            status.total > 0 -> stringResource(R.string.rwkv_status_preparing, status.done, status.total)
            download == RwkvScheduling.Download.RUNNING -> stringResource(R.string.rwkv_status_downloading)
            else -> stringResource(R.string.rwkv_status_waiting)
        }
    SegmentedRow(title = text, onClick = if (failed) onRetry else null, isFirst = isFirst, isLast = isLast)
}
