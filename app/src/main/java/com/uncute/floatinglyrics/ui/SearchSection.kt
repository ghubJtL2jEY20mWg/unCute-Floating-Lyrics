package com.uncute.floatinglyrics.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uncute.floatinglyrics.R
import com.uncute.floatinglyrics.lyrics.LyricsResult
import com.uncute.floatinglyrics.lyrics.TrackMetadata

@Composable
fun SearchSection(
  currentTrack: TrackMetadata?,
  searchResults: List<LyricsResult>,
  isSearching: Boolean,
  searchMessage: String?,
  onSearch: (title: String, artist: String) -> Unit,
  onSelectResult: (LyricsResult) -> Unit,
  modifier: Modifier = Modifier
) {
  var artistInput by rememberSaveable { mutableStateOf(currentTrack?.artist.orEmpty()) }
  var trackInput by rememberSaveable { mutableStateOf(currentTrack?.title.orEmpty()) }
  var lastSyncedTrackKey by rememberSaveable { mutableStateOf(currentTrack?.normalizedKey.orEmpty()) }

  // Auto-populate editable Artist & Title whenever the active track changes
  LaunchedEffect(currentTrack?.normalizedKey) {
    val key = currentTrack?.normalizedKey.orEmpty()
    if (key.isNotBlank() && key != lastSyncedTrackKey) {
      artistInput = currentTrack?.artist.orEmpty()
      trackInput = currentTrack?.title.orEmpty()
      lastSyncedTrackKey = key
    }
  }

  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(
          text = stringResource(R.string.search_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )

        if (currentTrack != null) {
          OutlinedButton(
            onClick = {
              artistInput = currentTrack.artist
              trackInput = currentTrack.title
            },
            modifier = Modifier
              .height(28.dp)
              .testTag("search_populate_current_button"),
            shape = RoundedCornerShape(7.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
          ) {
            Text(text = "Use Playing", style = MaterialTheme.typography.labelSmall)
          }
        }
      }

      OutlinedTextField(
        value = artistInput,
        onValueChange = { artistInput = it },
        label = { Text("Artist", style = MaterialTheme.typography.labelSmall) },
        placeholder = { Text("Artist name", style = MaterialTheme.typography.bodyMedium) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("search_artist_input"),
        shape = RoundedCornerShape(9.dp)
      )

      OutlinedTextField(
        value = trackInput,
        onValueChange = { trackInput = it },
        label = { Text("Title", style = MaterialTheme.typography.labelSmall) },
        placeholder = { Text(stringResource(R.string.search_track_hint), style = MaterialTheme.typography.bodyMedium) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(trackInput, artistInput) }),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("search_track_input"),
        shape = RoundedCornerShape(9.dp)
      )

      Button(
        onClick = { onSearch(trackInput, artistInput) },
        enabled = !isSearching,
        modifier = Modifier
          .fillMaxWidth()
          .height(38.dp)
          .testTag("search_submit_button"),
        shape = RoundedCornerShape(9.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
      ) {
        if (isSearching) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(text = "Searching…", style = MaterialTheme.typography.labelLarge)
        } else {
          Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = stringResource(R.string.cd_search),
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(text = stringResource(R.string.search_action), style = MaterialTheme.typography.labelLarge)
        }
      }

      if (searchMessage != null) {
        Text(
          text = searchMessage,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.secondary
        )
      } else if (searchResults.isEmpty() && !isSearching) {
        Text(
          text = stringResource(R.string.search_empty_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }

      if (searchResults.isNotEmpty()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
          searchResults.take(16).forEachIndexed { idx, item ->
            Surface(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelectResult(item) }
                .testTag("search_result_$idx"),
              shape = RoundedCornerShape(9.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(
                    text = item.trackName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  Text(
                    text = buildString {
                      append(item.artistName.ifBlank { "Unknown Artist" })
                      if (item.albumName.isNotBlank()) {
                        append(" • ")
                        append(item.albumName)
                      }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
                Column(
                  horizontalAlignment = Alignment.End,
                  verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                  Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(999.dp)
                  ) {
                    Text(
                      text = item.provider.label,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                  }
                  Text(
                    text = if (item.isSynced) "SYNCED" else "PLAIN",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.isSynced) {
                      MaterialTheme.colorScheme.tertiary
                    } else {
                      MaterialTheme.colorScheme.secondary
                    }
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
