package com.beatly.app.core.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.lang.reflect.Proxy

@androidx.annotation.OptIn(UnstableApi::class)
class RadioAwarePlayerTest {
    @Test
    fun nextAtTheEndOfShuffleDoesNotJumpToTheNextPhysicalRow() {
        val delegateCalls = mutableListOf<String>()
        val wrapped = RadioAwarePlayer(player(delegateCalls), {}) { null }

        assertFalse(wrapped.hasNextMediaItem())
        wrapped.seekToNextMediaItem()

        assertEquals(emptyList<String>(), delegateCalls)
    }

    @Test
    fun previousAtTheStartOfShuffleDoesNotJumpToThePreviousPhysicalRow() {
        val delegateCalls = mutableListOf<String>()
        val wrapped = RadioAwarePlayer(player(delegateCalls), {}) { null }

        assertFalse(wrapped.hasPreviousMediaItem())
        wrapped.seekToPreviousMediaItem()

        assertEquals(emptyList<String>(), delegateCalls)
    }

    @Test
    fun repeatAllUsesTheActualNextItemProvidedByMedia3() {
        val delegateCalls = mutableListOf<String>()
        val delegate = player(delegateCalls, repeatMode = Player.REPEAT_MODE_ALL, hasNext = true)
        val wrapped = RadioAwarePlayer(delegate, {}) { null }

        wrapped.seekToNextMediaItem()

        assertEquals(listOf("seekToNextMediaItem", "play"), delegateCalls)
    }

    @Test
    fun selectingTheLastSongOfTheOldShuffleStartsANewFullRound() {
        val calls = mutableListOf<String>()
        val items = List(4) { MediaItem.Builder().setMediaId("song-$it").build() }
        var order = PlaybackShuffleOrder.EMPTY
        val wrapped = RadioAwarePlayer(player(calls), { order = it }) { null }

        order = checkNotNull(PlaybackShuffleOrder.restore(listOf(2, 3, 0, 1), items.size))
        assertEquals(C.INDEX_UNSET, order.getNextIndex(1))
        wrapped.setMediaItems(items, 1, 0L)

        assertEquals(listOf("setMediaItems:1:0"), calls)
        assertEquals(1, order.getFirstIndex())
        val round = generateSequence(order.getFirstIndex()) { index ->
            order.getNextIndex(index).takeIf { it != C.INDEX_UNSET }
        }.take(items.size + 1).toList()
        assertEquals(items.indices.toSet(), round.toSet())
        assertEquals(items.size, round.size)
    }

    private fun player(
        calls: MutableList<String>,
        repeatMode: Int = Player.REPEAT_MODE_OFF,
        hasNext: Boolean = false,
    ): Player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "addListener" -> null
            "getMediaItemCount" -> 4
            "getCurrentMediaItemIndex" -> 1
            "getShuffleModeEnabled" -> true
            "getRepeatMode" -> repeatMode
            "getPlaybackState" -> Player.STATE_READY
            "hasNextMediaItem" -> hasNext
            "hasPreviousMediaItem" -> false
            "setMediaItems" -> {
                calls.add("setMediaItems:${args[1]}:${args[2]}")
                null
            }
            "seekTo", "seekToNextMediaItem", "seekToPreviousMediaItem", "play", "prepare" -> {
                calls.add(method.name)
                null
            }
            else -> error("Unexpected Player method: ${method.name}")
        }
    } as Player
}
