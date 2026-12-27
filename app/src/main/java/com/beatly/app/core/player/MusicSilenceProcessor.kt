package com.beatly.app.core.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Retain just the unresolved quiet suffix, never an entire track. When sound returns
 * the suffix is emitted verbatim. Only a confirmed track boundary may discard it.
 */
@UnstableApi
internal class MusicSilenceProcessor : BaseAudioProcessor() {
    private var enabled = false
    private var nextStartUs: Long? = null
    var endOfTrack = false
    var skippedFrames = 0L
        private set

    private var leading = false
    private var trimmedIntro = false
    private var minimum = 0
    private var padding = 0
    private var frame = 0
    private var ring = ByteArray(0)
    private var head = 0
    private var size = 0

    fun setEnabled(value: Boolean) { enabled = value }
    override fun isActive() = enabled && super.isActive()

    fun startStream(positionUs: Long) { nextStartUs = positionUs }

    fun cancelStream() {
        nextStartUs = null
        endOfTrack = false
        leading = false
        trimmedIntro = false
        head = 0
        size = 0
    }

    override fun onConfigure(input: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (input.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(input)
        return input
    }

    override fun onFlush(metadata: AudioProcessor.StreamMetadata) {
        // A stream offset may already have arrived while the sink drained its previous format.
        val pending = nextStartUs
        cancelStream()
        nextStartUs = pending
        skippedFrames = 0
        if (!isActive) return
        frame = inputAudioFormat.bytesPerFrame
        val rate = inputAudioFormat.sampleRate
        minimum = (rate * 180 / 1000) * frame
        padding = (rate * 40 / 1000) * frame
        // Bound both memory and look-ahead, even on a completely silent recording.
        val capacity = minOf(rate * 8, 2_097_152 / frame) * frame
        if (ring.size != capacity) ring = ByteArray(capacity)
    }

    override fun onReset() {
        cancelStream()
        ring = ByteArray(0)
        enabled = false
    }

    private fun quiet(input: ByteBuffer, at: Int, threshold: Int): Boolean {
        var i = at
        while (i < at + frame) {
            if (abs(input.getShort(i).toInt()) > threshold) return false
            i += 2
        }
        return true
    }

    private fun emit(output: ByteBuffer, count: Int) {
        val first = minOf(count, ring.size - head)
        output.put(ring, head, first)
        if (first < count) output.put(ring, 0, count - first)
        head = (head + count) % ring.size
        size -= count
    }

    private fun drop(count: Int) {
        head = (head + count) % ring.size
        size -= count
        skippedFrames += count / frame
    }

    private fun finish(output: ByteBuffer) {
        if (endOfTrack && size >= minimum) {
            emit(output, padding)
            drop(size)
        } else {
            emit(output, size)
        }
        endOfTrack = false
    }

    override fun queueInput(input: ByteBuffer) {
        if (!input.hasRemaining()) return
        val needed = size + input.remaining()
        val output = replaceOutputBuffer(Integer.highestOneBit(needed) * 2)
        nextStartUs?.let {
            finish(output)
            leading = it in -100_000L..50_000L
            trimmedIntro = false
            nextStartUs = null
        }
        val limit = input.limit()
        // Bulk copy from the first to last audible frame, including all pauses in between.
        var first = input.position()
        while (first < limit && quiet(input, first, if (leading) 328 else 100)) first += frame
        if (first < limit) {
            hold(input, first, output)
            emit(output, size)
            leading = false
            var last = limit
            while (last > first + frame && quiet(input, last - frame, 100)) last -= frame
            input.limit(last)
            output.put(input)
            input.limit(limit)
        }
        hold(input, limit, output)
        output.flip()
    }

    private fun hold(input: ByteBuffer, limit: Int, output: ByteBuffer) {
        while (input.position() < limit) {
            val tail = (head + size) % ring.size
            val count = minOf(limit - input.position(), ring.size - tail)
            if (size + count > ring.size) emit(output, size + count - ring.size)
            input.get(ring, tail, count)
            size += count
            if (leading && (trimmedIntro || size >= minimum)) {
                trimmedIntro = true
                drop(size - padding)
            }
        }
    }

    override fun onQueueEndOfStream() {
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        finish(output)
        output.flip()
    }
}
