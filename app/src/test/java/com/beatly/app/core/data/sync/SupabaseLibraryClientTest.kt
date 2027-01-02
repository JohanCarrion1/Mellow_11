package com.beatly.app.core.data.sync

import com.beatly.app.core.data.auth.MemoryTokenStore
import com.beatly.app.core.data.auth.SessionTokens
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.data.auth.VerifierStore
import com.beatly.app.core.domain.session.SessionManager
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class SupabaseLibraryClientTest {
    @Test fun upsertUsesTheSignedInOwnerAndConfirmsThePlaylistAndLike() = testClient { server, client ->
        server.enqueue(MockResponse().setStatus("HTTP/1.1 201 Created").setBody("""[{"created_at":42}]"""))
        server.enqueue(MockResponse().setStatus("HTTP/1.1 201 Created").setBody("""[{"track_id":"song"}]"""))
        client.upsertPlaylists("owner", listOf(CloudPlaylist(userId = "wrong", createdAt = 42, name = "Cumbia")))
        client.upsertLikes("owner", listOf(CloudLike(trackId = "song",
            track = CloudTrack("song", "Tema", "Artista", source = "AUDIUS"), likedAt = 42)))

        val playlist = server.takeRequest()
        assertEquals("Bearer access", playlist.getHeader("Authorization"))
        assertEquals("user_id,created_at", playlist.requestUrl?.queryParameter("on_conflict"))
        assertEquals("resolution=merge-duplicates,return=representation", playlist.getHeader("Prefer"))
        val payload = Json.parseToJsonElement(playlist.body.readUtf8()).jsonArray.single().jsonObject
        assertEquals("owner", payload.getValue("user_id").jsonPrimitive.content)
        assertEquals("Cumbia", payload.getValue("name").jsonPrimitive.content)
        val like = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonArray.single().jsonObject
        assertEquals("owner", like.getValue("user_id").jsonPrimitive.content)
    }

    @Test fun readsUntilTheEndEvenWhenTheServerUsesASmallerPageSize() = testClient { server, client ->
        server.enqueue(MockResponse().setBody("""[{"created_at":21,"name":"Una"}]"""))
        server.enqueue(MockResponse().setBody("""[{"created_at":22,"name":"Dos"}]"""))
        server.enqueue(MockResponse().setBody("[]"))
        assertEquals(listOf("Una", "Dos"), client.playlists("owner").map { it.name })
        for (offset in 0..2) {
            val url = server.takeRequest().requestUrl!!
            assertEquals("eq.owner", url.queryParameter("user_id"))
            assertEquals(offset.toString(), url.queryParameter("offset"))
            assertEquals("created_at.asc", url.queryParameter("order"))
        }
    }

    @Test fun anUnacknowledgedWriteRemainsAnError() = testClient { server, client ->
        server.enqueue(MockResponse().setBody("[]"))
        val result = runCatching {
            client.upsertPlaylists("owner", listOf(CloudPlaylist(createdAt = 42, name = "Pendiente")))
        }
        assertTrue(result.exceptionOrNull() is SyncException)
    }

    @Test fun storesPlaybackMetadataWithoutSavingTheOriginalStreamUrl() = testCloud { server, cloud ->
        server.enqueue(MockResponse().setResponseCode(201))
        cloud.recordStarted("owner", Track("deezer:7", "Canción", "Artista", "https://example.invalid/stream", TrackSource.DEEZER))

        val saved = server.takeRequest()
        assertEquals("/rest/v1/mellow_played_tracks", saved.requestUrl?.encodedPath)
        assertEquals("user_id,track_id", saved.requestUrl?.queryParameter("on_conflict"))
        val payload = Json.parseToJsonElement(saved.body.readUtf8()).jsonObject
        assertEquals("deezer:7", payload.getValue("track_id").jsonPrimitive.content)
        assertTrue("audioUrl" !in payload && "object_path" !in payload)
    }

    @Test fun savesOnlyAnOwnedStoragePathAndRenewsTheStreamingLink() = testCloud { server, cloud ->
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(201))
        cloud.saveUpload("owner", "recording", "fixture".toRequestBody("audio/wav".toMediaType()))
        val uploaded = server.takeRequest()
        val objectId = uploaded.requestUrl!!.pathSegments.last()
        assertEquals("/storage/v1/object/mellow-audio/owner/$objectId", uploaded.requestUrl?.encodedPath)
        val link = server.takeRequest()
        assertEquals("/rest/v1/mellow_audio_library", link.requestUrl?.encodedPath)
        assertEquals("owner/$objectId", Json.parseToJsonElement(link.body.readUtf8()).jsonObject.getValue("object_path").jsonPrimitive.content)

        val path = "/object/sign/mellow-audio/owner/$objectId"
        for (token in listOf("first", "renewed")) {
            server.enqueue(MockResponse().setBody("""[{"object_path":"owner/$objectId"}]"""))
            server.enqueue(MockResponse().setBody("""{"signedURL":"$path?token=$token"}"""))
            val expected = server.url("/storage/v1$path?token=$token").toString()
            assertEquals(expected, cloud.playbackUrl("owner", "recording"))
            assertEquals(expected, cloud.playbackUrl("owner", "recording"))
            assertEquals("eq.recording", server.takeRequest().requestUrl?.queryParameter("track_id"))
            assertEquals("/storage/v1$path", server.takeRequest().requestUrl?.encodedPath)
            cloud.forgetLink("owner", "recording")
        }
    }

    @Test fun anUnboundRecordDoesNotGetASignedLink() = testCloud { server, cloud ->
        server.enqueue(MockResponse().setBody("[]"))
        assertNull(cloud.playbackUrl("owner", "missing"))
        assertNull(cloud.playbackUrl("owner", "missing"))
        assertEquals(1, server.requestCount)
    }

    private fun testClient(block: suspend (MockWebServer, SupabaseLibraryClient) -> Unit) = testWithAuth { server, client, _ ->
        block(server, client)
    }

    private fun testCloud(block: suspend (MockWebServer, CloudPlaybackLibrary) -> Unit) = testWithAuth { server, client, auth ->
        block(server, CloudPlaybackLibrary(server.url("/").toString(), auth, client))
    }

    private fun testWithAuth(block: suspend (MockWebServer, SupabaseLibraryClient, SupabaseAuth) -> Unit) = runBlocking {
        MockWebServer().use { server ->
            val scope = CoroutineScope(Dispatchers.Unconfined)
            try {
                val url = server.url("/").toString()
                val http = OkHttpClient()
                val tokens = MemoryTokenStore().apply { save(Json.encodeToString(SessionTokens("access", "refresh", Long.MAX_VALUE, "owner"))) }
                val auth = SupabaseAuth(http, url, "public", Session(), Verifier(), scope, tokens)
                block(server, SupabaseLibraryClient(http, url, "public", auth), auth)
            } finally {
                scope.cancel()
            }
        }
    }

    private class Verifier : VerifierStore {
        override fun load(): String? = null
        override fun save(value: String?) = Unit
    }

    private class Session : SessionManager {
        override val isLoggedIn = MutableStateFlow(true)
        override val isReady = MutableStateFlow(true)
        override val email = MutableStateFlow<String?>(null)
        override val displayName = MutableStateFlow<String?>(null)
        override val photoUrl = MutableStateFlow<String?>(null)
        override suspend fun logIn(email: String) = Unit
        override suspend fun logInWithGoogle(displayName: String, email: String, photoUrl: String?) = Unit
        override suspend fun logOut() = Unit
    }
}
