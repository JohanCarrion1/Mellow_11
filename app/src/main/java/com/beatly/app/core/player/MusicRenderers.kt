package com.beatly.app.core.player

import android.content.Context
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import java.nio.ByteBuffer

@UnstableApi
internal class MusicSilenceProcessor : AudioProcessor {
    private var enabled = false
    private var current: SilenceSkippingAudioProcessor? = null
    private var pending: SilenceSkippingAudioProcessor? = null
    val skippedFrames: Long get() = current?.skippedFrames ?: 0L

    fun setEnabled(value: Boolean) {
        enabled = value
        current?.setEnabled(value)
        pending?.setEnabled(value)
    }

    override fun configure(input: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Media3 1.9.3 sizes its minimum silence byte array with a frame count.
        // Only the minimum needs conversion. The retention cap already uses frames.
        val minimum = 180_000L * input.bytesPerFrame
        val processor = SilenceSkippingAudioProcessor(minimum, 0f, 200_000L, 10, 328)
        processor.setEnabled(enabled)
        val result = processor.configure(input)
        pending = processor
        return result
    }

    override fun isActive() = enabled
    override fun queueInput(input: ByteBuffer) = checkNotNull(current).queueInput(input)
    override fun queueEndOfStream() { current?.queueEndOfStream() }
    override fun getOutput(): ByteBuffer = current?.output ?: AudioProcessor.EMPTY_BUFFER
    override fun isEnded() = current?.isEnded ?: true

    override fun flush(metadata: AudioProcessor.StreamMetadata) {
        // Keep draining the previous format until the sink commits the new one.
        current = pending ?: current
        pending = null
        current?.flush(metadata)
    }

    override fun flush() = flush(AudioProcessor.StreamMetadata.DEFAULT)

    override fun reset() {
        current?.reset()
        pending?.reset()
        current = null
        pending = null
        enabled = false
    }
}

@UnstableApi
internal class MusicProcessorChain(
    private val silence: MusicSilenceProcessor = MusicSilenceProcessor(),
) : DefaultAudioSink.DefaultAudioProcessorChain(silence) {
    // Leave the built-in second skipper disabled and keep Sonic's speed mapping.
    override fun applySkipSilenceEnabled(enabled: Boolean): Boolean {
        silence.setEnabled(enabled)
        return enabled
    }

    override fun getSkippedOutputFrameCount() = silence.skippedFrames
}

@UnstableApi
internal class MusicRenderers(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(false)
        .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
        .setAudioProcessorChain(MusicProcessorChain())
        .build()
}
