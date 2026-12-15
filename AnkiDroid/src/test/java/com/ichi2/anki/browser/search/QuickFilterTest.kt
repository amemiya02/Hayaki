// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser.search

import com.ichi2.testutils.JvmTest
import org.junit.Test
import kotlin.test.assertEquals

/** A [QuickFilter] chip and the search text always say the same thing. */
class QuickFilterTest : JvmTest() {
    @Test
    fun `turning a chip on writes its term`() {
        val written = QuickFilter.entries.associateWith { SearchRequest("").toggled(it).toValidSearchString() }
        assertEquals(
            mapOf(
                QuickFilter.DueToday to "is:due",
                QuickFilter.New to "is:new",
                QuickFilter.Learning to "is:learn",
                QuickFilter.Flagged to "-flag:0",
                QuickFilter.Suspended to "is:suspended",
                QuickFilter.AddedToday to "added:1",
            ),
            written,
        )
    }

    @Test
    fun `typing a term turns its chip on and removing it turns the chip off`() {
        for (filter in QuickFilter.entries) {
            assertEquals(setOf(filter), chipsFor(filter.term), filter.term)
            assertEquals(setOf(filter), chipsFor("dog ${filter.term} tag:pet"), filter.term)
            assertEquals(emptySet(), chipsFor("dog tag:pet"), filter.term)
        }
    }

    @Test
    fun `turning a chip off leaves the rest of the search`() {
        for (filter in QuickFilter.entries) {
            assertEquals("dog", typed("dog ${filter.term}").toggled(filter).toValidSearchString(), filter.term)
            assertEquals("", typed(filter.term).toggled(filter).query, filter.term)
        }
    }

    @Test
    fun `a chip and back again is the same search`() {
        for (search in listOf("dog", "dog OR cat", "\"deck:My Deck\" -is:new", "(dog OR cat) bird")) {
            for (filter in QuickFilter.entries) {
                val restored = typed(search).toggled(filter).toggled(filter)
                assertEquals(typed(search).toValidSearchString().ungrouped(), restored.toValidSearchString().ungrouped(), "$search $filter")
            }
        }
    }

    @Test
    fun `a chip narrows every alternative of the search`() {
        assertEquals("(dog OR cat) -flag:0", typed("dog OR cat").toggled(QuickFilter.Flagged).toValidSearchString())
        assertEquals("(dog OR cat) is:due", typed("dog OR cat").toggled(QuickFilter.DueToday).toValidSearchString())
    }

    @Test
    fun `two states search for either`() {
        val both = typed("is:due").toggled(QuickFilter.New)
        assertEquals("is:due OR is:new", both.toValidSearchString())
        assertEquals("dog (is:due OR is:new)", typed("dog is:due").toggled(QuickFilter.New).toValidSearchString())
        assertEquals(setOf(QuickFilter.DueToday, QuickFilter.New), chipsFor("(is:due OR is:new)"))
        assertEquals("is:new", both.toggled(QuickFilter.DueToday).toValidSearchString())
    }

    @Test
    fun `two typed states select both chips and each can be taken out`() {
        val search = "is:due is:suspended"
        assertEquals(setOf(QuickFilter.DueToday, QuickFilter.Suspended), chipsFor(search))
        assertEquals("is:suspended", typed(search).toggled(QuickFilter.DueToday).toValidSearchString())
        assertEquals("is:due", typed(search).toggled(QuickFilter.Suspended).toValidSearchString())
    }

    @Test
    fun `flagged and added today narrow each other`() {
        val search = typed("-flag:0").toggled(QuickFilter.AddedToday)
        assertEquals("-flag:0 added:1", search.toValidSearchString())
        assertEquals(setOf(QuickFilter.Flagged, QuickFilter.AddedToday), chipsFor("-flag:0 added:1"))
    }

    @Test
    fun `other terms do not select a chip`() {
        for (search in listOf("-is:due", "flag:1", "added:7", "is:review", "is:buried", "due", "\"is due\"", "-(is:new OR dog)")) {
            assertEquals(emptySet(), chipsFor(search), search)
        }
    }

    @Test
    fun `an unfinished search keeps its text`() {
        assertEquals("(dog -flag:0", typed("(dog").toggled(QuickFilter.Flagged).query)
        assertEquals(emptySet(), chipsFor("(dog"))
    }

    private fun typed(search: String): SearchRequest = with(col) { SearchRequest(search).populateChips() }

    private fun chipsFor(search: String): Set<QuickFilter> = with(col) { typed(search).quickFilters() }

    /** As Browse does it: the result is read back from its text */
    private fun SearchRequest.toggled(filter: QuickFilter): SearchRequest = with(col) { toggle(filter).populateChips() }

    private fun String.ungrouped() = if (startsWith("(") && indexOf(')') == lastIndex) removeSurrounding("(", ")") else this
}
