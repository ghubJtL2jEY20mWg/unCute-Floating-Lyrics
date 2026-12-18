package com.uncute.floatinglyrics.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uncute.floatinglyrics.R
import com.uncute.floatinglyrics.lyrics.LyricsProvider

@Composable
fun LyricsSourcesCard(
  orderedProviders: List<LyricsProvider>,
  enabledKeys: Set<String>,
  onToggleProvider: (LyricsProvider) -> Unit,
  onMoveProvider: (LyricsProvider, Int) -> Unit,
  modifier: Modifier = Modifier
) {
  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("lyrics_sources_card"),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(
          text = stringResource(R.string.source_section_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = "Priority order • Tap to toggle",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }

      orderedProviders.forEachIndexed { index, provider ->
        val enabled = provider.key in enabledKeys
        val canMoveUp = index > 0
        val canMoveDown = index < orderedProviders.lastIndex

        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .clickable { onToggleProvider(provider) }
            .testTag("source_row_${provider.key}"),
          shape = RoundedCornerShape(9.dp),
          color = if (enabled) {
            MaterialTheme.colorScheme.primaryContainer
          } else {
            MaterialTheme.colorScheme.surfaceVariant
          },
          border = BorderStroke(
            width = 1.dp,
            color = if (enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline
          )
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            Surface(
              color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
              shape = RoundedCornerShape(5.dp)
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
              ) {
                Text(
                  text = "${index + 1}",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }

            if (enabled) {
              Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = "${provider.label} enabled",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
              )
            }

            Text(
              text = provider.label,
              style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (enabled) FontWeight.Bold else FontWeight.Normal
              ),
              color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f)
            )

            Text(
              text = if (enabled) "ON" else "OFF",
              style = MaterialTheme.typography.labelSmall,
              color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )

            IconButton(
              onClick = { onMoveProvider(provider, -1) },
              enabled = canMoveUp,
              modifier = Modifier
                .size(30.dp)
                .testTag("source_up_${provider.key}")
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_arrow_up),
                contentDescription = "Move ${provider.label} up",
                tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.size(18.dp)
              )
            }

            IconButton(
              onClick = { onMoveProvider(provider, 1) },
              enabled = canMoveDown,
              modifier = Modifier
                .size(30.dp)
                .testTag("source_down_${provider.key}")
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_arrow_down),
                contentDescription = "Move ${provider.label} down",
                tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                modifier = Modifier.size(18.dp)
              )
            }
          }
        }
      }
    }
  }
}
