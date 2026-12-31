package com.beatly.app.core.player

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlin.random.Random

/** One traversal of the queue. New entries go after the current cycle's queued entries. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PlaybackShuffleOrder private constructor(private val order: List<Int>) : ShuffleOrder {
    private val positions = IntArray(order.size).also { positions ->
        order.forEachIndexed { position, index -> positions[index] = position }
    }

    override fun getLength() = order.size
    override fun getFirstIndex() = order.firstOrNull() ?: C.INDEX_UNSET
    override fun getLastIndex() = order.lastOrNull() ?: C.INDEX_UNSET
    override fun getNextIndex(index: Int) = neighbor(index, 1)
    override fun getPreviousIndex(index: Int) = neighbor(index, -1)

    private fun neighbor(index: Int, offset: Int): Int =
        positions.getOrNull(index)?.let { order.getOrNull(it + offset) } ?: C.INDEX_UNSET

    override fun cloneAndSet(mediaItemCount: Int, startIndex: Int): PlaybackShuffleOrder =
        startAt(mediaItemCount, startIndex.takeIf { it in 0 until mediaItemCount } ?: 0)

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): PlaybackShuffleOrder =
        PlaybackShuffleOrder(order.map { if (it >= insertionIndex) it + insertionCount else it } +
            (insertionIndex until insertionIndex + insertionCount))

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): PlaybackShuffleOrder =
        PlaybackShuffleOrder(order.filterNot { it in indexFrom until indexToExclusive }
            .map { if (it >= indexToExclusive) it - (indexToExclusive - indexFrom) else it })

    override fun cloneAndMove(fromIndex: Int, toIndex: Int, newIndex: Int): PlaybackShuffleOrder {
        val moved = toIndex - fromIndex
        return PlaybackShuffleOrder(order.map { index ->
            if (index in fromIndex until toIndex) {
                newIndex + index - fromIndex
            } else {
                val remaining = if (index >= toIndex) index - moved else index
                if (remaining >= newIndex) remaining + moved else remaining
            }
        })
    }

    override fun cloneAndClear(): PlaybackShuffleOrder = EMPTY

    /** An explicit "play next" is different from an automatic append to the queue. */
    fun moveAfter(current: Int, inserted: IntRange): PlaybackShuffleOrder {
        val updated = order.filterNot { it in inserted }.toMutableList()
        updated.addAll(updated.indexOf(current) + 1, inserted.toList())
        return PlaybackShuffleOrder(updated)
    }

    /**
     * ExoPlayer wraps to the first window. Stage the next round's first track while the last
     * track of this round finishes, then install the new traversal when that track starts.
     */
    fun planNextRound(random: Random = Random.Default): NextRound? {
        if (order.size < 3) return null
        val candidates = order.drop(1).dropLast(if (order.size > 3) 2 else 1)
        val first = candidates.random(random)
        return NextRound(
            atBoundary = PlaybackShuffleOrder(listOf(first) + order.filterNot { it == first }),
            next = startAt(order.size, first, random = random),
        )
    }

    data class NextRound(val atBoundary: PlaybackShuffleOrder, val next: PlaybackShuffleOrder)

    fun matches(indices: List<Int>): Boolean = order == indices

    companion object {
        val EMPTY = PlaybackShuffleOrder(emptyList())

        fun restore(order: List<Int>?, count: Int): PlaybackShuffleOrder? =
            order?.takeIf { it.size == count && it.all { index -> index in 0 until count } && it.toSet().size == count }
                ?.let(::PlaybackShuffleOrder)

        fun startAt(count: Int, current: Int, visited: List<Int> = emptyList(), random: Random = Random.Default): PlaybackShuffleOrder {
            if (count == 0) return EMPTY
            val selected = current.coerceIn(0, count - 1)
            val prefix = visited.filter { it in 0 until count && it != selected }.distinct()
            val remaining = (0 until count).toMutableSet().apply {
                removeAll(prefix)
                remove(selected)
            }
            return PlaybackShuffleOrder(prefix + selected + remaining.shuffled(random))
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun Timeline.shuffledMediaIndices(): List<Int> = buildList(windowCount) {
    var index = getFirstWindowIndex(true)
    repeat(windowCount) {
        if (index == C.INDEX_UNSET) return@buildList
        add(index)
        index = getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }
}

internal const val SHUFFLE_ORDER_EXTRA = "com.beatly.app.RESTORED_SHUFFLE_ORDER"
