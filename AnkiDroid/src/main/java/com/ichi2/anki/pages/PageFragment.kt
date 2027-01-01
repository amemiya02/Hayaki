// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.CallSuper
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.doOnAttach
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.navigation.finishScreen
import com.ichi2.anki.preferences.PrimaryAction
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.workarounds.NestedScrollingSafeWebViewLayout
import com.ichi2.anki.workarounds.OnWebViewRecreatedListener
import com.ichi2.anki.workarounds.SafeWebViewLayout
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.PageHead
import com.ichi2.compose.ui.Placeholder
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.TextAction
import com.ichi2.compose.ui.rememberPlaceholderVisible
import com.ichi2.themes.Themes
import com.ichi2.utils.showDialogIfWebViewOutdated
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import com.ichi2.anki.common.android.R as CommonR

/** Load lifecycle of a bundled web page hosted by [PageFragment]. */
internal sealed interface PageLoadState {
    data object Loading : PageLoadState

    data object Ready : PageLoadState

    data class Failed(
        val details: String,
    ) : PageLoadState
}

/**
 * Base class for displaying Anki HTML pages
 */
abstract class PageFragment :
    Fragment(),
    PostRequestHandler,
    OnWebViewRecreatedListener {
    lateinit var webViewLayout: SafeWebViewLayout
    protected abstract val pagePath: String

    protected var pageTitle by mutableStateOf("")
    internal var pageLoadState by mutableStateOf<PageLoadState>(PageLoadState.Loading)
        private set

    protected var pageLoading: Boolean
        get() = pageLoadState == PageLoadState.Loading
        set(value) {
            if (value) {
                startLoadingState()
            } else {
                markPageReady()
            }
        }

    protected var isPageScrolled by mutableStateOf(false)

    @VisibleForTesting
    internal val isPageScrolledForTest get() = isPageScrolled

    @VisibleForTesting
    internal var loadTimeout: Duration = LOAD_TIMEOUT

    @VisibleForTesting
    internal var timeoutDispatcher: CoroutineDispatcher = Dispatchers.Default

    protected open val scrollToolbar = false
    protected open val showBack = true
    protected open val bottomInsetHandledByHost = false

    /**
     * When true, the WebView runs behind the gesture navigation bar and receives the bottom inset
     * plus 24dp via `--hayaki-inset-bottom`. Set false where native controls or an editor bar sit
     * at the bottom edge.
     */
    protected open val edgeToEdgeBottom: Boolean get() = !bottomInsetHandledByHost
    protected open val selectDeck: (() -> Unit)? = null

    protected open val save: (() -> Unit)? = null

    private var bottomInsetCssPx: Int = DEFAULT_BOTTOM_INSET_DP
    private var loadTimeoutJob: Job? = null
    private var currentPageUrl: String? = null
    private var overlayHidesWebView: Boolean = false

    /** The page's app bar */
    @Composable
    protected open fun PageHeader() {
        val background = Modifier.background(MaterialTheme.foundation.colors.background)
        val saveLabel = stringResource(CommonString.save)
        ScreenTitleBar(
            title = pageTitle,
            onBack = backAction,
            modifier = background,
            onTitleClick = selectDeck,
            primaryAction = save?.let { onSave -> PrimaryAction(label = saveLabel, onClick = onSave) },
            scrolled = isPageScrolled,
        )
    }

    /** Optional native footer docked below the WebView (e.g. Import's primary action) */
    @Composable
    protected open fun PageFooter() { }

    /** Quiet placeholder cards shown when loading takes longer than 200ms */
    @Composable
    protected open fun LoadingPlaceholder() {
        PagePlaceholderCards(cardHeights = listOf(120.dp, 160.dp, 160.dp))
    }

    /** Optional custom overlay above the WebView (e.g. an unreadable import file's PageHead) */
    @Composable
    protected open fun PageOverlay() { }

    /** Leaves the page, or null where it is a tab */
    protected val backAction: (() -> Unit)?
        get() = if (showBack) ({ requireActivity().onBackPressedDispatcher.onBackPressed() }) else null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val context = inflater.context
        val mistColor = MaterialColors.getColor(context, CommonR.attr.foundationBackground, "PageFragment")
        val header =
            ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AnkiDroidTheme { PageHeader() }
                }
            }
        val appBar =
            AppBarLayout(context).apply {
                setBackgroundColor(mistColor)
                elevation = 0f
                addView(
                    header,
                    AppBarLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                        scrollFlags =
                            if (scrollToolbar) {
                                AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
                                    AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
                            } else {
                                0
                            }
                    },
                )
            }
        webViewLayout = if (scrollToolbar) NestedScrollingSafeWebViewLayout(context) else SafeWebViewLayout(context)
        webViewLayout.visibility = View.INVISIBLE
        webViewLayout.alpha = 0f
        val stateOverlay =
            ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AnkiDroidTheme {
                        PageLoadOverlay(
                            state = pageLoadState,
                            onRetry = ::retryLoad,
                            onCopyDetails = ::copyFailureDetails,
                            placeholder = { LoadingPlaceholder() },
                        )
                        PageOverlay()
                    }
                }
            }
        val webContainer =
            FrameLayout(context).apply {
                setBackgroundColor(mistColor)
                addView(webViewLayout, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                addView(stateOverlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            }
        val footerView =
            ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AnkiDroidTheme { PageFooter() }
                }
            }
        val body =
            android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setBackgroundColor(mistColor)
                addView(
                    webContainer,
                    android.widget.LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f),
                )
                addView(
                    footerView,
                    android.widget.LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT),
                )
            }
        return CoordinatorLayout(context).apply {
            setBackgroundColor(mistColor)
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val safe = insets.getInsets(systemBars() or displayCutout())
                val bottomPadding = if (bottomInsetHandledByHost || edgeToEdgeBottom) 0 else safe.bottom
                view.updatePadding(left = safe.left, top = safe.top, right = safe.right, bottom = bottomPadding)
                val density = resources.displayMetrics.density.coerceAtLeast(1f)
                val bottomDp = if (edgeToEdgeBottom) (safe.bottom / density).roundToInt() else 0
                val nextBottomInset = bottomDp + DEFAULT_BOTTOM_INSET_DP
                if (nextBottomInset != bottomInsetCssPx) {
                    bottomInsetCssPx = nextBottomInset
                    if (::webViewLayout.isInitialized) applyBottomInsetCss()
                }
                insets.inset(safe.left, safe.top, safe.right, bottomPadding)
            }
            doOnAttach { ViewCompat.requestApplyInsets(it) }
            addView(appBar, CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(
                body,
                CoordinatorLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
                    behavior = AppBarLayout.ScrollingViewBehavior()
                },
            )
        }
    }

    /**
     * Override this to set a custom [WebViewClient] to the page.
     * This is called in [onViewCreated].
     *
     * @param savedInstanceState If non-null, this fragment is being re-constructed
     * from a previous saved state as given here.
     */
    protected open fun onCreateWebViewClient(savedInstanceState: Bundle?) = PageWebViewClient()

    protected open fun onWebViewCreated() { }

    protected open fun onPageScrolled(
        webView: View,
        scrollY: Int,
        oldScrollY: Int,
    ) { }

    /**
     * When the webview calls `BridgeCommand("foo")`, the PageFragment execute `bridgeCommands["foo"]`.
     * By default, only bridge command is allowed, subclasses must redefine it if they expect bridge commands.
     */
    open val bridgeCommands: Map<String, () -> Unit> = mapOf()

    /**
     * Ensures that [pageWebViewClient] can receive `bridgeCommand` requests and execute the command from [bridgeCommands].
     */
    private fun setupBridgeCommand(pageWebViewClient: PageWebViewClient) {
        if (bridgeCommands.isEmpty()) {
            return
        }
        webViewLayout.addJavascriptInterface(
            object : Any() {
                @JavascriptInterface
                fun bridgeCommandImpl(request: String) {
                    bridgeCommands.getOrDefault(request) {
                        Timber.d("Unknown request received %s", request)
                    }()
                }
            },
            "bridgeCommandInterface",
        )
        pageWebViewClient.onPageFinishedCallbacks.add { webView ->
            webView.evaluateJavascript(
                "bridgeCommand = function(request){ bridgeCommandInterface.bridgeCommandImpl(request); };",
            ) {}
        }
    }

    @CallSuper
    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        // the pages can't send requests without PostRequestBridge, which requires a modern WebView
        val isOutdated =
            with(requireContext()) {
                showDialogIfWebViewOutdated {
                    finishScreen()
                }
            }
        if (isOutdated) {
            Timber.w("${this::class.simpleName} requires modern WebView version, aborting load")
            return
        }
        setupWebView(savedInstanceState)
    }

    private fun setupWebView(savedInstanceState: Bundle?) {
        val pageWebViewClient =
            onCreateWebViewClient(savedInstanceState).apply {
                onPageReadyCallback = ::markPageReady
                onPageErrorCallback = ::markPageFailed
                onPageFinishedCallbacks.add(0) { webView ->
                    applyBottomInsetCss(webView)
                }
            }
        webViewLayout.apply {
            // Transparent over Mist until first paint so a loading page never flashes white.
            setBackgroundColor(Color.TRANSPARENT)
            setAcceptThirdPartyCookies(true)
            with(settings) {
                javaScriptEnabled = true
                displayZoomControls = false
                builtInZoomControls = true
                setSupportZoom(true)
            }
            setWebViewClient(pageWebViewClient)
            setWebChromeClient(PageChromeClient())
            setOnScrollChangeListener { scrolledView, _, scrollY, _, oldScrollY ->
                isPageScrolled = scrollY > 0
                onPageScrolled(scrolledView, scrollY, oldScrollY)
            }
            setupBridgeCommand(pageWebViewClient)
            onWebViewCreated()
        }
        PostRequestBridge(this, viewLifecycleOwner.lifecycleScope).attachTo(webViewLayout)
        val nightMode = if (Themes.isNightTheme) "#night" else ""
        val url = "${PostRequestBridge.BASE_URL}$pagePath$nightMode".toUri().toString()
        currentPageUrl = url
        startLoadingState()
        Timber.i("Loading $url")
        webViewLayout.loadUrl(url)
    }

    private fun startLoadingState() {
        loadTimeoutJob?.cancel()
        pageLoadState = PageLoadState.Loading
        if (::webViewLayout.isInitialized) {
            webViewLayout.visibility = View.INVISIBLE
            webViewLayout.alpha = 0f
        }
        if (view != null) {
            loadTimeoutJob =
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(timeoutDispatcher) { delay(loadTimeout) }
                    if (pageLoadState == PageLoadState.Loading) {
                        markPageFailed("Timed out loading $pagePath after ${loadTimeout.inWholeSeconds}s")
                    }
                }
        }
    }

    internal fun markPageReady() {
        loadTimeoutJob?.cancel()
        loadTimeoutJob = null
        if (pageLoadState is PageLoadState.Failed) return
        pageLoadState = PageLoadState.Ready
        if (!::webViewLayout.isInitialized || overlayHidesWebView) return
        webViewLayout.isVisible = true
        val ctx = context
        if (ctx != null && Animations.areAnimationsEnabled(ctx)) {
            webViewLayout
                .animate()
                .alpha(1f)
                .setDuration(Motion.STATE.toLong())
                .start()
        } else {
            webViewLayout.alpha = 1f
        }
    }

    /** Hides or restores the WebView while a full-screen subclass [PageOverlay] is active. */
    protected fun setOverlayHidesWebView(hidden: Boolean) {
        if (overlayHidesWebView == hidden) return
        overlayHidesWebView = hidden
        if (!::webViewLayout.isInitialized) return
        if (hidden) {
            webViewLayout.animate().cancel()
            webViewLayout.visibility = View.INVISIBLE
            webViewLayout.alpha = 0f
        } else if (pageLoadState == PageLoadState.Ready) {
            webViewLayout.isVisible = true
            webViewLayout.alpha = 1f
        }
    }

    internal fun markPageFailed(details: String) {
        loadTimeoutJob?.cancel()
        loadTimeoutJob = null
        Timber.w("Page load failed (%s): %s", pagePath, details)
        pageLoadState = PageLoadState.Failed(details)
        if (::webViewLayout.isInitialized) {
            webViewLayout.animate().cancel()
            webViewLayout.visibility = View.INVISIBLE
            webViewLayout.alpha = 0f
        }
    }

    internal fun retryLoad() {
        val url = currentPageUrl ?: return
        startLoadingState()
        if (::webViewLayout.isInitialized) {
            webViewLayout.loadUrl(url)
        }
    }

    private fun copyFailureDetails(details: String) {
        val ctx = context ?: return
        val clipboard = ctx.getSystemService<ClipboardManager>() ?: return
        val summary = "Page: $pagePath\nURL: ${currentPageUrl.orEmpty()}\nError: $details"
        clipboard.setPrimaryClip(ClipData.newPlainText("Hayaki page error", summary))
        showSnackbar(TR.errorsCopiedToClipboard())
    }

    private fun applyBottomInsetCss(webView: WebView? = null) {
        val script = "document.documentElement.style.setProperty('--hayaki-inset-bottom', '${bottomInsetCssPx}px');"
        if (webView != null) {
            webView.evaluateJavascript(script, null)
        } else {
            webViewLayout.evaluateJavascript(script)
        }
    }

    override suspend fun handlePostRequest(
        uri: PostRequestUri,
        bytes: ByteArray,
    ): ByteArray {
        val methodName = uri.backendMethodName ?: throw IllegalArgumentException("unhandled request: $uri")

        val resolvedUiMethod =
            when (val uiResponse = activity.handleUiPostRequest(methodName, bytes, this)) {
                is UiPostRequestResponse.Handled -> return uiResponse.data
                is UiPostRequestResponse.UnknownMethod -> false
                is UiPostRequestResponse.Ignored -> true
            }

        return handleCollectionPostRequest(methodName, bytes) ?: run {
            if (!resolvedUiMethod) {
                Timber.w("Unknown TS method called.")
                Timber.d("No handlers resolve TS method %s", methodName)
            }
            throw IllegalArgumentException("unhandled method: $methodName")
        }
    }

    @CallSuper
    override fun onDestroyView() {
        loadTimeoutJob?.cancel()
        loadTimeoutJob = null
        webViewLayout.destroy()
        super.onDestroyView()
    }

    override fun onWebViewRecreated() {
        setupWebView(null)
    }

    companion object {
        internal val PLACEHOLDER_DELAY = 200.milliseconds
        internal val LOAD_TIMEOUT = 15.seconds
        internal const val PAGE_PLACEHOLDER_TAG = "page_loading_placeholder"
        private const val DEFAULT_BOTTOM_INSET_DP = 24
    }
}

@Composable
private fun PageLoadOverlay(
    state: PageLoadState,
    onRetry: () -> Unit,
    onCopyDetails: (String) -> Unit,
    placeholder: @Composable () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    when (state) {
        is PageLoadState.Failed -> {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(foundation.colors.background)
                    .padding(horizontal = foundation.spacing.screenMargin),
            ) {
                PageHead(
                    icon = CommonR.drawable.symbol_error,
                    title = stringResource(R.string.page_load_failed_title),
                    actions = {
                        PrimaryButton(
                            label = stringResource(R.string.page_load_retry),
                            onClick = onRetry,
                            size = ButtonSize.Large,
                        )
                        TextAction(
                            label = stringResource(CommonString.paper_dialog_copy_details),
                            onClick = { onCopyDetails(state.details) },
                        )
                    },
                )
            }
        }
        PageLoadState.Loading, PageLoadState.Ready -> {
            val showPlaceholder =
                rememberPlaceholderVisible(
                    loading = state == PageLoadState.Loading,
                    after = PageFragment.PLACEHOLDER_DELAY,
                )
            val alpha by animateFloatAsState(
                targetValue = if (showPlaceholder) 1f else 0f,
                animationSpec = foundation.motion.state(),
                label = "page placeholder",
            )
            if (alpha > 0f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .testTag(PageFragment.PAGE_PLACEHOLDER_TAG)
                        .graphicsLayer { this.alpha = alpha }
                        .background(foundation.colors.background),
                ) {
                    placeholder()
                }
            }
        }
    }
}

/** Quiet Surface placeholder cards matching the bundled page card layout. */
@Composable
internal fun PagePlaceholderCards(
    cardHeights: List<Dp>,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = foundation.spacing.screenMargin, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        cardHeights.forEach { cardHeight ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(cardHeight)
                    .background(cardColor, foundation.shapes.group)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Placeholder(width = 120.dp, height = 16.dp)
                Placeholder(width = 200.dp, height = 12.dp)
                if (cardHeight >= 160.dp) {
                    Placeholder(width = 260.dp, height = 12.dp)
                }
            }
        }
    }
}
