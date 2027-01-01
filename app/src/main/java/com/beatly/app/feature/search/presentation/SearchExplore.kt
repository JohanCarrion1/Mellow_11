package com.beatly.app.feature.search.presentation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import com.beatly.app.R
import com.beatly.app.core.designsystem.Primary
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.component.MoodTile
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Track

private val EXPLORE_TILES = listOf(
    "Éxitos del momento", "Nuevos lanzamientos", "Top Latino", "Para entrenar", "Chill",
    "Éxitos pop", "Reggaetón", "Rock en español", "Salsa", "Cumbia", "Huayno", "Baladas",
    "Electrónica", "Hip Hop",
)

private const val MAX_SEARCHES = 6
private const val MAX_RECENT = 6

/** What the search tab shows before typing: past searches, recent songs, moods and genres. */
@Composable
fun SearchExplore(
    recentTracks: List<Track>,
    clear: () -> Unit,
    recentSearches: List<String>,
    onRecentTrackClick: (Track) -> Unit,
    onRecentQueryClick: (String) -> Unit,
    onCategoryClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
    ) {
        if (recentSearches.isNotEmpty()) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ExploreHeader("Búsquedas recientes") }
                androidx.compose.material3.TextButton(clear) { Text("Borrar") }
            }
            recentSearches.take(MAX_SEARCHES).chunked(3).forEach { row ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { query ->
                        Row(Modifier.weight(1f).border(1.dp, Primary.copy(alpha = .32f), RoundedCornerShape(50))
                            .clickable { onRecentQueryClick(query) }.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.History, null, Modifier.size(16.dp), Primary)
                            Text(query, Modifier.padding(start = 5.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                        }
                    }
                    repeat(3-row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        if (recentTracks.isNotEmpty()) {
            item { ExploreHeader("Escuchado recientemente") }
            items(recentTracks.take(MAX_RECENT), key = { it.id }) { track ->
                TrackListItem(track = track, onClick = { onRecentTrackClick(track) })
            }
        }

        item { ExploreHeader("Explorar") }
        items(EXPLORE_TILES.chunked(2)) { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceMd, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            ) {
                row.forEach { label ->
                    val index = EXPLORE_TILES.indexOf(label)
                    if (index < 4) {
                        Box(Modifier.weight(1f).aspectRatio(2.05f).clip(RoundedCornerShape(14.dp)).clickable { onCategoryClick(label) }) {
                            Image(painterResource(listOf(R.drawable.explore_stage, R.drawable.explore_vinyl, R.drawable.explore_palms, R.drawable.explore_gym)[index]),
                                null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .85f)))).padding(10.dp),
                                verticalArrangement = Arrangement.Bottom) {
                                Icon(listOf(Icons.Outlined.GraphicEq, Icons.Outlined.AutoAwesome, Icons.Outlined.Headphones, Icons.Outlined.FitnessCenter)[index], null, tint = Primary)
                                Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                            }
                        }
                    } else MoodTile(label, { onCategoryClick(label) }, Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ExploreHeader(title: String) {
    Column {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = 12.dp),
        )
    }
}
