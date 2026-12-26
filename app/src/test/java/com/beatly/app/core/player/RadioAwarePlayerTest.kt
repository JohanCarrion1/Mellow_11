package com.beatly.app.core.player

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

    private fun player(
        calls: MutableList<String>,
        repeatMode: Int = Player.REPEAT_MODE_OFF,
        hasNext: Boolean = false,
    ): Player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
        when (method.name) {
            "addListener" -> null
            "getMediaItemCount" -> 4
            "getCurrentMediaItemIndex" -> 1
            "getShuffleModeEnabled" -> true
            "getRepeatMode" -> repeatMode
            "getPlaybackState" -> Player.STATE_READY
            "hasNextMediaItem" -> hasNext
            "hasPreviousMediaItem" -> false
            "seekTo", "seekToNextMediaItem", "seekToPreviousMediaItem", "play", "prepare" -> {
                calls.add(method.name)
                null
            }
            else -> error("Unexpected Player method: ${method.name}")
        }
    } as Player
}
