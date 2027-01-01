package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.beatly.app.core.data.preferences.PersonalOption
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beatly.app.core.common.formatDuration
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.domain.model.Track

internal val LocalListOptions = compositionLocalOf { emptySet<PersonalOption>() }

/**
 * Song row: artwork, title, "artist • length" and the options menu (also on long press).
 * [trailing] replaces the menu button.
 */

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackListItem(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = Dimens.SpaceMd,
    beforeMenu: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val options = LocalListOptions.current
    val coverSize = if (PersonalOption.COMPACT in options) 36.dp else 44.dp
    val openMenu = LocalTrackMenu.current
    val isActive = LocalNowPlayingId.current == track.id

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isActive) Primary.copy(alpha = .09f) else Color.Transparent, RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = { openMenu(track) })
            .padding(start = horizontalPadding, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            ArtworkImage(
                url = track.artworkUrl,
                contentDescription = track.title,
                modifier = Modifier.size(coverSize),
                cornerRadius = 4.dp,
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .size(coverSize)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = "Sonando", tint = Primary)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (isActive) Primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val length = track.durationSeconds?.takeUnless { PersonalOption.HIDE_DURATION in options }?.let(::formatDuration)?.takeIf { it.isNotBlank() }
            Text(
                text = listOfNotNull(track.artist.ifBlank { "Artista desconocido" }, length)
                    .joinToString(" • "),
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        beforeMenu?.invoke()
        if (trailing != null) {
            trailing()
        } else {
            IconButton(onClick = { openMenu(track) }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Más opciones", tint = Color.White)
            }
        }
    }
}
