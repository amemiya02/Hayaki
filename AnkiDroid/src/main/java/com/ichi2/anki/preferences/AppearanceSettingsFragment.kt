// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.core.content.edit
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.doOnPreDraw
import androidx.core.view.drawToBitmap
import androidx.fragment.app.Fragment
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.analytics.Analytics
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.deckpicker.BackgroundImage
import com.ichi2.anki.deckpicker.BackgroundImage.FileSizeResult
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.widget.refreshHomeScreenWidgets
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.ui.dialogs.ConfirmationDialog
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.DialogActionStyle
import com.ichi2.themes.HayakiTheme
import com.ichi2.themes.LaunchAppearance
import com.ichi2.themes.Themes
import timber.log.Timber

class AppearanceSettingsFragment : Fragment() {
    private var state by mutableStateOf(
        AppearanceSettingsState(AppearanceMode.SYSTEM, NightTheme.DARK, HayakiTheme.HAYAKI, hasBackground = false),
    )
    private var removeDialog by mutableStateOf(false)
    private var restoreFocusKey by mutableStateOf<String?>(null)
    private var activeCrossfade: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        removeDialog = savedInstanceState?.getBoolean(STATE_REMOVE_DIALOG) ?: false
        restoreFocusKey = savedInstanceState?.getString(STATE_FOCUS_KEY)
        updateAppearance()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_REMOVE_DIALOG, removeDialog)
        restoreFocusKey?.let { outState.putString(STATE_FOCUS_KEY, it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        Analytics.sendAnalyticsScreenView("prefs.appearance")
        return settingsComposeView(R.id.settings_appearance) {
            AppearanceSettingsScreen(
                state,
                settingsSearchTarget,
                settingsBackAction,
                onAppearanceChange = ::changeAppearance,
                onThemeChange = ::changeTheme,
                onNightThemeChange = ::changeNightTheme,
                onChooseBackground = ::chooseBackground,
                onRemoveBackground = { removeDialog = true },
                onBackgroundImageOpacityChange = { opacity ->
                    Prefs.backgroundImageOpacity = opacity.coerceIn(0, 100)
                    updateAppearance()
                    Prefs.backgroundImageOpacity
                },
                onDeckRowOpacityChange = { opacity ->
                    Prefs.deckRowOpacity = opacity.coerceIn(0, 100)
                    updateAppearance()
                    Prefs.deckRowOpacity
                },
                restoreFocusKey = restoreFocusKey,
                onFocusRestored = { restoreFocusKey = null },
            )
            if (removeDialog) {
                ConfirmationDialog(
                    title = stringResource(R.string.settings_remove_background),
                    message = stringResource(CommonString.remove_background_image),
                    confirm =
                        DialogAction(
                            stringResource(CommonString.dialog_remove),
                            style = DialogActionStyle.Destructive,
                            onClick = ::removeBackground,
                        ),
                    onDismissRequest = { removeDialog = false },
                    dismissText = stringResource(CommonString.dialog_keep),
                )
            }
        }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        playThemeCrossfadeIfPending(view)
    }

    override fun onDestroyView() {
        activeCrossfade?.cancel()
        activeCrossfade = null
        super.onDestroyView()
    }

    private fun updateAppearance() {
        val appearance =
            when (Prefs.appTheme) {
                AppTheme.FOLLOW_SYSTEM -> AppearanceMode.SYSTEM
                AppTheme.DAY -> AppearanceMode.LIGHT
                AppTheme.NIGHT -> if (Prefs.nightTheme == NightTheme.BLACK) AppearanceMode.BLACK else AppearanceMode.DARK
            }
        state =
            AppearanceSettingsState(
                appearance,
                Prefs.nightTheme,
                Prefs.hayakiTheme,
                BackgroundImage.shouldBeShown(requireContext()),
                backgroundImageOpacity = Prefs.backgroundImageOpacity,
                deckRowOpacity = Prefs.deckRowOpacity,
            )
        (parentFragment as? PreferencesFragment)?.refreshSearchIndex()
    }

    private fun changeAppearance(appearance: AppearanceMode) {
        if (state.appearance == appearance) return
        val mode =
            when (appearance) {
                AppearanceMode.SYSTEM -> AppTheme.FOLLOW_SYSTEM
                AppearanceMode.LIGHT -> AppTheme.DAY
                AppearanceMode.DARK, AppearanceMode.BLACK -> AppTheme.NIGHT
            }
        // The two existing preference values already encode all four choices. Store them together
        // so that restoring an activity cannot observe a partially applied dark or black choice.
        Prefs.sharedPrefs.edit {
            putString(getString(R.string.app_theme_key), getString(mode.entryResId))
            when (appearance) {
                AppearanceMode.DARK -> putString(getString(R.string.night_theme_key), getString(NightTheme.DARK.entryResId))
                AppearanceMode.BLACK -> putString(getString(R.string.night_theme_key), getString(NightTheme.BLACK.entryResId))
                else -> Unit
            }
        }
        restoreFocusKey = "appearance:${appearance.name}"
        applyTheme()
    }

    private fun changeTheme(theme: HayakiTheme) {
        if (state.theme == theme) return
        Prefs.hayakiTheme = theme
        restoreFocusKey = "theme:${theme.name}"
        applyTheme(themeChanged = true)
    }

    private fun changeNightTheme(theme: NightTheme) {
        if (state.nightTheme == theme) return
        Prefs.nightTheme = theme
        applyTheme()
    }

    private fun applyTheme(themeChanged: Boolean = false) {
        val previous = Themes.currentTheme
        val activity = requireActivity()
        LaunchAppearance.update(activity, isVisible = true)
        Themes.updateCurrentTheme(activity)
        refreshHomeScreenWidgets(activity)
        updateAppearance()
        if (themeChanged || previous != Themes.currentTheme) {
            captureTransitionSnapshot()
            ActivityCompat.recreate(activity)
        }
    }

    private fun captureTransitionSnapshot() {
        val activity = activity ?: return
        if (!Animations.areAnimationsEnabled(activity)) {
            clearPendingSnapshot()
            return
        }
        val decor = activity.window?.decorView ?: return
        if (!decor.isLaidOut || decor.width <= 0 || decor.height <= 0) return
        if (Build.FINGERPRINT == "robolectric") return
        runCatching { decor.drawToBitmap() }
            .onSuccess { bitmap ->
                clearPendingSnapshot()
                pendingSnapshot = PendingSnapshot(activity.javaClass.name, bitmap)
            }
    }

    private fun playThemeCrossfadeIfPending(view: View) {
        val activity = activity ?: return
        val snapshot = pendingSnapshot ?: return
        if (snapshot.activityName != activity.javaClass.name) {
            clearPendingSnapshot()
            return
        }
        pendingSnapshot = null
        if (!Animations.areAnimationsEnabled(activity)) {
            snapshot.bitmap.recycle()
            return
        }
        val decor = activity.window?.decorView
        if (decor == null) {
            snapshot.bitmap.recycle()
            return
        }
        val drawable = snapshot.bitmap.toDrawable(resources)
        view.doOnPreDraw {
            if (!isAdded || decor.width <= 0 || decor.height <= 0) {
                snapshot.bitmap.recycle()
                return@doOnPreDraw
            }
            drawable.setBounds(0, 0, decor.width, decor.height)
            drawable.alpha = 255
            decor.overlay.add(drawable)
            activeCrossfade =
                ValueAnimator.ofInt(255, 0).apply {
                    duration = Motion.EXPAND.toLong()
                    interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
                    addUpdateListener { drawable.alpha = it.animatedValue as Int }
                    addListener(
                        object : AnimatorListenerAdapter() {
                            private var finished = false

                            override fun onAnimationEnd(animation: Animator) = finish()

                            override fun onAnimationCancel(animation: Animator) = finish()

                            private fun finish() {
                                if (finished) return
                                finished = true
                                decor.overlay.remove(drawable)
                                if (!snapshot.bitmap.isRecycled) snapshot.bitmap.recycle()
                                if (activeCrossfade === this@apply) activeCrossfade = null
                            }
                        },
                    )
                    start()
                }
        }
    }

    private fun chooseBackground() {
        try {
            backgroundImageResultLauncher.launch("image/*")
        } catch (exception: ActivityNotFoundException) {
            Timber.w(exception, "No app found to select a background image")
            showSnackbar(CommonString.activity_start_failed)
        }
    }

    private fun removeBackground() {
        removeDialog = false
        val removed = BackgroundImage.remove(requireContext())
        updateAppearance()
        showSnackbar(if (removed) CommonString.background_image_removed else CommonString.error_deleting_image)
    }

    private val backgroundImageResultLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { selectedImage ->
            if (selectedImage == null) {
                if (state.hasBackground) removeDialog = true else showSnackbar(CommonString.no_image_selected)
                return@registerForActivityResult
            }
            try {
                when (val sizeResult = BackgroundImage.validateBackgroundImageFileSize(this, selectedImage)) {
                    is FileSizeResult.FileTooLarge -> {
                        showThemedToast(requireContext(), getString(CommonString.image_max_size_allowed, sizeResult.maxMB), false)
                    }
                    is FileSizeResult.UncompressedBitmapTooLarge -> {
                        showThemedToast(
                            requireContext(),
                            getString(CommonString.image_dimensions_too_large, sizeResult.width, sizeResult.height),
                            false,
                        )
                    }
                    is FileSizeResult.OK -> {
                        BackgroundImage.import(this, selectedImage)
                        updateAppearance()
                    }
                }
            } catch (e: OutOfMemoryError) {
                Timber.w(e)
                showSnackbar(getString(CommonString.error_selecting_image, e.localizedMessage))
            } catch (e: Exception) {
                Timber.w(e)
                showSnackbar(getString(CommonString.error_selecting_image, e.localizedMessage))
            }
        }

    private data class PendingSnapshot(
        val activityName: String,
        val bitmap: Bitmap,
    )

    companion object {
        private const val STATE_REMOVE_DIALOG = "remove_background_dialog"
        private const val STATE_FOCUS_KEY = "appearance_focus_key"
        private var pendingSnapshot: PendingSnapshot? = null

        private fun clearPendingSnapshot() {
            pendingSnapshot?.bitmap?.let { if (!it.isRecycled) it.recycle() }
            pendingSnapshot = null
        }
    }
}
