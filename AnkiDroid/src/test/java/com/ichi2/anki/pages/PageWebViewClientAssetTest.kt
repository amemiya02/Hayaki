// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.provider.Settings
import androidx.compose.ui.graphics.toArgb
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.compose.theme.LightSignals
import com.ichi2.utils.toRGBHex
import org.jsoup.Jsoup
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class PageWebViewClientAssetTest : PageWebViewClientTestBase() {
    @Test
    fun `bundled SvelteKit CSP matches the reviewed declaration`() {
        val bundledHtml =
            targetContext.assets
                .open("backend/sveltekit/index.html")
                .bufferedReader()
                .use { it.readText() }
        val policies = Jsoup.parse(bundledHtml).select("meta[http-equiv=content-security-policy]").map { it.attr("content") }

        // Pin the entire declaration, including the bootstrap script hash, to require review on backend updates.
        // Backend updates are expected to change this hash and fail this test until the new declaration is reviewed.
        val expectedPolicy = "script-src 'self' 'sha256-j/X8v/F/mPqNMlQF+lQyy3py0YEnSOWvb6ONXOGOpzI='"
        assertEquals(
            listOf(expectedPolicy),
            policies,
            "Bundled SvelteKit CSP changed. This is expected after a backend update changes the bootstrap script hash. " +
                "Review the policy and the congrats exemption before updating this expectation.",
        )
    }

    @Test
    fun `congrats omits CSP so custom study and unbury bridge links can run`() =
        withStatistics { view, client ->
            val bundledHtml =
                view.context.assets
                    .open("backend/sveltekit/index.html")
                    .bufferedReader()
                    .use { it.readText() }
            val expected = Jsoup.parse(bundledHtml)
            assertNotNull(expected.selectFirst("meta[http-equiv=content-security-policy]"))
            expected.select("meta[http-equiv=content-security-policy]").remove()

            val url =
                assertNotNull(view.url)
                    .toUri()
                    .buildUpon()
                    .path("/congrats")
                    .build()
            val response = assertNotNull(client.shouldInterceptRequest(view, request(url.toString())))
            val html = response.data.bufferedReader().use { it.readText() }
            assertEquals(expected.outerHtml(), Jsoup.parse(html).outerHtml())
        }

    @Test
    fun `Anki Pages add a theme without changing the bundled HTML and CSP`() =
        withStatistics { view, client ->
            val expected =
                view.context.assets
                    .open("backend/sveltekit/index.html")
                    .bufferedReader()
                    .use { Jsoup.parse(it.readText()) }
            assertNotNull(expected.selectFirst("meta[http-equiv=content-security-policy]"))

            val pageUrl = assertNotNull(view.url).toUri()
            val paths =
                listOf(
                    "/graphs",
                    "/card-info",
                    "/change-notetype",
                    "/deck-options",
                    "/import-anki-package",
                    "/import-csv",
                    "/image-occlusion",
                    "/deck-options/1",
                    "/card-info/1/2",
                )
            for (path in paths) {
                val url = pageUrl.buildUpon().path(path).build()
                val response = assertNotNull(client.shouldInterceptRequest(view, request(url.toString())))
                val html = response.data.bufferedReader().use { Jsoup.parse(it.readText()) }
                assertNotNull(html.selectFirst("meta[name=color-scheme]"), path).remove()
                assertNotNull(html.selectFirst("link[rel=stylesheet][href=/hayaki/anki-pages.css]"), path).remove()
                val root = assertNotNull(html.selectFirst("html[data-hayaki-page]"), path)
                assertEquals(path.removePrefix("/").substringBefore("/"), root.attr("data-hayaki-route"), path)
                assertFalse(root.hasAttr("data-hayaki-scale"), path)
                assertFalse(root.hasAttr("data-hayaki-motion"), path)
                root.removeAttr("data-hayaki-page")
                root.removeAttr("data-hayaki-route")
                root.removeAttr("data-hayaki-text")
                assertEquals(expected.outerHtml(), html.outerHtml(), path)
            }
        }

    @Test
    fun `pages receive data-hayaki-scale=130+ from 130 percent text`() {
        val cases = listOf(1.0f to "", 1.29f to "", 1.3f to "130+", 2.0f to "130+")
        for ((fontScale, expected) in cases) {
            RuntimeEnvironment.setFontScale(fontScale)
            withStatistics { view, client ->
                val response = assertNotNull(client.shouldInterceptRequest(view, request(assertNotNull(view.url))))
                val html = response.data.bufferedReader().use { Jsoup.parse(it.readText()) }
                assertEquals(expected, html.root().child(0).attr("data-hayaki-scale"), "fontScale=$fontScale")
            }
        }
    }

    @Test
    fun `pages receive data-hayaki-motion=none when animations are disabled`() {
        val resolver = targetContext.contentResolver
        val previous = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        try {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            withStatistics { view, client ->
                val response = assertNotNull(client.shouldInterceptRequest(view, request(assertNotNull(view.url))))
                val html = response.data.bufferedReader().use { Jsoup.parse(it.readText()) }
                assertEquals("none", html.root().child(0).attr("data-hayaki-motion"))
            }
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, previous)
        }
    }

    @Test
    fun `stylesheet emits --hayaki-text-scale from fontScale capped at 1_6`() {
        val cases = listOf(1.0f to "1.00", 1.3f to "1.30", 1.6f to "1.60", 2.0f to "1.60")
        for ((fontScale, expected) in cases) {
            RuntimeEnvironment.setFontScale(fontScale)
            withStatistics { view, client ->
                val url = assertNotNull(view.url).toUri().buildUpon().path("/hayaki/anki-pages.css")
                val response = assertNotNull(client.shouldInterceptRequest(view, request(url.toString())))
                val css = response.data.bufferedReader().use { it.readText() }
                assertContains(css, "--hayaki-text-scale: $expected;", message = "fontScale=$fontScale")
            }
        }
    }

    @Test
    fun `bundled graphs page structure matches Statistics CSS and script selectors`() {
        val bundle = readBundledSvelteKitBundle()
        val requiredTokens =
            listOf(
                "range-box",
                "range-box-pad",
                "statisticsSearchText",
                "graphs-container",
                "class=\"bars\"",
                "bars\${",
                "x-ticks",
                "y-ticks",
                "y2-ticks",
                "cumulative-overlay",
                "hover-columns",
                "class=\"tooltip",
                "class=\"weekdays\"",
                "class=\"days\"",
                "counts-outer",
                "counts-table",
                "table-container",
                "class=\"legend",
                "help-badge",
            )
        for (token in requiredTokens) {
            assertTrue(token in bundle, "Bundled SvelteKit graphs structure no longer contains '$token'")
        }
    }

    @Test
    fun `bundled Deck Options page structure matches CSS selectors`() {
        val bundle = readBundledSvelteKitBundle()
        val requiredTokens =
            listOf(
                "deck-options-page",
                "sticky-container",
                "button-bar",
                "select-container",
                "spin-box",
                "easy-days-settings",
                "alert-warning",
                "alert-danger",
                "alert-info",
                "modal-content",
                "modal-header",
                "btn-close",
                "id=\"nav\"",
                "popover",
                "type=\"range\"",
                "chevron",
            )
        for (token in requiredTokens) {
            assertTrue(token in bundle, "Bundled SvelteKit deck-options structure no longer contains '$token'")
        }
    }

    @Test
    fun `bundled Card Info, Import, and Change Note Type structures match CSS and script selectors`() {
        val bundle = readBundledSvelteKitBundle()
        val requiredTokens =
            listOf(
                "stats-table",
                "revlog-table",
                "column-head",
                "column-content",
                "revlog-ease1",
                "hidden-xs",
                "forgetting-curve",
                "time-range-selector",
                "pre-import-page",
                "class=\"filename",
                "class=\"import ",
                "class=\"preview ",
                "details-table",
                "error-box",
                "error-text",
                "desktop-only",
                "getCsvMetadata",
                "getImportAnkiPackagePresets",
                "importCsv",
                "importAnkiPackage",
                "class=\"save ",
                "arrow-container",
                "d-flex flex-row w-100",
                "changeNotetype",
            )
        for (token in requiredTokens) {
            assertTrue(token in bundle, "Bundled SvelteKit page structure no longer contains '$token'")
        }
    }

    private fun readBundledSvelteKitBundle(): String {
        val assets = targetContext.assets
        val dirs = listOf("backend/sveltekit/app/immutable/nodes", "backend/sveltekit/app/immutable/chunks")
        return buildString {
            for (dir in dirs) {
                for (file in assets.list(dir).orEmpty()) {
                    if (!file.endsWith(".mjs")) continue
                    append(assets.open("$dir/$file").bufferedReader().use { it.readText() })
                    append('\n')
                }
            }
        }
    }

    @Test
    fun `a page is told of large text`() {
        val sizes =
            listOf(
                Triple(411, 1.5f, "normal"),
                Triple(411, 1.75f, "large"),
                Triple(800, 1.75f, "large"),
                Triple(360, 1.3f, "normal"),
                Triple(360, 1.5f, "large"),
                Triple(320, 1.3f, "large"),
            )
        for ((width, fontScale, expected) in sizes) {
            RuntimeEnvironment.setQualifiers("w${width}dp")
            RuntimeEnvironment.setFontScale(fontScale)
            withStatistics { view, client ->
                val response = assertNotNull(client.shouldInterceptRequest(view, request(assertNotNull(view.url))))
                val html = response.data.bufferedReader().use { Jsoup.parse(it.readText()) }
                assertEquals(expected, html.root().child(0).attr("data-hayaki-text"), "$width dp at $fontScale")
            }
        }
    }

    @Test
    fun `with large text the bar of Deck options scrolls away and shows the whole name of the preset`() {
        // Anki's bar is sticky, and a name of several lines in it would cover the settings
        val large = """[data-hayaki-text="large"]"""
        assertContains(deckOptionsStyleOf("$large .sticky-container"), "position: relative;")
        assertContains(deckOptionsStyleOf("$large .select-container .label"), "overflow-wrap: anywhere;")
        // Save is above a name which needs the width
        assertContains(deckOptionsStyleOf("$large .button-bar"), "flex-wrap: wrap-reverse;")
    }

    @Test
    fun `a menu of the bar in Deck options ends on the screen`() {
        // The bar is sticky, so scrolling the page does not bring the end of its menu into view
        assertContains(deckOptionsStyleOf(" .button-bar .popover"), "max-height: min(400px, 100vh - 72px);")
    }

    /** What the stylesheet has for the elements of Deck options that [selector] finds, or nothing */
    private fun deckOptionsStyleOf(selector: String): String {
        val css =
            targetContext.assets
                .open("anki-pages.css")
                .bufferedReader()
                .use { it.readText() }
        val rule = """html[data-hayaki-route="deck-options"]$selector {"""
        return css.substringAfter(rule, missingDelimiterValue = "").substringBefore("}")
    }

    @Test
    fun `the stylesheet has the signal of each Rating`() =
        withStatistics { view, client ->
            val url = assertNotNull(view.url).toUri().buildUpon().path("/hayaki/anki-pages.css")
            val response = assertNotNull(client.shouldInterceptRequest(view, request(url.toString())))
            val css = response.data.bufferedReader().use { it.readText() }
            val signals = with(LightSignals) { mapOf("learning" to learning, "hard" to hard, "review" to due, "new" to new) }
            for ((name, color) in signals) {
                assertContains(css, "--hayaki-$name: ${color.toArgb().toRGBHex()};")
            }
        }

    @Test
    fun `page styles are limited to an exact path on the page origin, and no font is served`() =
        withStatistics { view, client ->
            val pageUrl = assertNotNull(view.url).toUri()
            for ((path, mimeType) in listOf("/hayaki/anki-pages.css" to "text/css")) {
                val url = pageUrl.buildUpon().path(path).build()
                val response = assertNotNull(client.shouldInterceptRequest(view, request(url.toString())))
                assertEquals(mimeType, response.mimeType)
                response.data.close()
                assertNull(client.shouldInterceptRequest(view, request(url.buildUpon().encodedAuthority("example.org").toString())))
            }
            assertNull(client.shouldInterceptRequest(view, request(pageUrl.buildUpon().path("/hayaki/other.ttf").toString())))
            assertNull(client.shouldInterceptRequest(view, request(pageUrl.buildUpon().path("/hayaki/newsreader.ttf").toString())))
        }

    @Test
    fun `unsupported routes do not serve bundled HTML`() =
        withStatistics { view, client ->
            val pageUrl = assertNotNull(view.url).toUri()
            for (path in listOf("/", "/unknown", "/graphs-other", "/editor", "/editor/1", "/preferences")) {
                val url = pageUrl.buildUpon().path(path).build()
                assertNull(client.shouldInterceptRequest(view, request(url.toString())), path)
            }
        }

    @Test
    fun `bundled assets are served unchanged`() =
        withStatistics { view, client ->
            val url =
                assertNotNull(view.url)
                    .toUri()
                    .buildUpon()
                    .path("/_app/version.json")
                    .build()
            val expected =
                view.context.assets
                    .open("backend/sveltekit/app/version.json")
                    .use { it.readBytes() }
            val response = assertNotNull(client.shouldInterceptRequest(view, request(url.toString())))
            assertContentEquals(expected, response.data.use { it.readBytes() })
        }

    @Test
    fun `only the page server can serve bundled pages and assets`() =
        withStatistics { view, client ->
            val pageUrl = assertNotNull(view.url).toUri()
            // Use a real file in the backend.
            val assetUrl = pageUrl.buildUpon().path("/_app/version.json").build()
            for (url in listOf(pageUrl, assetUrl)) {
                assertNotNull(client.shouldInterceptRequest(view, request(url.toString())), url.toString()).data.close()

                val otherOrigins =
                    listOf(
                        url.buildUpon().scheme("http").build(),
                        url.buildUpon().encodedAuthority("${url.host}:8443").build(),
                        url.buildUpon().encodedAuthority("example.org").build(),
                        url.buildUpon().encodedAuthority("user@${url.encodedAuthority}").build(),
                    )
                for (other in otherOrigins) {
                    assertNull(client.shouldInterceptRequest(view, request(other.toString())), other.toString())
                }
            }
        }
}
