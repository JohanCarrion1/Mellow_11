package com.beatly.app.core.player

import android.content.Context
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

@UnstableApi
internal class MusicProcessorChain(
    private val silence: MusicSilenceProcessor = MusicSilenceProcessor(),
) : DefaultAudioSink.DefaultAudioProcessorChain(silence) {
    // Keep the built-in whole-song skipper disabled and retain Sonic's speed mapping.
    override fun applySkipSilenceEnabled(enabled: Boolean): Boolean {
        silence.setEnabled(enabled)
        return enabled
    }

    override fun getSkippedOutputFrameCount() = silence.skippedFrames
}

/** A processor drain alone can mean a speed/format change, not the end of a song. */
@UnstableApi
internal class EdgeAudioSink(sink: AudioSink, private val silence: MusicSilenceProcessor) :
    ForwardingAudioSink(sink) {
    private var offsetUs = 0L
    private var firstBuffer = true

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        if (outputStreamOffsetUs != offsetUs) {
            if (!firstBuffer) silence.endOfTrack = true
            firstBuffer = true
            offsetUs = outputStreamOffsetUs
        }
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (firstBuffer && buffer.hasRemaining()) {
            silence.startStream(presentationTimeUs - offsetUs)
            firstBuffer = false
        }
        val consumed = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (consumed && !silence.isActive) silence.cancelStream()
        return consumed
    }

    override fun playToEndOfStream() {
        silence.endOfTrack = true
        super.playToEndOfStream()
    }

    override fun flush() {
        super.flush()
        firstBuffer = true
        silence.cancelStream()
    }
}

@UnstableApi
internal class MusicRenderers(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink {
        val silence = MusicSilenceProcessor()
        val sink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(false)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessorChain(MusicProcessorChain(silence))
            .build()
        return EdgeAudioSink(sink, silence)
    }
}
