package com.uncute.floatinglyrics.ui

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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uncute.floatinglyrics.R
import com.uncute.floatinglyrics.data.OverlaySettings
import com.uncute.floatinglyrics.lyrics.DetectedNotificationSource
import com.uncute.floatinglyrics.lyrics.ExtractionConfig
import com.uncute.floatinglyrics.lyrics.LyricLine
import com.uncute.floatinglyrics.lyrics.LyricsProvider
import com.uncute.floatinglyrics.lyrics.LyricsSessionState
import com.uncute.floatinglyrics.lyrics.SavedExtractionRule
import com.uncute.floatinglyrics.lyrics.SyncClockMode
import com.uncute.floatinglyrics.media.LyricsNotificationListener
import com.uncute.floatinglyrics.ui.theme.RobotoCondensedFontFamily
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
  onSeekPreview: (Long) -> Unit,
  onSeekCommit: (Long) -> Unit,
  onNudgePlaybackPosition: (Long) -> Unit,
  onTogglePlayPause: () -> Unit,
  onSkipPrevious: () -> Unit,
  onSkipNext: () -> Unit,
  onGlobalOffsetChanged: (Long) -> Unit,
  onNudgeGlobalOffset: (Long) -> Unit,
  onSyncGlobalOffsetWithLinesChanged: (Boolean) -> Unit,
  onSyncedLinesHalfWindowChanged: (Int) -> Unit,
  onShowArtistTitleFirstLineInSyncedLinesChanged: (Boolean) -> Unit,
  onSyncedLineTapped: (Long) -> Unit,
  onToggleProvider: (LyricsProvider) -> Unit,
  onMoveProvider: (LyricsProvider, Int) -> Unit,
  onUpdateExtractionConfig: (ExtractionConfig) -> Unit,
  onSaveExtractionRule: (name: String, sourceFilter: String, config: ExtractionConfig) -> Unit,
  onApplyExtractionRule: (SavedExtractionRule) -> Unit,
  onDeleteExtractionRule: (String) -> Unit,
  onOpenSearchTab: () -> Unit,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    // 1. Combined Now Playing Timer + Global & Current Track Offset Card
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(14.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
      ) {
        val track = session.currentTrack
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          val subtitleColor = MaterialTheme.colorScheme.onSurfaceVariant
          val headerLine = if (track != null) {
            val secondary = track.artist.ifBlank { track.detectedFrom }
            buildAnnotatedString {
              append(track.title)
              if (secondary.isNotBlank()) {
                withStyle(SpanStyle(color = subtitleColor, fontWeight = FontWeight.Normal)) {
                  append(" • ")
                  append(secondary)
                }
              }
            }
          } else {
            buildAnnotatedString { append("No Track Loaded") }
          }
          Text(
            text = headerLine,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .weight(1f)
              .padding(end = 6.dp)
          )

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
            }
          }
        }

        // Compact elapsed time + transport buttons (prev / start-stop / next) + scrub slider
        val maxDurationMs = maxOf(
          session.durationMs,
          session.lyricsResult?.lines?.lastOrNull()?.timeMs?.plus(12_000L) ?: 0L,
          ((session.lyricsResult?.durationSec ?: 0.0) * 1000.0).toLong(),
          240_000L
        )
        var isScrubbing by remember { mutableStateOf(false) }
        var scrubPositionMs by remember { mutableLongStateOf(0L) }
        val displayedElapsedMs = if (isScrubbing) scrubPositionMs else session.elapsedMs

        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy((-10).dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
          ) {
            Text(
              text = if (session.durationMs > 0L) {
                "${formatTimeMs(displayedElapsedMs)} / ${formatTimeMs(session.durationMs)}"
              } else {
                "Clock ${formatTimeMs(displayedElapsedMs)}"
              },
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(0.85f)
            )

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy((-10).dp)
            ) {
              TransportIconButton(
                iconRes = R.drawable.ic_skip_previous,
                contentDescription = stringResource(R.string.cd_previous_track),
                enabled = session.canSkipPrevious,
                emphasized = false,
                onClick = onSkipPrevious,
                modifier = Modifier.testTag("transport_previous_button")
              )
              val playPauseIcon = when {
                !session.isPlaying -> R.drawable.ic_play
                session.prefersRemoteStop -> R.drawable.ic_stop
                else -> R.drawable.ic_pause
              }
              val playPauseDesc = if (session.isPlaying && session.prefersRemoteStop) {
                stringResource(R.string.cd_stop_playback)
              } else {
                stringResource(R.string.cd_play_pause)
              }
              TransportIconButton(
                iconRes = playPauseIcon,
                contentDescription = playPauseDesc,
                enabled = session.canPlayPauseRemote || track != null,
                emphasized = true,
                onClick = onTogglePlayPause,
                modifier = Modifier.testTag("transport_play_pause_button")
              )
              TransportIconButton(
                iconRes = R.drawable.ic_skip_next,
                contentDescription = stringResource(R.string.cd_next_track),
                enabled = session.canSkipNext,
                emphasized = false,
                onClick = onSkipNext,
                modifier = Modifier.testTag("transport_next_button")
              )
            }

            Text(
              text = "Lyric ${formatTimeMs((displayedElapsedMs + session.globalOffsetMs).coerceAtLeast(0L))} (${formatOffsetMs(session.globalOffsetMs)})",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.secondary,
              textAlign = TextAlign.End,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1.15f)
            )
          }

          Slider(
            value = displayedElapsedMs.coerceIn(0L, maxDurationMs).toFloat(),
            onValueChange = { raw ->
              val target = raw.roundToLong()
              isScrubbing = true
              scrubPositionMs = target
              onSeekPreview(target)
            },
            onValueChangeFinished = {
              if (isScrubbing) {
                val finalMs = scrubPositionMs
                isScrubbing = false
                onSeekCommit(finalMs)
              }
            },
            valueRange = 0f..maxDurationMs.toFloat(),
            modifier = Modifier
              .fillMaxWidth()
              .height(24.dp)
              .testTag("playback_seek_slider"),
            colors = SliderDefaults.colors(
              thumbColor = MaterialTheme.colorScheme.primary,
              activeTrackColor = MaterialTheme.colorScheme.primary,
              inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
            )
          )
        }

        val nudgeEnabled = track != null || session.canRemoteSeek
        // Duration / playback clock nudge buttons
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          OffsetNudgeChip(
            label = "-5s",
            onClick = { onNudgePlaybackPosition(-5000L) },
            enabled = nudgeEnabled,
            modifier = Modifier
              .weight(0.85f)
              .testTag("duration_minus_5s")
          )
          OffsetNudgeChip(
            label = "-1s",
            onClick = { onNudgePlaybackPosition(-1000L) },
            enabled = nudgeEnabled,
            modifier = Modifier
              .weight(0.85f)
              .testTag("duration_minus_1s")
          )
          OffsetNudgeChip(
            label = "-0.25s",
            onClick = { onNudgePlaybackPosition(-250L) },
            enabled = nudgeEnabled,
            modifier = Modifier
              .weight(1.3f)
              .testTag("duration_minus_250ms")
          )
          OffsetNudgeChip(
            label = "+0.25s",
            onClick = { onNudgePlaybackPosition(250L) },
            enabled = nudgeEnabled,
            modifier = Modifier
              .weight(1.3f)
              .testTag("duration_plus_250ms")
          )
          OffsetNudgeChip(
            label = "+1s",
            onClick = { onNudgePlaybackPosition(1000L) },
            enabled = nudgeEnabled,
            modifier = Modifier
              .weight(0.85f)
              .testTag("duration_plus_1s")
          )
          OffsetNudgeChip(
            label = "+5s",
            onClick = { onNudgePlaybackPosition(5000L) },
            enabled = nudgeEnabled,
            modifier = Modifier
              .weight(0.85f)
              .testTag("duration_plus_5s")
          )
        }

        if (track == null) {
          FilledTonalButton(
            onClick = onOpenSearchTab,
            modifier = Modifier
              .fillMaxWidth()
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
            Spacer(modifier = Modifier.width(5.dp))
            Text(text = "Search Lyrics", style = MaterialTheme.typography.labelLarge)
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Global Offset readout above left side of bar + slider
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy((-4).dp)
        ) {
          Text(
            text = "Global: ${formatOffsetMs(session.globalOffsetMs)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .padding(top = 2.dp)
              .testTag("global_offset_badge")
          )

          Slider(
            value = session.globalOffsetMs.toFloat(),
            onValueChange = { raw ->
              val snapped = ((raw / 250f).roundToLong()) * 250L
              onGlobalOffsetChanged(snapped)
            },
            valueRange = OverlaySettings.MIN_OFFSET_MS.toFloat()..OverlaySettings.MAX_OFFSET_MS.toFloat(),
            modifier = Modifier
              .fillMaxWidth()
              .height(24.dp)
              .testTag("timeline_offset_slider"),
            colors = SliderDefaults.colors(
              thumbColor = MaterialTheme.colorScheme.secondary,
              activeTrackColor = MaterialTheme.colorScheme.secondary,
              inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
            )
          )
        }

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

    // 2. Centered Lyrics Lines Card (active line locked in the exact middle with equal lines before/after)
    val lyricsResult = session.lyricsResult
    val lines = lyricsResult?.lines.orEmpty()
    if (lines.isNotEmpty()) {
      val artistTitleHeader = run {
        val artist = session.currentTrack?.artist?.trim().orEmpty()
          .ifBlank { lyricsResult?.artistName?.trim().orEmpty() }
        val title = session.currentTrack?.title?.trim().orEmpty()
          .ifBlank { lyricsResult?.trackName?.trim().orEmpty() }
        when {
          title.isNotBlank() && artist.isNotBlank() -> "$title - $artist"
          title.isNotBlank() -> title
          else -> artist
        }
      }
      CenteredSyncedLinesCard(
        lines = lines,
        sourceName = lyricsResult?.provider?.label,
        isSynced = lyricsResult?.isSynced == true,
        activeIndex = session.activeLineIndex,
        halfWindow = settings.syncedLinesHalfWindow,
        titleSizeSp = settings.titleSizeSp,
        syncGlobalOffsetWithLines = settings.syncGlobalOffsetWithLines,
        artistTitleHeader = artistTitleHeader,
        showArtistTitleFirstLine = settings.showArtistTitleFirstLineInSyncedLines,
        onHalfWindowChanged = onSyncedLinesHalfWindowChanged,
        onShowArtistTitleFirstLineChanged = onShowArtistTitleFirstLineInSyncedLinesChanged,
        onSyncGlobalOffsetWithLinesChanged = onSyncGlobalOffsetWithLinesChanged,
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
      onConfigChanged = onUpdateExtractionConfig,
      onSaveRule = onSaveExtractionRule,
      onApplyRule = onApplyExtractionRule,
      onDeleteRule = onDeleteExtractionRule
    )

    // 5. Prioritized & Toggleable Lyrics Sources Card (LRCLIB, Unison, lrcmux)
    LyricsSourcesCard(
      orderedProviders = settings.orderedProviders(),
      enabledKeys = settings.enabledProviders,
      onToggleProvider = onToggleProvider,
      onMoveProvider = onMoveProvider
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
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
              .height(28.dp)
              .testTag("refresh_notifications_button"),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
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
          shape = RoundedCornerShape(9.dp),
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
              modifier = Modifier.height(28.dp),
              shape = RoundedCornerShape(8.dp),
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
    shape = RoundedCornerShape(9.dp),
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
        shape = RoundedCornerShape(6.dp)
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
  sourceName: String?,
  isSynced: Boolean,
  activeIndex: Int,
  halfWindow: Int,
  titleSizeSp: Float,
  syncGlobalOffsetWithLines: Boolean,
  artistTitleHeader: String,
  showArtistTitleFirstLine: Boolean,
  onHalfWindowChanged: (Int) -> Unit,
  onShowArtistTitleFirstLineChanged: (Boolean) -> Unit,
  onSyncGlobalOffsetWithLinesChanged: (Boolean) -> Unit,
  onLineTapped: (Long) -> Unit
) {
  val safeHalfWindow = halfWindow.coerceIn(
    OverlaySettings.MIN_SYNCED_HALF_WINDOW,
    OverlaySettings.MAX_SYNCED_HALF_WINDOW
  )
  val safeTextSizeSp = titleSizeSp.coerceIn(OverlaySettings.MIN_FONT_SP, OverlaySettings.MAX_FONT_SP)
  val rowMinHeightDp = (safeTextSizeSp * 1.45f).dp.coerceAtLeast(22.dp)
  val centerIdx = activeIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
  var windowMenuExpanded by remember { mutableStateOf(false) }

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
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        val statusColor = if (isSynced) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
        val headerText = buildAnnotatedString {
          append(sourceName ?: "Lyrics")
          if (sourceName != null) {
            withStyle(SpanStyle(color = statusColor, fontWeight = FontWeight.Normal)) {
              append(if (isSynced) " • Synced" else " • Plain")
            }
          }
        }
        Text(
          text = headerText,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )

        Box {
          OutlinedButton(
            onClick = { windowMenuExpanded = true },
            modifier = Modifier
              .height(24.dp)
              .testTag("synced_lines_window_dropdown"),
            shape = RoundedCornerShape(7.dp),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
          ) {
            Text(
              text = "±$safeHalfWindow",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
              painter = painterResource(R.drawable.ic_arrow_down),
              contentDescription = "Lines before and after current line",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(13.dp)
            )
          }

          DropdownMenu(
            expanded = windowMenuExpanded,
            onDismissRequest = { windowMenuExpanded = false }
          ) {
            for (count in OverlaySettings.MIN_SYNCED_HALF_WINDOW..OverlaySettings.MAX_SYNCED_HALF_WINDOW) {
              DropdownMenuItem(
                text = {
                  Text(
                    text = "±$count ${if (count == 1) "line" else "lines"}",
                    style = MaterialTheme.typography.labelMedium
                  )
                },
                trailingIcon = if (count == safeHalfWindow) {
                  {
                    Icon(
                      painter = painterResource(R.drawable.ic_check),
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(14.dp)
                    )
                  }
                } else {
                  null
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                onClick = {
                  windowMenuExpanded = false
                  onHalfWindowChanged(count)
                },
                modifier = Modifier
                  .height(30.dp)
                  .testTag("synced_lines_window_option_$count")
              )
            }
          }
        }

        FilledTonalButton(
          onClick = { onShowArtistTitleFirstLineChanged(!showArtistTitleFirstLine) },
          modifier = Modifier
            .height(24.dp)
            .testTag("show_artist_title_toggle"),
          shape = RoundedCornerShape(7.dp),
          contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
          border = if (showArtistTitleFirstLine) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f))
          } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
          },
          colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (showArtistTitleFirstLine) {
              MaterialTheme.colorScheme.secondaryContainer
            } else {
              MaterialTheme.colorScheme.surfaceVariant
            },
            contentColor = if (showArtistTitleFirstLine) {
              MaterialTheme.colorScheme.secondary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            }
          )
        ) {
          Text(
            text = "Title - Artist",
            style = MaterialTheme.typography.labelSmall.copy(
              fontWeight = if (showArtistTitleFirstLine) FontWeight.SemiBold else FontWeight.Medium
            ),
            maxLines = 1,
            softWrap = false
          )
        }

        FilledTonalButton(
          onClick = { onSyncGlobalOffsetWithLinesChanged(!syncGlobalOffsetWithLines) },
          modifier = Modifier
            .height(24.dp)
            .testTag("sync_global_offset_toggle"),
          shape = RoundedCornerShape(7.dp),
          contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
          border = if (syncGlobalOffsetWithLines) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f))
          } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
          },
          colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = if (syncGlobalOffsetWithLines) {
              MaterialTheme.colorScheme.secondaryContainer
            } else {
              MaterialTheme.colorScheme.surfaceVariant
            },
            contentColor = if (syncGlobalOffsetWithLines) {
              MaterialTheme.colorScheme.secondary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            }
          )
        ) {
          Text(
            text = "Sync Global Offset",
            style = MaterialTheme.typography.labelSmall.copy(
              fontWeight = if (syncGlobalOffsetWithLines) FontWeight.SemiBold else FontWeight.Medium
            ),
            maxLines = 1,
            softWrap = false
          )
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outline)

      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp)
      ) {
        if (showArtistTitleFirstLine && artistTitleHeader.isNotBlank()) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = rowMinHeightDp)
              .padding(horizontal = 8.dp, vertical = 2.dp)
              .testTag("synced_line_artist_title_header"),
            contentAlignment = Alignment.CenterStart
          ) {
            Text(
              text = artistTitleHeader,
              style = MaterialTheme.typography.bodyLarge.copy(
                fontFamily = RobotoCondensedFontFamily,
                fontSize = safeTextSizeSp.sp,
                lineHeight = (safeTextSizeSp * 1.25f).sp,
                fontWeight = FontWeight.SemiBold
              ),
              color = MaterialTheme.colorScheme.secondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
        }

        for (offset in -safeHalfWindow..safeHalfWindow) {
          val lineIdx = centerIdx + offset
          val line = lines.getOrNull(lineIdx)
          val isCenter = offset == 0

          if (line == null) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(rowMinHeightDp)
            )
          } else {
            Surface(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = rowMinHeightDp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { onLineTapped(line.timeMs) }
                .testTag(if (isCenter) "synced_line_center" else "synced_line_offset_$offset"),
              shape = RoundedCornerShape(8.dp),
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
                  .padding(horizontal = 8.dp, vertical = 2.dp),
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
                    fontSize = safeTextSizeSp.sp,
                    lineHeight = (safeTextSizeSp * 1.25f).sp,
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
}

@Composable
private fun OffsetNudgeChip(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true
) {
  FilledTonalButton(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.height(30.dp),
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
      maxLines = 1,
      softWrap = false
    )
  }
}

@Composable
private fun TransportIconButton(
  iconRes: Int,
  contentDescription: String,
  enabled: Boolean,
  emphasized: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  IconButton(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier
  ) {
    Surface(
      modifier = Modifier.size(if (emphasized) 26.dp else 22.dp),
      shape = CircleShape,
      color = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        emphasized -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
      }
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          painter = painterResource(iconRes),
          contentDescription = contentDescription,
          tint = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            emphasized -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
          },
          modifier = Modifier.size(if (emphasized) 15.dp else 13.dp)
        )
      }
    }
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
