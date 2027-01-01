// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.navigation

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.get
import com.ichi2.anki.common.utils.android.getColorFromAttr
import com.ichi2.anki.common.utils.ext.findActivity
import com.ichi2.compose.theme.AnkiDroidTheme

/** Shares the Android fragment lifecycle adapter used by Compose navigation in the app. */
internal class FragmentDestinations(
    private val manager: FragmentManager,
) {
    private val fragments = mutableMapOf<String, Fragment>()

    /** The pages that are drawn, by entry: during a change of screen also the one that leaves */
    private val pages = mutableMapOf<String, PageView>()

    /** Entries that are gone, but whose page is still leaving */
    private val leaving = mutableSetOf<String>()

    fun find(entry: NavBackStackEntry?): Fragment? = entry?.id?.let(fragments::get)

    fun findPage(entry: NavBackStackEntry?): View? = entry?.id?.let(pages::get)

    /** The entry whose screen [fragment] is, or is a part of */
    fun entryIdOf(fragment: Fragment): String? {
        val screen = generateSequence(fragment) { it.parentFragment }.find { it in fragments.values } ?: return null
        return fragments.entries.first { it.value === screen }.key
    }

    /** An entry has left the back stack. Its Fragment goes with its page, once that has left the screen. */
    fun onPopped(entry: NavBackStackEntry) {
        if (entry.id in pages) leaving += entry.id else remove(entry)
    }

    /** Removes the pages that were leaving when the state was saved: they have come back without an entry */
    fun keepOnly(entries: List<NavBackStackEntry>) {
        if (manager.isStateSaved) return
        val kept = entries.map { it.tag }
        val stray = manager.fragments.filter { it.tag?.startsWith(TAG) == true && it.tag !in kept }
        if (stray.isNotEmpty()) manager.commit { stray.forEach { remove(it) } }
    }

    private fun remove(entry: NavBackStackEntry) {
        val fragment = fragments.remove(entry.id) ?: manager.findFragmentByTag(entry.tag)
        if (fragment?.isAdded == true && !manager.isStateSaved && !manager.isDestroyed) {
            manager.commit { remove(fragment) }
        }
    }

    /**
     * @param isInFront whether it is the current screen. One that leaves, or that only shows through a Back gesture, is paused.
     * @param pageInFront the current screen's view
     */
    @Composable
    fun Content(
        entry: NavBackStackEntry,
        fragmentClass: String,
        arguments: Bundle?,
        isInFront: Boolean,
        pageInFront: () -> View?,
        modifier: Modifier = Modifier,
    ) {
        val context = LocalContext.current
        val tag = entry.tag
        val containerId =
            remember(tag) {
                manager.findFragmentByTag(tag)?.id ?: generateSequence(View::generateViewId)
                    .first { manager.findFragmentById(it) == null }
            }
        val page = remember(containerId) { PageView(context, containerId) }
        AndroidView(factory = { page }, modifier = modifier.fillMaxSize())

        val shownState = if (isInFront) Lifecycle.State.RESUMED else Lifecycle.State.STARTED
        DisposableEffect(page) {
            val existing = manager.findFragmentByTag(tag)
            val fragment =
                existing ?: manager.fragmentFactory.instantiate(context.classLoader, fragmentClass).apply {
                    this.arguments = arguments
                }
            fragments[entry.id] = fragment
            pages[entry.id] = page
            if (!manager.isStateSaved) {
                manager.commitNow {
                    setReorderingAllowed(true)
                    if (existing == null) add(page.container, fragment, tag) else manager.onContainerAvailable(page.container)
                    setMaxLifecycle(fragment, shownState)
                }
            }
            onDispose {
                pages.remove(entry.id)
                val isGone = leaving.remove(entry.id)
                if (isGone) fragments.remove(entry.id)
                if (!manager.isStateSaved && !manager.isDestroyed && fragment.isAdded) {
                    manager.commitNow { if (isGone) remove(fragment) else setMaxLifecycle(fragment, Lifecycle.State.CREATED) }
                }
            }
        }
        DisposableEffect(page, isInFront) {
            page.handsOverTo = if (isInFront) null else pageInFront
            // its keyboard would move the page in front
            if (!isInFront) page.hideKeyboard()
            val fragment = fragments[entry.id]
            if (fragment?.isAdded == true && !manager.isStateSaved) {
                manager.commitNow { setMaxLifecycle(fragment, shownState) }
            }
            onDispose {}
        }
    }

    private val NavBackStackEntry.tag get() = "$TAG$id"

    private companion object {
        const val TAG = "navigation:"
    }
}

/**
 * Holds the Fragment of one page, which may leave in front of another. What is touched there is the other one already, so that
 * nobody has to wait for a page to go.
 */
@SuppressLint("ViewConstructor") // only made here, never by a layout
internal class PageView(
    context: Context,
    containerId: Int,
) : FrameLayout(context) {
    val container =
        FragmentContainerView(context).apply {
            id = containerId
            isNestedScrollingEnabled = true
        }

    /** The page that gets what is touched here, while this one is not the current one */
    var handsOverTo: (() -> View?)? = null

    private var touched: View? = null

    init {
        // no page shines through another
        setBackgroundColor(getColorFromAttr(context, android.R.attr.colorBackground))
        // Compose asks the view it holds, and hides the navigation bar by what it is told
        isNestedScrollingEnabled = true
        addView(container, MATCH_PARENT, MATCH_PARENT)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) touched = handsOverTo?.invoke()?.takeIf { it !== this }
        return touched?.dispatchTouchEvent(event) ?: super.dispatchTouchEvent(event)
    }

    fun hideKeyboard() {
        val window = context.findActivity<Activity>()?.window ?: return
        if (hasFocus()) WindowInsetsControllerCompat(window, this).hide(WindowInsetsCompat.Type.ime())
    }
}

/** A Compose back stack for the steps or pages of one screen. */
internal class SubscreenNavigation(
    owner: Fragment,
) {
    private val destinations by lazy { FragmentDestinations(owner.childFragmentManager) }
    private val transitions by lazy {
        ScreenTransitions(owner.requireContext()) { _, to, isBack ->
            when {
                isBack -> ScreenChange.BACK
                to.arguments?.getBoolean(REPLACES_ALL) == true -> ScreenChange.BESIDE
                else -> ScreenChange.INTO
            }
        }
    }
    private var controller: NavHostController? = null
    private val pending = ArrayDeque<(NavHostController) -> Unit>()

    val currentFragment get() = destinations.find(controller?.currentBackStackEntry)

    fun pop(): Boolean = controller?.previousBackStackEntry != null && controller?.popBackStack() == true

    fun open(
        fragment: Fragment,
        replaceAll: Boolean = false,
    ) {
        val operation: (NavHostController) -> Unit = { navigation ->
            val arguments =
                Bundle().apply {
                    putString(CLASS, fragment.javaClass.name)
                    putBundle(ARGUMENTS, fragment.arguments)
                    putBoolean(REPLACES_ALL, replaceAll)
                }
            navigation.navigate(
                navigation.graph[PAGE].id,
                arguments,
                androidx.navigation.navOptions {
                    if (replaceAll) popUpTo(navigation.graph.id)
                },
            )
        }
        val navigation = controller
        if (navigation == null) pending.add(operation) else operation(navigation)
    }

    @Composable
    fun Content(
        initial: Fragment,
        onPageChanged: (Fragment?) -> Unit = {},
    ) = AnkiDroidTheme { Pages(initial, onPageChanged) }

    @Composable
    private fun Pages(
        initial: Fragment,
        onPageChanged: (Fragment?) -> Unit,
    ) {
        val navigation = rememberNavController()

        @Composable
        fun AnimatedVisibilityScope.Page(
            entry: NavBackStackEntry,
            fragmentClass: String,
            arguments: Bundle?,
        ) = transitions.Page(this, entry) { modifier ->
            destinations.Content(
                entry,
                fragmentClass,
                arguments,
                isInFront = navigation.isInFront(entry),
                pageInFront = { destinations.findPage(navigation.currentBackStackEntry) },
                modifier,
            )
        }
        ScreenHost(navigation, INITIAL, transitions, Modifier.fillMaxSize()) {
            composable(INITIAL) { Page(it, initial.javaClass.name, initial.arguments) }
            composable(PAGE) {
                val arguments = requireNotNull(it.arguments)
                Page(it, requireNotNull(arguments.getString(CLASS)), arguments.getBundle(ARGUMENTS))
            }
        }
        LaunchedEffect(navigation) { navigation.collectPopped(destinations) }
        SideEffect {
            controller = navigation
            if (pending.isNotEmpty()) {
                while (pending.isNotEmpty()) pending.removeFirst()(navigation)
            } else {
                onPageChanged(currentFragment)
            }
        }
        DisposableEffect(navigation) {
            onDispose { if (controller === navigation) controller = null }
        }
    }

    private companion object {
        const val INITIAL = "initial"
        const val PAGE = "page"
        const val CLASS = "fragmentClass"
        const val ARGUMENTS = "arguments"
        const val REPLACES_ALL = "replacesAll"
    }
}

/** A NavHost whose pages move as [transitions] says */
@Composable
internal fun ScreenHost(
    navigation: NavHostController,
    start: String,
    transitions: ScreenTransitions,
    modifier: Modifier,
    builder: NavGraphBuilder.() -> Unit,
) = NavHost(
    navController = navigation,
    startDestination = start,
    modifier = modifier,
    enterTransition = transitions.enter,
    exitTransition = transitions.exit,
    popEnterTransition = transitions.enter,
    popExitTransition = transitions.backExit,
    predictivePopEnterTransition = { transitions.enter(this) },
    predictivePopExitTransition = { transitions.gestureExit(this) },
    builder = builder,
)

/** Whether [entry] is the current screen, and not one that is leaving or that only shows through a Back gesture */
@Composable
internal fun NavHostController.isInFront(entry: NavBackStackEntry): Boolean {
    // read again whenever the current entry changes, which this State says a little later
    currentBackStackEntryAsState().value
    return currentBackStackEntry?.id == entry.id
}

/** Tells [destinations] which entries have gone, and then [onPopped] */
internal suspend fun NavHostController.collectPopped(
    destinations: FragmentDestinations,
    onPopped: (NavBackStackEntry) -> Unit = {},
) {
    var previous = emptyList<NavBackStackEntry>()
    currentBackStack.collect { entries ->
        if (previous.isEmpty() && entries.isNotEmpty()) destinations.keepOnly(entries)
        val popped = previous.filterNot { entry -> entries.any { it.id == entry.id } }
        previous = entries
        popped.forEach {
            destinations.onPopped(it)
            onPopped(it)
        }
    }
}
