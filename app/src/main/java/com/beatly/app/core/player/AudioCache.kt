package com.beatly.app.core.player

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.data.local.dao.PlaybackSourceDao
import com.beatly.app.core.data.local.entity.PlaybackSourceEntity
import com.beatly.app.core.data.sync.CloudPlaybackLibrary
import com.beatly.app.core.domain.model.PlaybackSourceRef
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.MusicRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** No source has the song: asking the same loader again would only repeat the whole search. */
class NoAudioException(message: String) : IOException(message)

/** One process-wide cache. Stable song keys survive signed URL expiry and app restarts. */
@androidx.annotation.OptIn(UnstableApi::class)
class AudioCache internal constructor(
    context: Context,
    private val repository: MusicRepository,
    private val playbackSources: PlaybackSourceDao? = null,
    private val cloudLibrary: CloudPlaybackLibrary? = null,
) {
    private val requests = ConcurrentHashMap<String, Track>()
    private val manualTransfers = ConcurrentHashMap.newKeySet<String>()
    private val prefetchWriters = ConcurrentHashMap<String, CacheWriter>()
    private val playbackOverrides = ConcurrentHashMap<String, Track>()
    private val downloadUrls = ConcurrentHashMap<String, String>()
    private val downloadOverrides = ConcurrentHashMap<String, Track>()
    private val sourceCandidates = ConcurrentHashMap<String, PlaybackSourceRef>()
    private val cloudTracks = ConcurrentHashMap.newKeySet<String>()
    val resolvedUrls = ConcurrentHashMap<String, String>()
    val resolvedArtworkUrls = ConcurrentHashMap<String, String>()
    private val cache = SimpleCache(
        File(context.noBackupFilesDir, "listening-audio"),
        LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
        StandaloneDatabaseProvider(context),
    )
    private val http = DefaultHttpDataSource.Factory()
        .setUserAgent(NetworkConstants.USER_AGENT)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000).setReadTimeoutMs(30_000)
        .setDefaultRequestProperties(mapOf("Accept" to "*/*"))
    private val upstream = upstreamFactory(context, playback = true)
    private val prefetchUpstream = upstreamFactory(context, playback = true, trackPlaybackSource = false)
    private val downloadUpstream = upstreamFactory(context, playback = false)

    private fun upstreamFactory(context: Context, playback: Boolean, trackPlaybackSource: Boolean = playback) =
        ResolvingDataSource.Factory(DefaultDataSource.Factory(context, http)) { spec ->
            val track = PlaybackRequest.decode(spec.uri.toString()) ?: spec.key?.let { requests[it] }
            if (track == null) spec else {
                val playable = (if (playback) playbackOverrides[track.id] else downloadOverrides.remove(track.id))
                    ?: runBlocking { if (playback) repository.resolvePlayable(track) else repository.resolveDownload(track) }
                if (playable.localUri.isNullOrBlank() && (playable.audioUrl.isBlank() || playable.previewOnly)) {
                    throw NoAudioException("No se encontró audio completo para ${track.title}")
                }
                val uri = playable.localUri ?: playable.audioUrl
                if (trackPlaybackSource) {
                    resolvedUrls[track.id] = uri
                    val source = playable.resolvedSource
                    if (playable.localUri == null && source != null) sourceCandidates[track.id] = source
                    else sourceCandidates.remove(track.id)
                } else if (!playback) downloadUrls[track.id] = uri
                playable.artworkUrl?.takeIf { it.isNotBlank() }?.let { resolvedArtworkUrls[track.id] = it }
                spec.withUri(uri.toUri())
            }
        }

    fun useForPlayback(track: Track) { playbackOverrides[track.id] = track }

    fun forgetSourceCandidate(trackId: String) { sourceCandidates.remove(trackId) }

    suspend fun confirmSource(trackId: String) {
        val source = sourceCandidates.remove(trackId) ?: return
        playbackSources?.remember(PlaybackSourceEntity(trackId, source.source, source.id, System.currentTimeMillis()))
    }

    fun clearPlaybackOverrides() { playbackOverrides.clear() }
    // Cache is outside resolution: cached bytes never need a network lookup.
    // Playback never waits for the background copy: while that holds a piece, stream from network.
    private val normalPlaybackFactory = cacheFactory(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    val factory: DataSource.Factory = if (cloudLibrary == null) normalPlaybackFactory else DataSource.Factory {
        CloudPlaybackDataSource(normalPlaybackFactory.createDataSource(), http.createDataSource(), cloudLibrary) { id, cloud ->
            if (cloud) cloudTracks.add(id) else cloudTracks.remove(id)
        }
    }

    fun isCloudTrack(trackId: String): Boolean = trackId in cloudTracks

    private val prefetchFactory = cacheFactory(
        CacheDataSource.FLAG_BLOCK_ON_CACHE or CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR,
        prefetchUpstream,
    )
    // An export can read a complete cached file or make its own request. It never waits on a
    // write held by the player, and a partial cache cannot mix bytes from different encodings.
    private val readCache = CacheDataSource.Factory().setCache(cache).setCacheWriteDataSinkFactory(null)

    private fun cacheFactory(flags: Int, upstreamFactory: DataSource.Factory = upstream): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(upstreamFactory)
        .setCacheKeyFactory { spec ->
            val track = PlaybackRequest.decode(spec.uri.toString())
            if (track != null) requests[track.id] = track
            spec.key ?: track?.id ?: spec.uri.toString()
        }
        .setFlags(flags)

    suspend fun refresh(track: Track): Boolean {
        val previous = downloadUrls[track.id]
        val playable = repository.resolveDownload(track, forceRefresh = true, excludedAudioUrls = previous?.let(::setOf).orEmpty())
        if (playable.audioUrl.isBlank() && playable.localUri.isNullOrBlank()) return false
        downloadOverrides[track.id] = playable
        return true
    }

    /** True when every byte of the song is already stored, so it plays with no network at all. */
    fun isCached(trackId: String): Boolean {
        val length = androidx.media3.datasource.cache.ContentMetadata
            .getContentLength(cache.getContentMetadata(trackId))
        return length > 0 && cache.isCached(trackId, 0, length)
    }

    suspend fun storageBytes(): Long = withContext(Dispatchers.IO) { cache.cacheSpace }

    suspend fun clearUnused(playingId: String?) = withContext(Dispatchers.IO) {
        for (key in cache.keys) {
            if (key != playingId && key !in manualTransfers && !prefetchWriters.containsKey(key)) cache.removeResource(key)
        }
    }

    suspend fun invalidate(trackId: String) = withContext(Dispatchers.IO) { cache.removeResource(trackId) }

    suspend fun prefetch(track: Track) = runInterruptible(Dispatchers.IO) {
        val writer = CacheWriter(prefetchFactory.createDataSource(), sourceSpec(track), null, null)
        if (track.id in manualTransfers || prefetchWriters.putIfAbsent(track.id, writer) != null) return@runInterruptible
        try {
            if (track.id !in manualTransfers) writer.cache()
        } finally {
            prefetchWriters.remove(track.id, writer)
        }
    }

    suspend fun save(
        track: Track,
        destination: File,
        skipCache: Boolean = false,
        onlyCached: Boolean = false,
        progress: (Float?) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        destination.parentFile?.mkdirs()
        val temp = File(destination.parentFile, "${destination.name}.part")
        manualTransfers.add(track.id)
        prefetchWriters[track.id]?.cancel()
        try {
            var copiedCache = false
            if (!skipCache && isCached(track.id)) {
                try {
                    copy(readCache.createDataSource(), sourceSpec(track), temp, progress)
                    copiedCache = true
                } catch (_: IOException) {
                    currentCoroutineContext().ensureActive()
                }
            }
            if (!copiedCache) {
                if (onlyCached) throw IOException("El audio completo ya no está en caché")
                copy(downloadUpstream.createDataSource(), sourceSpec(track), temp, progress)
            }
            currentCoroutineContext().ensureActive()
            if (!temp.renameTo(destination)) {
                temp.copyTo(destination, overwrite = true)
                temp.delete()
            }
        } finally {
            temp.delete()
            manualTransfers.remove(track.id)
        }
    }

    private fun sourceSpec(track: Track): DataSpec =
        DataSpec.Builder().setUri(PlaybackRequest.encode(track)).setKey(track.id).build()

    private suspend fun copy(
        source: DataSource,
        spec: DataSpec,
        target: File,
        progress: (Float?) -> Unit,
    ) {
        var reading = source
        try {
            progress(null)
            val total = reading.open(spec)
            val uri = reading.uri?.takeIf { it.scheme == "https" || it.scheme == "http" }
            var validator = reading.header("ETag")?.takeIf { it.length >= 2 && it.first() == '"' && it.last() == '"' }
            var written = 0L
            target.outputStream().buffered().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (total <= 0 || written < total) {
                    currentCoroutineContext().ensureActive()
                    val count = try {
                        reading.read(buffer, 0, buffer.size)
                    } catch (error: IOException) {
                        if (uri == null || validator == null || written !in 1 until total) throw error
                        -1
                    }
                    if (count >= 0) {
                        output.write(buffer, 0, count)
                        written += count
                        if (total > 0) progress((written.toFloat() / total).coerceIn(0f, 1f))
                        continue
                    }
                    val originalEtag = validator
                    if (uri == null || originalEtag == null || written !in 1 until total) break
                    validator = null
                    reading.close()
                    reading = http.createDataSource()
                    reading.open(
                        DataSpec.Builder().setUri(uri).setPosition(written).setLength(total - written)
                            .setHttpRequestHeaders(mapOf("If-Range" to originalEtag)).build()
                    )
                    if (reading.header("ETag") != originalEtag ||
                        reading.header("Content-Range") != "bytes $written-${total - 1}/$total"
                    ) throw IOException("La fuente cambió durante la descarga")
                }
            }
            if (written == 0L || (total > 0 && written != total)) throw IOException("Descarga de audio incompleta")
        } finally {
            reading.close()
        }
    }

    private fun DataSource.header(name: String): String? =
        responseHeaders.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    private companion object {
        const val MAX_CACHE_BYTES = 192L * 1024 * 1024
    }
}
