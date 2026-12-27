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
    private fun process(rate: Int, channels: Int, samples: ShortArray): List<Short> {
        val processor = MusicSilenceProcessor()
        processor.setEnabled(true)
        processor.configure(AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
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

    @Test fun cutsExtendedDigitalSilenceBetweenNotes() {
        val music = ShortArray(44_100) { 1500 }
        val output = process(44_100, 1, music + ShortArray(44_100 * 4) + music)
        assertEquals(88_200, output.count { it.toInt() == 1500 })
        assertTrue(output.size <= 88_200 + 8_820)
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
}
