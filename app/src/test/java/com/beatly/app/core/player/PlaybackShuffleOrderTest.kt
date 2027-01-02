package com.beatly.app.core.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlaybackShuffleOrderTest {
    @Test
    fun startsAtTheChosenSongAndVisitsEveryTrackExactlyOnce() {
        val discography = 0 until 24
        for (start in discography) {
            val order = PlaybackShuffleOrder.EMPTY.cloneAndSet(discography.count(), start)
            val played = order.indices()
            assertEquals(start, played.first())
            assertEquals(discography.toSet(), played.toSet())
            assertEquals(discography.count(), played.size)
            assertEquals(C.INDEX_UNSET, order.getNextIndex(played.last()))
            assertEquals(C.INDEX_UNSET, order.getPreviousIndex(start))
        }
    }

    @Test
    fun songsAlreadyVisitedStayBehindTheCurrentOneWhenShuffleIsEnabled() {
        val order = PlaybackShuffleOrder.startAt(6, current = 1, visited = listOf(4, 0, 4, 1), random = Random(7))
        assertEquals(listOf(4, 0, 1), order.indices().take(3))
        assertEquals(setOf(2, 3, 5), order.indices().drop(3).toSet())
    }

    @Test
    fun radioExtendsTheTailWithoutReturningToAlreadyVisitedSongs() {
        val cycle = PlaybackShuffleOrder.restore(listOf(1, 3, 0, 2), 4)!!
        val longer = cycle.cloneAndInsert(4, 3)
        assertEquals(listOf(1, 3, 0, 2, 4, 5, 6), longer.indices())
        assertEquals(4, longer.getNextIndex(2))
        assertEquals(C.INDEX_UNSET, longer.getNextIndex(6))
    }

    @Test
    fun anExplicitPlayNextRemainsNextInShuffle() {
        val cycle = PlaybackShuffleOrder.restore(listOf(3, 1, 0, 2), 4)!!
        val updated = cycle.cloneAndInsert(2, 1).moveAfter(1, 2..2)

        assertEquals(listOf(4, 1, 2, 0, 3), updated.indices())
        assertEquals(2, updated.getNextIndex(1))
    }

    @Test
    fun reorderingAndRemovingRowsPreserveTheTraversalOfRemainingSongs() {
        val list = listOf("A", "B", "C", "D", "E")
        val cycle = PlaybackShuffleOrder.restore(listOf(2, 4, 0, 1, 3), list.size)!!
        val moved = cycle.cloneAndMove(1, 3, 3)
        val movedRows = listOf("A", "D", "E", "B", "C")
        assertEquals(cycle.indices().map(list::get), moved.indices().map(movedRows::get))
        val afterRemoval = listOf("A", "D", "B", "C")
        assertEquals(listOf("C", "A", "B", "D"), moved.cloneAndRemove(2, 3).indices().map(afterRemoval::get))
    }

    @Test
    fun aStoredPermutationContinuesFromTheSameSongAndInvalidOrdersAreIgnored() {
        val order = PlaybackShuffleOrder.restore(listOf(1, 0, 4, 2, 3), 5)!!
        assertEquals(listOf(1, 0, 4, 2, 3), order.indices())
        assertEquals(2, order.getNextIndex(4))
        assertEquals(0, order.getPreviousIndex(4))
        assertNull(PlaybackShuffleOrder.restore(listOf(1, 0, 0), 3))
        assertNull(PlaybackShuffleOrder.restore(listOf(1, 0, 3), 3))
        assertNull(PlaybackShuffleOrder.restore(null, 3))
    }

    @Test
    fun repeatAllStartsAtADifferentTrackAndMixesEveryNewRound() {
        var order = PlaybackShuffleOrder.startAt(6, 2, random = Random(7))
        repeat(8) { round ->
            val next = checkNotNull(order.planNextRound(Random(round)))
            assertEquals(order.getLastIndex(), next.atBoundary.getLastIndex())
            assertEquals(order.getPreviousIndex(order.getLastIndex()),
                next.atBoundary.getPreviousIndex(order.getLastIndex()))
            assertEquals(next.next.getFirstIndex(), next.atBoundary.getFirstIndex())
            assertNotEquals(order.getFirstIndex(), next.next.getFirstIndex())
            assertNotEquals(order.getLastIndex(), next.next.getFirstIndex())
            assertEquals((0..5).toSet(), next.next.indices().toSet())
            order = next.next
        }
    }

    private fun PlaybackShuffleOrder.indices(): List<Int> = buildList {
        var index = getFirstIndex()
        repeat(getLength()) {
            assertTrue(index != C.INDEX_UNSET)
            add(index)
            index = getNextIndex(index)
        }
        assertEquals(C.INDEX_UNSET, index)
    }
}
