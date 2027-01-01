// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commit
import com.ichi2.anki.android.input.ShortcutGroup
import com.ichi2.anki.android.input.ShortcutGroupProvider
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.snackbar.BaseSnackbarBuilderProvider
import com.ichi2.anki.snackbar.SnackbarBuilder
import com.ichi2.anki.startup.ensureStorageIsReady
import com.ichi2.anki.ui.BottomFadeFrameLayout
import com.ichi2.anki.utils.ConfigAwareSingleFragmentActivity
import com.ichi2.themes.Themes
import com.ichi2.utils.FragmentFactoryUtils
import timber.log.Timber
import kotlin.reflect.KClass
import kotlin.reflect.jvm.jvmName

/**
 * Activity aimed to host a fragment on the entire screen.
 * For that, it uses a full-window container, which has only a [FragmentContainerView]
 *
 * Useful to avoid creating a Activity for every new screen
 * while being able to reuse the fragment on other places.
 *
 * [getIntent] can be used as an easy way to build a [SingleFragmentActivity]
 *
 * See also: [ConfigAwareSingleFragmentActivity]
 */
open class SingleFragmentActivity :
    AnkiActivity(),
    BaseSnackbarBuilderProvider {
    // delegate to the fragment in all cases
    override val baseSnackbarBuilder: SnackbarBuilder
        get() = (fragment as? BaseSnackbarBuilderProvider)?.baseSnackbarBuilder ?: { }

    // the same host class serves every screen it shows, so report what it's showing
    override val analyticsScreenName: String
        get() = intent.getStringExtra(EXTRA_FRAGMENT_NAME)?.substringAfterLast('.') ?: super.analyticsScreenName

    override fun onCreate(savedInstanceState: Bundle?) {
        if (showedActivityFailedScreen(savedInstanceState)) {
            return
        }

        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            shortcutEntryIntent()?.let {
                startActivity(it)
                finish()
                return
            }
        }
        if (!ensureStorageIsReady()) {
            return
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { Themes.isNightTheme },
            navigationBarStyle = BottomFadeFrameLayout.navigationBarStyle(this),
        )
        // the strip behind the buttons has the page's colour: a page keeps clear of it, or draws its own scrim there
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        val container = FragmentContainerView(this).apply { id = R.id.fragment_container }
        // Subclasses such as ManageSpaceActivity and PreferencesActivity inset their own content.
        if (this::class.java == SingleFragmentActivity::class.java) {
            ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
                val safe = insets.getInsets(systemBars() or displayCutout())
                view.updatePadding(left = safe.left, top = safe.top, right = safe.right, bottom = safe.bottom)
                insets.inset(safe)
            }
        }
        val root =
            CoordinatorLayout(this).apply {
                id = R.id.root_layout
                addView(
                    container,
                    CoordinatorLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
            }
        setContentView(root)

        // avoid recreating the fragment on configuration changes
        // the fragment should handle state restoration
        if (savedInstanceState != null) {
            return
        }

        val fragment = createFragment()
        if (fragment == null) {
            Timber.w("'%s' extra not provided, finishing", EXTRA_FRAGMENT_NAME)
            showThemedToast(this, CommonString.something_wrong, false)
            finish()
            return
        }
        supportFragmentManager.commit {
            replace(R.id.fragment_container, fragment, FRAGMENT_TAG)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val fragment = supportFragmentManager.findFragmentById(R.id.fragment_container)!!
        return if (fragment is DispatchKeyEventListener) {
            fragment.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
        } else {
            super.dispatchKeyEvent(event)
        }
    }

    /** Redirects a launcher shortcut saved before this screen moved into DeckPicker. */
    protected open fun shortcutEntryIntent(): Intent? = null

    protected open fun createFragment(): Fragment? {
        val fragmentClassName = intent.getStringExtra(EXTRA_FRAGMENT_NAME) ?: return null
        Timber.d("Creating fragment %s", fragmentClassName)
        return FragmentFactoryUtils.instantiate<Fragment>(this, fragmentClassName).apply {
            arguments = intent.getBundleExtra(EXTRA_FRAGMENT_ARGS)
        }
    }

    /** Reference to the hosted fragment */
    val fragment
        get() = supportFragmentManager.findFragmentByTag(FRAGMENT_TAG)

    override val shortcuts: ShortcutGroup?
        get() = (fragment as? ShortcutGroupProvider)?.shortcuts

    companion object {
        const val EXTRA_FRAGMENT_NAME = "extra_fragment_name"
        const val EXTRA_FRAGMENT_ARGS = "extra_fragment_args"
        const val FRAGMENT_TAG = "SingleFragmentActivityTag"

        fun getIntent(
            context: Context,
            fragmentClass: KClass<out Fragment>,
            arguments: Bundle? = null,
            intentAction: String? = null,
        ): Intent =
            Intent(context, SingleFragmentActivity::class.java).apply {
                putExtra(EXTRA_FRAGMENT_NAME, fragmentClass.jvmName)
                putExtra(EXTRA_FRAGMENT_ARGS, arguments)
                action = intentAction
            }
    }
}

interface DispatchKeyEventListener {
    fun dispatchKeyEvent(event: KeyEvent): Boolean
}
