package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import java.text.Normalizer
import java.util.Locale

/** Ranks songs by their title and credits, then by catalogue quality and popularity. */
object SearchRanker {

    fun rank(query: String, tracks: List<Track>): List<Track> {
        val q = tokens(query)
        if (q.isEmpty() || tracks.isEmpty()) return tracks
        val significant = significantWords(q)
        return relevant(query, tracks) { "${it.title} ${it.displayArtist}" }
            .map { track ->
                RankedSong(track, exactSongPriority(track, q, query), score(track, q, significant, query))
            }
            .sortedWith(compareByDescending<RankedSong> { it.exactPriority }.thenByDescending { it.score })
            .map { it.track }
    }

    /** Require evidence for each typed word. Use spelling tolerance when no literal matches exist. */
    fun <T> relevant(query: String, results: List<T>, description: (T) -> String): List<T> {
        val words = significantWords(tokens(query))
        if (words.isEmpty()) return results
        val evidence = results.mapNotNull { result ->
            val pool = tokens(description(result))
            val matches = words.mapIndexed { i, word -> match(word, pool, prefix = i == words.lastIndex) }
            if (matches.any { it == 0.0 }) null else result to matches.all { it >= 0.8 }
        }
        val literal = evidence.filter { it.second }
        return literal.ifEmpty { evidence }.map { it.first }
    }

    fun isExactSong(query: String, track: Track): Boolean {
        val title = tokens(TrackMatcher.canonicalTitle(track.title))
        if (title.isEmpty()) return false
        if (title == tokens(query)) return true
        // Video results often include the performer in the title.
        return track.source == TrackSource.INVIDIOUS && ArtistFilter.possibleNames(track).any { name ->
            TrackMatcher.isMatch(query, track.title, name, track.artist)
        }
    }

    internal fun isExactCreditedSong(query: String, track: Track): Boolean =
        exactSongPriority(track, tokens(query), query) == 2

    private fun significantWords(words: List<String>) = words.filter { it !in STOP }.ifEmpty { words }

    /**
     * Uploads of a song the catalogue already has ("Someone I Used to know - Morat ft. James TW" by a
     * fan channel) only repeat it with worse artwork and metadata: dropped when the catalogue has the
     * song and the upload adds nothing but credits and "official video" decoration. Remixes, live
     * takes and other versions stay, because they add words.
     */
    fun dropShadowedUploads(tracks: List<Track>): List<Track> {
        val catalogue = tracks.filter { it.source == TrackSource.DEEZER }
        if (catalogue.isEmpty()) return tracks
        class Known(val title: Set<String>, val artist: Set<String>)
        val known = catalogue.map { c ->
            Known(tokens(TrackMatcher.canonicalTitle(c.title)).toSet(), tokens(c.artist).toSet())
        }
        return tracks.filter { t ->
            if (t.source != TrackSource.INVIDIOUS || TrackNoise.isSecondary(t) || TrackNoise.isJunk(t)) return@filter true
            val words = (tokens(TrackMatcher.canonicalTitle(t.title)) + tokens(t.artist))
                .filter { it !in UPLOAD_NOISE }.toSet()
            if (words.isEmpty()) return@filter true
            known.none { c ->
                val all = c.title + c.artist
                val credits = words - c.title
                val knownCredit = credits.any { word -> c.artist.any { it == word || (it.length >= 4 && word.startsWith(it)) } }
                knownCredit && words.containsAll(c.title) && (words - all).all { extra ->
                    // "Moratlandia" is the channel of "Morat".
                    c.artist.any { it.length >= 4 && extra.startsWith(it) }
                }
            }
        }
    }

    private data class RankedSong(val track: Track, val exactPriority: Int, val score: Double)

    private fun exactSongPriority(track: Track, query: List<String>, raw: String): Int {
        if (TrackNoise.isJunk(track, raw) || TrackNoise.isSecondary(track, raw)) return 0
        val title = tokens(TrackMatcher.canonicalTitle(track.title))
        if (title.isEmpty()) return 0
        val credits = (listOf(track.displayArtist, track.artist, TrackMatcher.primaryArtist(track.artist)) + track.creditedArtistNames)
            .map { tokens(it.removeSuffix(" - Topic")) }
        val hasExactCredit = credits.any { artist ->
            artist.isNotEmpty() && (query == title + artist || query == artist + title ||
                CREDIT_CONNECTORS.any { connector -> query == title + connector + artist })
        }
        return when {
            hasExactCredit -> 2
            title == query -> 1
            else -> 0
        }
    }

    private fun score(track: Track, q: List<String>, significant: List<String>, raw: String): Double {
        val canonical = TrackMatcher.canonicalTitle(track.title)
        val titleTokens = tokens(canonical)
        var score = 4.0 * coverage(track, significant)
        when {
            titleTokens == q -> score += 4.0
            titleTokens.take(q.size) == q -> score += 2.0
            titleTokens.size < q.size && titleTokens.joinToString("").length >= 4 &&
                (q.take(titleTokens.size) == titleTokens || q.takeLast(titleTokens.size) == titleTokens) -> score += 1.5
        }
        // Shorter, cleaner titles first: "Un Año" before "Un Año (Bachata Version)".
        val extra = titleTokens.count { it !in q }
        score -= (0.12 * extra).coerceAtMost(0.8)
        if (TrackNoise.isJunk(track, raw)) score -= 3.0
        else if (TrackNoise.isSecondary(track, raw)) score -= 0.8
        score += 0.9 * ((track.popularity ?: 0L) / 1_000_000.0).coerceIn(0.0, 1.0)
        if (track.source == TrackSource.DEEZER) score += 0.3
        return score
    }

    /** 0..1: how much of the typed words the title/artist contain (exact, typo or still-typing prefix). */
    fun coverage(track: Track, significant: List<String>): Double {
        if (significant.isEmpty()) return 0.0
        val title = tokens(track.title)
        val artist = tokens(track.displayArtist)
        val last = significant.size - 1
        var total = 0.0
        significant.forEachIndexed { i, token ->
            total += maxOf(
                match(token, title, prefix = i == last),
                0.8 * match(token, artist, prefix = i == last),
            )
        }
        return total / significant.size
    }

    private fun match(token: String, pool: List<String>, prefix: Boolean): Double {
        var best = 0.0
        for (word in pool) {
            val value = when {
                word == token -> 1.0
                prefix && token.length >= 2 && word.startsWith(token) -> 0.8
                token.length >= 4 && word.length >= 4 && editDistance(token, word) <= if (token.length >= 8) 2 else 1 -> 0.7
                else -> 0.0
            }
            if (value > best) best = value
            if (best == 1.0) break
        }
        return best
    }

    fun tokens(value: String): List<String> {
        val decomposed = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val plain = decomposed.filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        return plain.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }
    }

    private fun editDistance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 3
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                current[j] = minOf(
                    previous[j] + 1,
                    current[j - 1] + 1,
                    previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                )
            }
            previous = current
        }
        return previous[b.length]
    }

    private val UPLOAD_NOISE = setOf(
        "official", "oficial", "video", "videoclip", "audio", "lyrics", "lyric", "letra", "visualizer",
        "hd", "hq", "4k", "mv", "topic", "vevo", "ft", "feat", "featuring", "with", "con", "ingles", "espanol",
    )
    private val STOP = setOf("de", "la", "el", "los", "las", "y", "en", "a", "the", "of", "and", "un", "una", "me", "mi", "tu", "te", "que", "por", "by", "con", "feat", "ft")
    private val CREDIT_CONNECTORS = listOf("de", "por", "by", "con", "feat", "ft")
}
