// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser.search

import com.ichi2.anki.libanki.Collection

/**
 * A common search Browse offers as a chip.
 *
 * A chip is only a shortcut for typing: it writes [term] into the search the learner sees, and it is
 * on whenever the search holds that term, whether the chip or the learner put it there.
 *
 * @param state the same choice in the Card state filter. States are alternatives there, so two of
 * these chips search for either state: `(is:due OR is:new)`.
 */
enum class QuickFilter(
    val term: String,
    val state: CardState? = null,
) {
    DueToday("is:due", CardState.Due),
    New("is:new", CardState.New),
    Learning("is:learn", CardState.Learning),
    Flagged("-flag:0"),
    Suspended("is:suspended", CardState.Suspended),
    AddedToday("added:1"),
    ;

    companion object {
        /** The Card states with a chip of their own */
        val states = entries.mapNotNull { it.state }.toSet()
    }
}

/** The quick filters this search holds: those whose chips show as selected. */
context(col: Collection)
internal fun SearchRequest.quickFilters(): Set<QuickFilter> {
    val terms = query.clauses().flatten()
    return QuickFilter.entries.filter { it.term in terms || it.state in filters.cardStates }.toSet()
}

/** Whether the chips say all of this search, once [populateChips] has taken their terms out of it */
context(col: Collection)
internal fun SearchRequest.isInChips(): Boolean =
    // Note Types have no chip, and a chip's Card state left in the query is no plain choice of that state
    filters.noteTypes.isEmpty() &&
        query.clauses().all { choices -> QuickFilter.entries.any { it.state == null && choices == listOf(it.term) } }

/** Adds [filter]'s term to this search, or takes every copy of it out. The rest of the search stays. */
context(col: Collection)
internal fun SearchRequest.toggle(filter: QuickFilter): SearchRequest {
    if (filter !in quickFilters()) {
        if (filter.state != null) return copyFilters { it.copy(cardStates = it.cardStates + filter.state) }
        if (query.isBlank()) return copy(query = filter.term)
        // the Engine joins them, so `dog OR cat` becomes a group instead of `dog OR cat -flag:0`
        val joined = runCatching { col.buildSearchString(listOf(query, filter.term)) }
        return copy(query = joined.getOrDefault("$query ${filter.term}"))
    }
    val clauses = query.clauses()
    val remaining =
        if (clauses.none { filter.term in it }) {
            query
        } else {
            clauses
                .map { choices -> choices.filter { it != filter.term } }
                .filter { it.isNotEmpty() }
                .joinToString(" ") { it.singleOrNull() ?: it.joinToString(separator = " OR ", prefix = "(", postfix = ")") }
        }
    return SearchRequest(remaining, filters.copy(cardStates = filters.cardStates.filter { it != filter.state }))
}

/**
 * The search as the conditions it joins with AND, each as its alternatives: `a (b OR c)` is
 * `[[a], [b, c]]`. A condition of any other shape, such as `-(a b)`, stays whole.
 */
context(col: Collection)
private fun String.clauses(): List<List<String>> {
    if (isBlank()) return emptyList()
    val normalized = SearchString.fromUserInput(this).getOrNull()?.value ?: return listOf(listOf(this))
    val terms = normalized.topLevelTerms()
    if ("OR" in terms) return listOf(terms.disjunctionChoices() ?: listOf(normalized))
    return terms.filter { it != "AND" }.map { term ->
        term
            .takeIf { it.startsWith('(') && it.endsWith(')') }
            ?.run { substring(1, lastIndex).topLevelTerms().disjunctionChoices() }
            ?: listOf(term)
    }
}
