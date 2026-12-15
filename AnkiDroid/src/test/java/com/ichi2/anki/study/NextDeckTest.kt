// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.study

import anki.decks.DeckTreeNode
import anki.decks.deckTreeNode
import com.ichi2.anki.libanki.sched.DeckNode
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Where Continue goes from a finished Deck ([nextDeckAfter]) */
class NextDeckTest {
    private fun deck(
        id: Long,
        name: String,
        cards: Int = 0,
        depth: Int = 0,
        vararg children: DeckTreeNode,
    ): DeckTreeNode =
        deckTreeNode {
            deckId = id
            this.name = name
            level = depth + 1
            newCount = cards
            this.children.addAll(children.toList())
        }

    private fun tree(vararg decks: DeckTreeNode) = DeckNode(deckTreeNode { children.addAll(decks.toList()) }, "")

    @Test
    fun `it is the next Deck in list order which has Cards`() {
        val tree = tree(deck(1, "A", cards = 5), deck(2, "B"), deck(3, "C"), deck(4, "D", cards = 4), deck(5, "E", cards = 9))

        assertEquals(NextDeck(4, "D", cards = 4), tree.nextDeckAfter(2))
    }

    @Test
    fun `after the last Deck it starts again from the top`() {
        val tree = tree(deck(1, "A"), deck(2, "B", cards = 3), deck(3, "C"))

        assertEquals(NextDeck(2, "B", cards = 3), tree.nextDeckAfter(3))
    }

    @Test
    fun `the finished Deck's children are done with it`() {
        val tree =
            tree(
                deck(1, "A", cards = 2, depth = 0, deck(2, "A1", cards = 2, depth = 1, deck(3, "A11", cards = 1, depth = 2))),
                deck(4, "B", cards = 6),
            )

        assertEquals(4, tree.nextDeckAfter(1)?.id)
    }

    @Test
    fun `a finished child goes on to its sibling`() {
        val tree = tree(deck(1, "A", cards = 7, depth = 0, deck(2, "A1", depth = 1), deck(3, "A2", cards = 7, depth = 1)))

        assertEquals(NextDeck(3, "A2", cards = 7), tree.nextDeckAfter(2))
    }

    @Test
    fun `there is none when no other Deck has Cards, even if the finished one got more`() {
        val tree = tree(deck(1, "A"), deck(2, "B", cards = 3, depth = 0, deck(3, "B1", cards = 3, depth = 1)))

        assertNull(tree.nextDeckAfter(2))
        assertNull(tree().nextDeckAfter(2))
    }
}
