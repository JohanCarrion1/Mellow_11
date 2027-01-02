package com.beatly.app.core.data.repository

import com.beatly.app.core.data.remote.api.AppleMusicMetadataApi
import com.beatly.app.core.data.remote.api.AppleRecording
import com.beatly.app.core.data.remote.api.AppleTrackSearch
import com.beatly.app.core.data.remote.api.DeezerApi
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.util.SearchRanker
import com.beatly.app.core.data.remote.dto.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class ArtistCatalogTest {
    private fun api(block: (String, Array<out Any?>) -> Any): DeezerApi = Proxy.newProxyInstance(
        DeezerApi::class.java.classLoader, arrayOf(DeezerApi::class.java),
    ) { _, method, args -> block(method.name, args ?: emptyArray()) } as DeezerApi

    @Test fun preciseTitleAndArtistSearchFindsMetadataMissingFromFreeText() = runTest {
        val catalog = DeezerCatalogRepositoryImpl(api { method, args ->
            check(method == "search")
            when (args[0]) {
                "track:\"El cielo está nublado\" artist:\"Alicia Delgado\"" -> DeezerSearchResponse(listOf(
                    DeezerTrackDto(id = 1, title = "El Cielo Está Nublado", artist = DeezerArtistDto(2, "Alicia Delgado")),
                ))
                else -> DeezerSearchResponse()
            }
        })

        assertEquals("deezer:1", catalog.searchTracks("El cielo está nublado de Alicia Delgado").single().id)
        assertEquals("deezer:1", catalog.searchTracks("Alicia Delgado — El cielo está nublado").single().id)
        assertTrue(catalog.searchTracks("El cielo está nublado de Alicia Delgado", page = 2).isEmpty())
    }

    @Test fun aSongCanBeFoundByAnArtistCreditedOnlyOnItsDetailPage() = runTest {
        val main = DeezerArtistDto(2, "Sebastián Yatra", "Main")
        val listed = DeezerTrackDto(id = 1, title = "Canción de ejemplo", artist = main)
        val catalog = DeezerCatalogRepositoryImpl(api { method, args -> when (method) {
            "search" -> DeezerSearchResponse(if (args[0] == "track:\"Canción de ejemplo\"") listOf(listed) else emptyList())
            "track" -> listed.copy(contributors = listOf(
                main,
                DeezerArtistDto(3, "Maluma", "Featured"),
                DeezerArtistDto(4, "Morat"),
                DeezerArtistDto(3, "Maluma"),
                DeezerArtistDto(5, "Compositor", "Composer"),
            ))
            else -> error(method)
        } })
        val query = "Canción de ejemplo con Morat"
        val result = SearchRanker.rank(query, catalog.searchTracks(query)).single()
        assertEquals("Sebastián Yatra", result.artist)
        assertEquals("Sebastián Yatra, Maluma, Morat", result.displayArtist)
        assertTrue(SearchRanker.isExactCreditedSong(query, result))
        assertTrue(SearchRanker.rank("Canción de ejemplo con Compositor", listOf(result)).isEmpty())
    }

    @Test fun albumsWithoutArtistFieldStillContributeSongsAndArtwork() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, _ -> when (method) {
            "artistTop" -> DeezerTrackListResponse()
            "artistAlbums" -> DeezerAlbumListResponse(listOf(DeezerAlbumFullDto(id = 9, title = "Single", coverXl = "cover")), total = 1)
            "albumTracks" -> DeezerTrackListResponse(listOf(
                DeezerTrackDto(id = 11, title = "Song", artist = DeezerArtistDto(7, "Artist")),
                DeezerTrackDto(id = 12, title = "Other", artist = DeezerArtistDto(8, "Unrelated")),
            ))
            else -> error(method)
        } })
        val songs = repository.artistSongs("7")
        assertEquals(listOf("Song"), songs.map { it.title })
        assertEquals("cover", songs.single().artworkUrl)
    }

    @Test fun catalogDoesNotStopAtSixtyReleases() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, args -> when (method) {
            "artistTop" -> DeezerTrackListResponse()
            "artistAlbums" -> DeezerAlbumListResponse((1L..70L).map { DeezerAlbumFullDto(id = it) }, total = 70)
            "albumTracks" -> DeezerTrackListResponse(listOf(DeezerTrackDto(
                id = args[0].toString().toLong(), title = "Track ${args[0]}", artist = DeezerArtistDto(7, "Artist"),
            )))
            else -> error(method)
        } })
        assertEquals(70, repository.artistSongs("7").size)
    }

    @Test fun artistSearchSupplementsAnIncompleteDiscographyWithoutMixingArtists() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, _ -> when (method) {
            "artist" -> DeezerArtistFullDto(id = 7, name = "Adrián Campos")
            "artistTop" -> DeezerTrackListResponse()
            "artistAlbums" -> DeezerAlbumListResponse(total = 0)
            "search" -> DeezerSearchResponse(listOf(
                DeezerTrackDto(id = 1, title = "Jaque Mate", artist = DeezerArtistDto(7, "Adrián Campos")),
                DeezerTrackDto(id = 2, title = "Other song", artist = DeezerArtistDto(8, "Alex Campos")),
            ))
            else -> error(method)
        } })
        assertEquals(listOf("Jaque Mate"), repository.artistSongs("7").map { it.title })
    }

    @Test fun profileKeepsConfirmedCollaborationsFromNameSearch() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, args -> when (method) {
            "artist" -> DeezerArtistFullDto(id = 7, name = "Adrián Campos")
            "artistTop" -> DeezerTrackListResponse(listOf(
                DeezerTrackDto(id = 1, title = "Te Das Cuenta", artist = DeezerArtistDto(7, "Adrián Campos"), rank = 9),
            ))
            "artistAlbums" -> DeezerAlbumListResponse(total = 0)
            "search" -> if (args[0].toString().startsWith("artist:")) DeezerSearchResponse() else DeezerSearchResponse(listOf(
                DeezerTrackDto(id = 2, title = "Jaque Mate", artist = DeezerArtistDto(8, "Adrian Campos"), rank = 5),
                DeezerTrackDto(id = 3, title = "Contigo (feat. Adrián Campos)", artist = DeezerArtistDto(9, "Otra"), rank = 3),
                DeezerTrackDto(id = 4, title = "Adrián Campos", artist = DeezerArtistDto(10, "Alguien Más")),
                DeezerTrackDto(id = 5, title = "Otra (feat. Adrián Campos)", artist = DeezerArtistDto(10, "Alguien Más")),
            ))
            "track" -> if (args[0] == "3") {
                DeezerTrackDto(id = 3, contributors = listOf(DeezerArtistDto(7, "Adrián Campos")))
            } else {
                DeezerTrackDto(id = 5, contributors = listOf(DeezerArtistDto(8, "Adrian Campos")))
            }
            else -> error(method)
        } })
        assertEquals(listOf("deezer:1", "deezer:3"), repository.artistSongs("7").map { it.id })
    }

    @Test fun independentRecordingCreditsRemoveNamesakesEvenWhenThePrimaryCatalogueMisfilesThem() = runTest {
        val profile = Artist("7", "Adrián Campos")
        val titles = listOf(
            "Jaque Mate" to 188, "Sabe Mejor" to 147, "Porque Te Quiero" to 160,
            "On Hold, Hold on" to 121, "Existential Rush" to 71, "Nuevo Lanzamiento" to 170,
        )
        val rows = titles.mapIndexed { index, (title, seconds) ->
            DeezerTrackDto(index.toLong() + 1L, title, seconds, artist = DeezerArtistDto(7, profile.name))
        }
        val apple = object : AppleMusicMetadataApi {
            override suspend fun searchArtistTracks(artist: String, country: String): AppleTrackSearch =
                AppleTrackSearch(titles.take(5).mapIndexed { index, (title, seconds) ->
                    val isNamesake = index >= 3
                    AppleRecording(
                        if (isNamesake) 1715168849L else 1259751636L,
                        if (isNamesake) "Adrian Campos" else profile.name,
                        title, seconds * 1_000L,
                    )
                })
        }
        val repository = DeezerCatalogRepositoryImpl(api { method, _ -> when (method) {
            "artist" -> DeezerArtistFullDto(id = 7L, name = profile.name)
            "artistTop" -> DeezerTrackListResponse(rows)
            "artistAlbums" -> DeezerAlbumListResponse(total = 0)
            "search" -> DeezerSearchResponse(rows)
            else -> error(method)
        } }, apple)
        val expected = listOf("Jaque Mate", "Sabe Mejor", "Porque Te Quiero", "Nuevo Lanzamiento")
        assertEquals(expected, repository.artistHighlights(profile).map { it.title })
        assertEquals(expected, repository.artistSongs(profile.id).map { it.title })
    }

    @Test fun failingLaterPageDoesNotEraseEarlierReleases() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, args -> when (method) {
            "artistAlbums" -> if (args[2] == 0) DeezerAlbumListResponse(listOf(DeezerAlbumFullDto(id = 9)), total = 200)
                else throw java.io.IOException("network lost")
            else -> error(method)
        } })
        assertEquals(listOf("9"), repository.artistAlbums("7").map { it.id })
    }
}
