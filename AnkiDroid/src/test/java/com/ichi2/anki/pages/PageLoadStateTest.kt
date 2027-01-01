// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.content.ClipboardManager
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.getSystemService
import androidx.core.view.ViewCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.common.destinations.StatisticsDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.common.utils.dp
import com.ichi2.testutils.mockWebResourceRequest
import com.ichi2.testutils.webView
import com.ichi2.testutils.windowInsetsOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Verifies W-06 waiting, failing, retry recovery, and bottom-edge inset behaviour.
 */
@RunWith(AndroidJUnit4::class)
class PageLoadStateTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun `slow page shows placeholder only after 200ms and fades to content on ready`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                compose.mainClock.autoAdvance = false
                compose.mainClock.advanceTimeBy(100)
                compose.waitForIdle()
                compose.onNodeWithTag(PageFragment.PAGE_PLACEHOLDER_TAG).assertDoesNotExist()

                compose.mainClock.advanceTimeBy(200)
                compose.waitForIdle()
                compose.onNodeWithTag(PageFragment.PAGE_PLACEHOLDER_TAG).assertIsDisplayed()

                scenario.onActivity { activity ->
                    val page = activity.fragment as Statistics
                    val webView = page.webViewLayout.webView
                    assertEquals(View.INVISIBLE, page.webViewLayout.visibility)
                    val client = shadowOf(webView).webViewClient as PageWebViewClient
                    client.onPageFinished(webView, webView.url)
                    assertEquals(PageLoadState.Ready, page.pageLoadState)
                    assertEquals(View.VISIBLE, page.webViewLayout.visibility)
                }

                compose.mainClock.advanceTimeBy(300)
                compose.waitForIdle()
                compose.onNodeWithTag(PageFragment.PAGE_PLACEHOLDER_TAG).assertDoesNotExist()
            }
        }

    @Test
    fun `failed main-frame load shows PageHead with Retry and Copy details, and retry recovers`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                lateinit var page: Statistics
                lateinit var webView: WebView
                lateinit var client: PageWebViewClient
                scenario.onActivity { activity ->
                    page = activity.fragment as Statistics
                    webView = page.webViewLayout.webView
                    client = shadowOf(webView).webViewClient as PageWebViewClient
                    val error =
                        mock<WebResourceError> {
                            on { errorCode } doReturn -2
                            on { description } doReturn "ERR_NAME_NOT_RESOLVED"
                        }
                    val req = mockWebResourceRequest(requireNotNull(webView.url), mainFrame = true)
                    client.onReceivedError(webView, req, error)
                    // Android WebView still invokes onPageFinished after an error; it must not clear Failed.
                    client.onPageFinished(webView, webView.url)
                }
                compose.waitForIdle()

                assertIs<PageLoadState.Failed>(page.pageLoadState)
                assertEquals(View.INVISIBLE, page.webViewLayout.visibility)
                compose.onNodeWithText(targetContext.getString(R.string.page_load_failed_title)).assertIsDisplayed()
                compose.onNodeWithText(targetContext.getString(R.string.page_load_retry)).assertIsDisplayed()
                compose.onNodeWithText(targetContext.getString(CommonString.paper_dialog_copy_details)).assertIsDisplayed()

                // Copy details copies diagnostic information to the clipboard.
                compose.onNodeWithText(targetContext.getString(CommonString.paper_dialog_copy_details)).performClick()
                compose.waitForIdle()
                val clip = targetContext.getSystemService<ClipboardManager>()?.primaryClip
                val copied =
                    clip
                        ?.getItemAt(0)
                        ?.text
                        ?.toString()
                        .orEmpty()
                assertContains(copied, "ERR_NAME_NOT_RESOLVED")
                assertContains(copied, "graphs")

                // Tapping Retry reloads the URL and recovers when the client finishes loading.
                compose.onNodeWithText(targetContext.getString(R.string.page_load_retry)).performClick()
                compose.waitForIdle()
                assertEquals(PageLoadState.Loading, page.pageLoadState)

                scenario.onActivity {
                    client.onPageStarted(webView, webView.url, null)
                    client.onPageFinished(webView, webView.url)
                }
                compose.waitForIdle()
                assertEquals(PageLoadState.Ready, page.pageLoadState)
                assertEquals(View.VISIBLE, page.webViewLayout.visibility)
                compose.onNodeWithText(targetContext.getString(R.string.page_load_failed_title)).assertDoesNotExist()
            }
        }

    @Test
    fun `HTTP 500 on main frame transitions to Failed`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                scenario.onActivity { activity ->
                    val page = activity.fragment as Statistics
                    val webView = page.webViewLayout.webView
                    val client = shadowOf(webView).webViewClient as PageWebViewClient
                    val response =
                        WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            500,
                            "Internal Server Error",
                            emptyMap(),
                            ByteArrayInputStream(byteArrayOf()),
                        )
                    client.onReceivedHttpError(webView, mockWebResourceRequest(requireNotNull(webView.url)), response)
                    assertIs<PageLoadState.Failed>(page.pageLoadState)
                }
                compose.waitForIdle()
                compose.onNodeWithText(targetContext.getString(R.string.page_load_failed_title)).assertIsDisplayed()
            }
        }

    @Test
    fun `page that never finishes times out after 15 seconds`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                lateinit var page: Statistics
                scenario.onActivity { activity ->
                    page = activity.fragment as Statistics
                    page.timeoutDispatcher = Dispatchers.Main
                    page.retryLoad()
                }

                advanceTimeBy(16_000)
                runCurrent()
                compose.waitForIdle()

                val failed = assertIs<PageLoadState.Failed>(page.pageLoadState)
                assertContains(failed.details, "15s")
                compose.onNodeWithText(targetContext.getString(R.string.page_load_failed_title)).assertIsDisplayed()
            }
        }

    @Test
    fun `edge-to-edge page runs behind gesture bar and injects bottom inset plus 24dp`() =
        runTest {
            launchActivity<SingleFragmentActivity>(StatisticsDestination).use { scenario ->
                scenario.onActivity { activity ->
                    val page = activity.fragment as Statistics
                    val root = page.requireView()
                    val insets = with(activity) { windowInsetsOf(navBarBottom = 24.dp) }
                    ViewCompat.dispatchApplyWindowInsets(root, insets)
                    assertEquals(0, root.paddingBottom, "Edge-to-edge WebView should extend behind the gesture bar")
                    val script = shadowOf(page.webViewLayout.webView).lastEvaluatedJavascript.orEmpty()
                    assertContains(script, "--hayaki-inset-bottom")
                    assertTrue("'48px'" in script, "Expected 24dp inset + 24dp padding = 48px, got: $script")
                }
            }
        }
}
