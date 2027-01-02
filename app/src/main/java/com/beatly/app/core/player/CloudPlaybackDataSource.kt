package com.beatly.app.core.player

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.beatly.app.core.data.sync.CloudAudioUnavailable
import com.beatly.app.core.data.sync.CloudPlaybackLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.IOException

/** Private cloud audio is streamed separately from the cache used by the other playback sources. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class CloudPlaybackDataSource(
    private val normal: DataSource,
    private val privateStream: DataSource,
    private val library: CloudPlaybackLibrary,
    private val onSelected: (String, Boolean) -> Unit,
) : DataSource {
    private var active: DataSource? = null

    override fun addTransferListener(listener: TransferListener) {
        normal.addTransferListener(listener)
        privateStream.addTransferListener(listener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val track = PlaybackRequest.decode(dataSpec.uri.toString())
        val userId = library.signedInUser()
        val url = if (track != null && userId != null && track.localUri.isNullOrBlank()) {
            lookup(userId, track.id)
        } else null
        if (url == null || track == null || userId == null) {
            track?.let { onSelected(it.id, false) }
            active = normal
            return normal.open(dataSpec)
        }

        onSelected(track.id, true)
        active = privateStream
        return try {
            privateStream.open(dataSpec.withUri(url.toUri()))
        } catch (firstFailure: IOException) {
            privateStream.close()
            library.forgetLink(userId, track.id)
            val renewed = lookup(userId, track.id)
                ?: throw CloudAudioUnavailable("Ya no se encontró el archivo en la nube", firstFailure)
            try {
                privateStream.open(dataSpec.withUri(renewed.toUri()))
            } catch (finalFailure: IOException) {
                library.forgetLink(userId, track.id)
                throw CloudAudioUnavailable("No se pudo reproducir el archivo en la nube", finalFailure)
            }
        }
    }

    private fun lookup(userId: String, trackId: String): String? = runBlocking {
        val url = try {
            library.playbackUrl(userId, trackId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (unavailable: CloudAudioUnavailable) {
            library.forgetLink(userId, trackId)
            try {
                library.playbackUrl(userId, trackId) ?: throw unavailable
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw CloudAudioUnavailable("No se pudo renovar el enlace de tu biblioteca", error)
            }
        } catch (_: Exception) {
            null
        }
        url.takeIf { library.signedInUser() == userId }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = try {
        checkNotNull(active).read(buffer, offset, length)
    } catch (error: IOException) {
        if (active === privateStream) throw CloudAudioUnavailable("Se interrumpió el audio en la nube", error)
        throw error
    }

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders.orEmpty()

    override fun close() {
        val source = active
        active = null
        source?.close()
    }
}
