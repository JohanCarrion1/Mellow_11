package com.beatly.app.core.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class MusicSilenceTest {
    private fun process(rate: Int, channels: Int, samples: ShortArray, startUs: Long = 0, end: Boolean = true): List<Short> {
        val processor = MusicSilenceProcessor()
        processor.setEnabled(true)
        processor.configure(AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        processor.startStream(startUs)
        val output = ArrayList<Short>()
        fun drain() {
            val buffer = processor.output.order(ByteOrder.nativeOrder())
            while (buffer.hasRemaining()) output.add(buffer.short)
        }
        val input = ByteBuffer.allocateDirect(1024 * channels * 2).order(ByteOrder.nativeOrder())
        var offset = 0
        while (offset < samples.size) {
            input.clear()
            while (input.hasRemaining() && offset < samples.size) input.putShort(samples[offset++])
            input.flip()
            while (input.hasRemaining()) {
                processor.queueInput(input)
                drain()
            }
        }
        processor.endOfTrack = end
        processor.queueEndOfStream()
        drain()
        assertEquals(samples.size.toLong(), output.size + processor.skippedFrames * channels)
        return output
    }

    @Test fun longQuietIntroKeepsFirstNoteAndBothChannels() {
        val rate = 48_000
        val intro = ShortArray(rate * 2 * 6) { if (it % 2 == 0) 35 else -60 }
        val music = ShortArray(rate * 2) { if (it % 2 == 0) 0 else 600 }
        val output = process(rate, 2, intro + music)
        assertTrue(output.size - music.size <= rate * 2 / 5)
        assertEquals(music.toList(), output.takeLast(music.size))
    }

    @Test fun preservesSoftMusicAndShortPauses() {
        val music = ShortArray(44_100) { if (it % 2 == 0) 500 else -500 }
        val input = music + ShortArray(4_410) + music
        org.junit.Assert.assertArrayEquals(input, process(44_100, 1, input).toShortArray())
        val stereo = music + ShortArray(14_112) + music
        org.junit.Assert.assertArrayEquals(stereo, process(44_100, 2, stereo).toShortArray())
    }

    @Test fun trimsBothEdgesButPreservesLongGapsAndQuietPassagesExactly() {
        val rate = 44_100
        val music = ShortArray(rate) { 1500 }
        val quiet = ShortArray(rate * 4) { if (it % 2 == 0) 27 else -50 }
        val middle = music + quiet + music + ShortArray(rate * 11) + music
        val silence = ShortArray(rate * 3)
        val margin = ShortArray(rate * 40 / 1000)
        val result = process(rate, 1, silence + middle + silence)
        org.junit.Assert.assertArrayEquals(margin + middle + margin, result.toShortArray())
    }

    @Test fun doesNotCutWhenSeekingIntoSilenceOrDrainingForSpeedChange() {
        val gap = ShortArray(96_000)
        val track = gap + ShortArray(20_000) { 800 } + gap
        val result = process(48_000, 2, track, startUs = 32_000_000, end = false)
        org.junit.Assert.assertArrayEquals(track, result.toShortArray())
    }

    @Test fun evenOneAudibleFrameAfterQuietPreventsTailTrim() {
        val input = shortArrayOf(600, -500) + ShortArray(96_000) + shortArrayOf(0, 900)
        org.junit.Assert.assertArrayEquals(input, process(48_000, 2, input).toShortArray())
    }

    @Test fun togglingSkipperAndChangingChannelCountResetsTiming() {
        val processor = MusicSilenceProcessor()
        val chain = MusicProcessorChain(processor)
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(!processor.isActive)
        chain.applySkipSilenceEnabled(true)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(processor.isActive)
        processor.startStream(0)
        val silent = ByteBuffer.allocateDirect(48_000 * 4)
        while (silent.hasRemaining()) {
            processor.queueInput(silent)
            processor.output
        }
        processor.queueEndOfStream()
        processor.output
        assertTrue(chain.skippedOutputFrameCount >= 38_400L)
        processor.configure(AudioProcessor.AudioFormat(44_100, 1, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertEquals(0L, chain.skippedOutputFrameCount)
        chain.applySkipSilenceEnabled(false)
        assertTrue(!processor.isActive)
    }

    @Test fun consecutiveTracksTrimOnlyTheirSharedBoundary() {
        val processor = MusicSilenceProcessor()
        processor.setEnabled(true)
        processor.configure(AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        processor.startStream(0)
        fun send(samples: ShortArray): ShortArray {
            val buffer = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
            samples.forEach { buffer.putShort(it) }
            buffer.flip()
            processor.queueInput(buffer)
            val result = processor.output.order(ByteOrder.nativeOrder())
            return ShortArray(result.remaining() / 2) { result.short }
        }
        val pause = ShortArray(48_000)
        org.junit.Assert.assertArrayEquals(shortArrayOf(900), send(shortArrayOf(900) + pause))
        processor.endOfTrack = true
        processor.startStream(0)
        val second = shortArrayOf(700) + pause + shortArrayOf(800)
        org.junit.Assert.assertArrayEquals(ShortArray(3840) + second, send(pause + second))
        assertEquals(96_000L - 3840, processor.skippedFrames)
    }
}
