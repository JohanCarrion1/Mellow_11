package com.beatly.app.core.data.sync

import android.content.ContentResolver
import android.net.Uri
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.domain.model.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.IOException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal class CloudPlaybackLibrary(
    baseUrl: String,
    private val auth: SupabaseAuth,
    private val api: SupabaseLibraryClient,
) {
    private val base = baseUrl.trim().trimEnd('/').toHttpUrl()
    private val storage = base.newBuilder().addPathSegments("storage/v1").build()
    private val links = ConcurrentHashMap<Pair<String, String>, SavedLink>()

    private data class SavedLink(val uri: String?, val expiresAt: Long)

    fun signedInUser(): String? = auth.activeUser.value

    suspend fun recordStarted(userId: String, track: Track) {
        upsert(userId, "mellow_played_tracks", buildJsonObject {
            put("user_id", userId)
            put("track_id", track.id)
            put("title", track.title.take(512))
            put("artist", track.displayArtist.take(512))
            put("played_at", Instant.now().toString())
        }.toString())
    }

    suspend fun clearHistory() {
        val userId = signedInUser() ?: return
        api.send(userId, timeoutMs = 8_000) {
            Request.Builder().url(table("mellow_played_tracks").addQueryParameter("user_id", "eq.$userId").build()).delete()
        }
    }

    suspend fun upload(userId: String, trackId: String, resolver: ContentResolver, uri: Uri) {
        require(uri.scheme == "content")
        val mime = resolver.getType(uri)?.substringBefore(';')
            ?.takeIf { it.startsWith("audio/") }?.toMediaType()
            ?: throw IOException("Elige un archivo de audio compatible")
        saveUpload(userId, trackId, documentBody(resolver, uri, mime))
    }

    internal suspend fun saveUpload(userId: String, trackId: String, body: RequestBody) {
        val objectId = UUID.randomUUID().toString()
        api.send(userId, timeoutMs = 120_000) {
            Request.Builder().url(objectUrl(userId, objectId)).post(body)
        }
        upsert(userId, "mellow_audio_library", buildJsonObject {
            put("user_id", userId)
            put("track_id", trackId)
            put("object_path", "$userId/$objectId")
        }.toString())
        links.remove(userId to trackId)
    }

    suspend fun playbackUrl(userId: String, trackId: String): String? {
        val key = userId to trackId
        val now = System.currentTimeMillis()
        links[key]?.takeIf { it.expiresAt > now }?.let { return it.uri }
        if (links.size >= 96) links.clear()
        val response = api.send(userId, timeoutMs = 2_500) {
            Request.Builder().url(table("mellow_audio_library")
                .addQueryParameter("user_id", "eq.$userId")
                .addQueryParameter("track_id", "eq.$trackId")
                .addQueryParameter("select", "object_path")
                .addQueryParameter("limit", "1").build()).header("Cache-Control", "no-store").get()
        }
        val row = (Json.parseToJsonElement(response) as JsonArray).firstOrNull()
        if (row == null) {
            links[key] = SavedLink(null, now + 20_000L)
            return null
        }
        val path = row.jsonObject["object_path"]?.jsonPrimitive?.contentOrNull
            ?: throw CloudAudioUnavailable("Referencia de audio incompleta")
        val objectId = path.substringAfter('/', "")
        if (path != "$userId/$objectId" || !UUID_TEXT.matches(objectId)) {
            throw CloudAudioUnavailable("Referencia de audio inválida")
        }
        val url = try {
            val signedResponse = api.send(userId, timeoutMs = 4_000) {
                Request.Builder().url(objectUrl(userId, objectId, sign = true))
                    .post("""{"expiresIn":900}""".toRequestBody(JSON))
            }
            val tokenUrl = Json.parseToJsonElement(signedResponse).jsonObject["signedURL"]?.jsonPrimitive?.contentOrNull
            validatedSignedUrl(tokenUrl, userId, objectId)
                ?: throw IOException("Supabase no devolvió un enlace válido")
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw CloudAudioUnavailable("No se pudo abrir el archivo de tu biblioteca", error)
        }
        links[key] = SavedLink(url, now + 720_000L)
        return url
    }

    fun forgetLink(userId: String, trackId: String) { links.remove(userId to trackId) }

    private fun validatedSignedUrl(raw: String?, userId: String, objectId: String): String? {
        val value = raw ?: return null
        val url = if (value.startsWith("/object/sign/")) "$storage$value".toHttpUrlOrNull()
        else base.resolve(value)
        val expected = objectUrl(userId, objectId, sign = true)
        return url?.takeIf {
            it.scheme == expected.scheme && it.host == expected.host && it.port == expected.port &&
                it.pathSegments == expected.pathSegments && it.queryParameter("token").orEmpty().isNotBlank()
        }?.toString()
    }

    private fun table(name: String): HttpUrl.Builder = base.newBuilder().addPathSegments("rest/v1").addPathSegment(name)

    private fun objectUrl(userId: String, objectId: String, sign: Boolean = false): HttpUrl = storage.newBuilder()
        .addPathSegment("object").apply { if (sign) addPathSegment("sign") }
        .addPathSegment("mellow-audio").addPathSegment(userId).addPathSegment(objectId).build()

    private suspend fun upsert(userId: String, name: String, payload: String) {
        api.send(userId, timeoutMs = 8_000) {
            Request.Builder().url(table(name).addQueryParameter("on_conflict", "user_id,track_id").build())
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(payload.toRequestBody(JSON))
        }
    }

    private fun documentBody(resolver: ContentResolver, uri: Uri, mime: MediaType): RequestBody = object : RequestBody() {
        override fun contentType() = mime
        override fun writeTo(sink: BufferedSink) {
            val file = resolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el archivo")
            file.use { input ->
                val buffer = ByteArray(64 * 1024)
                var bytes = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    bytes += count
                    if (bytes > MAX_AUDIO_BYTES) throw IOException("El archivo supera 40 MB")
                    sink.write(buffer, 0, count)
                }
                if (bytes == 0L) throw IOException("El archivo está vacío")
            }
        }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        val UUID_TEXT = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
        const val MAX_AUDIO_BYTES = 40L * 1024 * 1024
    }
}

internal class CloudAudioUnavailable(message: String, cause: Throwable? = null) : IOException(message, cause)
