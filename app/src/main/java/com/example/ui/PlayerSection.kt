package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.OverlaySettings
import com.example.lyrics.DetectedNotificationSource
import com.example.lyrics.ExtractionConfig
import com.example.lyrics.LyricLine
import com.example.lyrics.LyricsProvider
import com.example.lyrics.LyricsSessionState
import com.example.lyrics.SavedExtractionRule
import com.example.lyrics.SyncClockMode
import com.example.media.LyricsNotificationListener
import com.example.ui.theme.RobotoCondensedFontFamily
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
fun PlayerSection(
  session: LyricsSessionState,
  settings: OverlaySettings,
  hasNotificationListenerPermission: Boolean,
  onSelectNotificationPackage: (String) -> Unit,
  onRefreshNotifications: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onRestartTimer: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onGlobalOffsetChanged: (Long) -> Unit,
  onNudgeGlobalOffset: (Long) -> Unit,
  onSyncGlobalOffsetWithLinesChanged: (Boolean) -> Unit,
  onSyncedLineTapped: (Long) -> Unit,
  onToggleProvider: (LyricsProvider) -> Unit,
  onMoveProvider: (LyricsProvider, Int) -> Unit,
  onUpdateExtractionConfig: (ExtractionConfig) -> Unit,
  onSaveExtractionRule: (name: String, sourceFilter: String, config: ExtractionConfig) -> Unit,
  onApplyExtractionRule: (SavedExtractionRule) -> Unit,
  onDeleteExtractionRule: (String) -> Unit,
  onToggleOverlay: () -> Unit,
  onOpenSearchTab: () -> Unit,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    // 1. Combined Now Playing Timer + Global & Current Track Offset Card
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(14.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        val track = session.currentTrack
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = track?.title ?: "No Track Loaded",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Text(
              text = track?.artist?.ifBlank { track.detectedFrom }
                ?: "Play media or search LRCLIB & Unison",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
          ) {
            if (track != null) {
              Surface(
                color = if (session.syncClockMode == SyncClockMode.DURATION_SYNC) {
                  MaterialTheme.colorScheme.primaryContainer
                } else {
                  MaterialTheme.colorScheme.secondaryContainer
                },
                shape = RoundedCornerShape(6.dp)
              ) {
                Text(
                  text = if (session.syncClockMode == SyncClockMode.DURATION_SYNC) "DUR" else "CLK",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (session.syncClockMode == SyncClockMode.DURATION_SYNC) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.secondary
                  },
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
              }
            }

            if (session.isLoadingLyrics) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.secondary
              )
            } else if (session.lyricsResult != null) {
              Surface(
                color = if (session.lyricsResult.isSynced) {
                  MaterialTheme.colorScheme.tertiaryContainer
                } else {
                  MaterialTheme.colorScheme.secondaryContainer
                },
                shape = RoundedCornerShape(6.dp)
              ) {
                Text(
                  text = session.lyricsResult.provider.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (session.lyricsResult.isSynced) {
                    MaterialTheme.colorScheme.tertiary
                  } else {
                    MaterialTheme.colorScheme.secondary
                  },
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
              }
            }
          }
        }

        // Compact elapsed time + scrub slider
        val maxDurationMs = maxOf(
          session.durationMs,
          session.lyricsResult?.lines?.lastOrNull()?.timeMs?.plus(12_000L) ?: 0L,
          ((session.lyricsResult?.durationSec ?: 0.0) * 1000.0).toLong(),
          240_000L
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(
            text = if (session.durationMs > 0L) {
              "${formatTimeMs(session.elapsedMs)} / ${formatTimeMs(session.durationMs)}"
            } else {
              "Clock ${formatTimeMs(session.elapsedMs)}"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
          )
          Text(
            text = "Lyric ${formatTimeMs(session.effectiveTimeMs)} (${formatOffsetMs(session.globalOffsetMs)})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary
          )
        }

        Slider(
          value = session.elapsedMs.coerceIn(0L, maxDurationMs).toFloat(),
          onValueChange = { onSeekTo(it.roundToLong()) },
          valueRange = 0f..maxDurationMs.toFloat(),
          modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .testTag("playback_seek_slider"),
          colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.primary,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
          )
        )

        // Compact transport buttons
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Button(
            onClick = onTogglePlayPause,
            enabled = track != null,
            modifier = Modifier
              .weight(1f)
              .height(36.dp)
              .testTag("play_pause_button"),
            shape = RoundedCornerShape(9.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
          ) {
            Icon(
              painter = painterResource(if (session.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
              contentDescription = stringResource(R.string.cd_play_pause),
              modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = if (session.isPlaying) "Pause" else "Start",
              style = MaterialTheme.typography.labelLarge
            )
          }

          OutlinedButton(
            onClick = onRestartTimer,
            enabled = track != null,
            modifier = Modifier
              .weight(1f)
              .height(36.dp)
              .testTag("restart_timer_button"),
            shape = RoundedCornerShape(9.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_replay),
              contentDescription = stringResource(R.string.cd_restart_timer),
              modifier = Modifier.size(15.dp),
              tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = stringResource(R.string.timeline_reset_timer),
              style = MaterialTheme.typography.labelLarge
            )
          }

          if (track == null) {
            FilledTonalButton(
              onClick = onOpenSearchTab,
              modifier = Modifier
                .height(36.dp)
                .testTag("empty_search_cta_button"),
              shape = RoundedCornerShape(9.dp),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = stringResource(R.string.cd_search),
                modifier = Modifier.size(15.dp)
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(text = "Search", style = MaterialTheme.typography.labelLarge)
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Global Offset readout + Sync with Synced Lines toggle
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Surface(
            modifier = Modifier
              .weight(1f)
              .height(34.dp)
              .testTag("global_offset_badge"),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier.padding(horizontal = 8.dp)
            ) {
              Text(
                text = "Global: ${formatOffsetMs(settings.timelineOffsetMs)}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
          }

          SyncOffsetTogglePill(
            synced = settings.syncGlobalOffsetWithLines,
            onClick = { onSyncGlobalOffsetWithLinesChanged(!settings.syncGlobalOffsetWithLines) },
            modifier = Modifier
              .weight(1f)
              .testTag("sync_global_offset_toggle")
          )
        }

        Slider(
          value = settings.timelineOffsetMs.toFloat(),
          onValueChange = { raw ->
            val snapped = ((raw / 250f).roundToLong()) * 250L
            onGlobalOffsetChanged(snapped)
          },
          valueRange = OverlaySettings.MIN_OFFSET_MS.toFloat()..OverlaySettings.MAX_OFFSET_MS.toFloat(),
          modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .testTag("timeline_offset_slider"),
          colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.secondary,
            activeTrackColor = MaterialTheme.colorScheme.secondary,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
          )
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
          OffsetNudgeChip("-1s", { onNudgeGlobalOffset(-1000L) }, Modifier.weight(1f).testTag("offset_minus_1s"))
          OffsetNudgeChip("-0.25s", { onNudgeGlobalOffset(-250L) }, Modifier.weight(1f).testTag("offset_minus_250ms"))
          OffsetNudgeChip("0s", { onGlobalOffsetChanged(0L) }, Modifier.weight(0.8f).testTag("offset_reset"))
          OffsetNudgeChip("+0.25s", { onNudgeGlobalOffset(250L) }, Modifier.weight(1f).testTag("offset_plus_250ms"))
          OffsetNudgeChip("+1s", { onNudgeGlobalOffset(1000L) }, Modifier.weight(1f).testTag("offset_plus_1s"))
        }
      }
    }

    // 2. Centered Synced Lines Card (active line locked in the exact middle with equal lines before/after)
    val lines = session.lyricsResult?.lines.orEmpty()
    if (lines.isNotEmpty()) {
      CenteredSyncedLinesCard(
        lines = lines,
        activeIndex = session.activeLineIndex,
        syncGlobalOffsetWithLines = settings.syncGlobalOffsetWithLines,
        onLineTapped = onSyncedLineTapped
      )
    }

    // 3. Compact Media Output Selector Card
    NotificationSourceSelectorCard(
      detectedSources = session.detectedNotifications,
      selectedPackage = settings.selectedNotificationPackage,
      activePackage = session.activeNotificationPackage,
      hasPermission = hasNotificationListenerPermission,
      onSelectPackage = onSelectNotificationPackage,
      onRefresh = onRefreshNotifications
    )

    // 4. Metadata Preview & Extraction Controls Panel (directly under Media Output)
    MetadataExtractionCard(
      rawBundle = session.rawMediaBundle,
      config = settings.extraction,
      savedRules = settings.savedRules,
      overlayRunning = session.overlayRunning,
      onConfigChanged = onUpdateExtractionConfig,
      onSaveRule = onSaveExtractionRule,
      onApplyRule = onApplyExtractionRule,
      onDeleteRule = onDeleteExtractionRule,
      onToggleStartStop = onToggleOverlay
    )

    // 5. Prioritized & Toggleable Lyrics Sources Card (LRCLIB, Unison, lrcmux, Karalyr)
    LyricsSourcesCard(
      orderedProviders = settings.orderedProviders(),
      enabledKeys = settings.enabledProviders,
      onToggleProvider = onToggleProvider,
      onMoveProvider = onMoveProvider
    )
  }
}

@Composable
private fun SyncOffsetTogglePill(
  synced: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  FilledTonalButton(
    onClick = onClick,
    modifier = modifier.height(34.dp),
    shape = RoundedCornerShape(8.dp),
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
    colors = ButtonDefaults.filledTonalButtonColors(
      containerColor = if (synced) {
        MaterialTheme.colorScheme.primaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceVariant
      },
      contentColor = if (synced) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.onSurfaceVariant
      }
    )
  ) {
    if (synced) {
      Icon(
        painter = painterResource(R.drawable.ic_check),
        contentDescription = "Global offset synced with lines",
        modifier = Modifier.size(13.dp)
      )
      Spacer(modifier = Modifier.width(4.dp))
    }
    Text(
      text = if (synced) "Sync Lines: ON" else "Sync Lines: OFF",
      style = MaterialTheme.typography.labelMedium.copy(
        fontWeight = if (synced) FontWeight.Bold else FontWeight.Medium
      ),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun NotificationSourceSelectorCard(
  detectedSources: List<DetectedNotificationSource>,
  selectedPackage: String,
  activePackage: String?,
  hasPermission: Boolean,
  onSelectPackage: (String) -> Unit,
  onRefresh: () -> Unit
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(
          text = stringResource(R.string.notif_source_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        if (hasPermission) {
          OutlinedButton(
            onClick = onRefresh,
            modifier = Modifier
              .height(30.dp)
              .testTag("refresh_notifications_button"),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
          ) {
            Text(text = "Refresh", style = MaterialTheme.typography.labelSmall)
          }
        }
      }

      val context = LocalContext.current
      val autoSelected = selectedPackage.isBlank()
      NotificationChoiceRow(
        title = stringResource(R.string.notif_source_currently_playing),
        subtitle = if (autoSelected && activePackage != null) {
          val label = detectedSources.firstOrNull { it.packageName == activePackage }?.appLabel
            ?: LyricsNotificationListener.resolveAppLabelForContext(context, activePackage)
            ?: LyricsNotificationListener.formatPackageFallback(activePackage)
          "Following $label"
        } else {
          stringResource(R.string.notif_source_currently_playing_desc)
        },
        badgeText = "AUTO",
        isPlaying = detectedSources.any { it.isPlaying },
        selected = autoSelected,
        onClick = { onSelectPackage("") },
        testTag = "notif_source_currently_playing"
      )

      if (!hasPermission) {
        Text(
          text = "Enable Notification Access above to list and select active media output apps.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      } else if (detectedSources.isEmpty()) {
        Text(
          text = stringResource(R.string.notif_source_empty),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      } else {
        detectedSources.forEachIndexed { idx, src ->
          val resolvedName = LyricsNotificationListener.resolveAppLabelForContext(context, src.packageName)
            ?: src.appLabel
          NotificationChoiceRow(
            title = resolvedName,
            subtitle = src.subtitlePreview,
            badgeText = if (src.durationMs > 0L) "DUR" else "CLK",
            isPlaying = src.isPlaying,
            selected = selectedPackage == src.packageName,
            onClick = { onSelectPackage(src.packageName) },
            testTag = "notif_source_item_$idx"
          )
        }
      }

      if (selectedPackage.isNotBlank() && detectedSources.none { it.packageName == selectedPackage }) {
        val pinnedLabel = LyricsNotificationListener.resolveAppLabelForContext(context, selectedPackage)
          ?: LyricsNotificationListener.formatPackageFallback(selectedPackage)
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = "Pinned: $pinnedLabel (waiting…)",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.secondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            OutlinedButton(
              onClick = { onSelectPackage("") },
              modifier = Modifier.height(30.dp),
              shape = RoundedCornerShape(7.dp),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
              Text(text = "Auto", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NotificationChoiceRow(
  title: String,
  subtitle: String,
  badgeText: String,
  isPlaying: Boolean,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String
) {
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .testTag(testTag),
    shape = RoundedCornerShape(10.dp),
    color = if (selected) {
      MaterialTheme.colorScheme.primaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceVariant
    },
    border = BorderStroke(
      width = 1.dp,
      color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    )
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Box(
        modifier = Modifier
          .size(7.dp)
          .clip(CircleShape)
          .background(
            when {
              selected -> MaterialTheme.colorScheme.primary
              isPlaying -> MaterialTheme.colorScheme.tertiary
              else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            }
          )
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      Surface(
        color = if (selected) {
          MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        } else {
          MaterialTheme.colorScheme.surface
        },
        shape = RoundedCornerShape(5.dp)
      ) {
        Text(
          text = badgeText,
          style = MaterialTheme.typography.labelSmall,
          color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
      }
    }
  }
}

@Composable
private fun CenteredSyncedLinesCard(
  lines: List<LyricLine>,
  activeIndex: Int,
  syncGlobalOffsetWithLines: Boolean,
  onLineTapped: (Long) -> Unit
) {
  val halfWindow = 4
  val centerIdx = activeIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0))

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
  ) {
    Column(
      modifier = Modifier
        .padding(horizontal = 12.dp, vertical = 8.dp)
        .testTag("synced_lines_card"),
      verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Synced Lines",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = if (syncGlobalOffsetWithLines) "Tap line → Global Offset" else "Tap line → Seek only",
          style = MaterialTheme.typography.labelSmall,
          color = if (syncGlobalOffsetWithLines) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          }
        )
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outline)

      for (offset in -halfWindow..halfWindow) {
        val lineIdx = centerIdx + offset
        val line = lines.getOrNull(lineIdx)
        val isCenter = offset == 0

        if (line == null) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(27.dp)
          )
        } else {
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 27.dp)
              .clip(RoundedCornerShape(7.dp))
              .clickable { onLineTapped(line.timeMs) }
              .testTag(if (isCenter) "synced_line_center" else "synced_line_offset_$offset"),
            shape = RoundedCornerShape(7.dp),
            color = if (isCenter) {
              MaterialTheme.colorScheme.primaryContainer
            } else {
              MaterialTheme.colorScheme.surface
            },
            border = if (isCenter) {
              BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
            } else {
              null
            }
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              Text(
                text = formatTimeMs(line.timeMs),
                style = MaterialTheme.typography.labelSmall.copy(
                  fontFamily = RobotoCondensedFontFamily
                ),
                color = if (isCenter) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurface
                }
              )
              Text(
                text = line.text,
                style = MaterialTheme.typography.bodyLarge.copy(
                  fontFamily = RobotoCondensedFontFamily,
                  fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Normal
                ),
                color = MaterialTheme.colorScheme.onSurface,
                softWrap = true,
                modifier = Modifier.weight(1f)
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OffsetNudgeChip(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  FilledTonalButton(
    onClick = onClick,
    modifier = modifier.height(32.dp),
    shape = RoundedCornerShape(8.dp),
    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
    colors = ButtonDefaults.filledTonalButtonColors(
      containerColor = MaterialTheme.colorScheme.surfaceVariant,
      contentColor = MaterialTheme.colorScheme.onSurface
    )
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      maxLines = 1
    )
  }
}

fun formatTimeMs(ms: Long): String {
  val clamped = ms.coerceAtLeast(0L)
  val totalSec = clamped / 1000L
  val min = totalSec / 60L
  val sec = totalSec % 60L
  return String.format(Locale.US, "%02d:%02d", min, sec)
}

fun formatOffsetMs(offsetMs: Long): String {
  val sign = when {
    offsetMs > 0L -> "+"
    offsetMs < 0L -> "-"
    else -> ""
  }
  val secs = abs(offsetMs) / 1000.0
  return String.format(Locale.US, "%s%.2fs", sign, secs)
}
