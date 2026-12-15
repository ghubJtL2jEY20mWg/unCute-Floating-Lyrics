package com.example.lyrics

import android.os.SystemClock
import com.example.data.OverlaySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class LyricsSessionState(
  val currentTrack: TrackMetadata? = null,
  val rawMediaTitle: String = "",
  val rawMediaArtist: String = "",
  val lyricsResult: LyricsResult? = null,
  val isLoadingLyrics: Boolean = false,
  val statusMessage: String? = null,
  val isPlaying: Boolean = false,
  val elapsedMs: Long = 0L,
  val durationMs: Long = 0L,
  val syncClockMode: SyncClockMode = SyncClockMode.TRACK_CHANGE_TIMER,
  val globalOffsetMs: Long = 0L,
  val activeLineIndex: Int = -1,
  val activeRowIndex: Int = 0,
  val displayLines: List<String> = emptyList(),
  val overlayRunning: Boolean = false,
  val detectedNotifications: List<DetectedNotificationSource> = emptyList(),
  val activeNotificationPackage: String? = null
) {
  val effectiveTimeMs: Long
    get() = (elapsedMs + globalOffsetMs).coerceAtLeast(0L)
}

/**
 * Shared single-process playback and lyrics sync controller.
 * - Uses duration & live MediaSession position when reported (> 0).
 * - Falls back to a track-change monotonic timer at 0:00 when no duration is available.
 * - Applies configurable MetadataExtractionConfig (Easy Split / Field + Regex) to media output.
 * - Queries enabled lyrics providers in user-configured priority order.
 */
object PlaybackTimelineController {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val lyricsRepository = LyricsRepository()

  private val _state = MutableStateFlow(LyricsSessionState())
  val state: StateFlow<LyricsSessionState> = _state.asStateFlow()

  private var orderedEnabledProviders: List<LyricsProvider> = LyricsProvider.DEFAULT_ORDER
  private var lineCount: Int = 2
  private var activeLineRow: Int = 1
  private var globalOffsetMs: Long = 0L
  private var selectedNotificationPackage: String = ""
  private var extractionConfig: MetadataExtractionConfig = MetadataExtractionConfig()

  // Monotonic clock / interpolated session position state
  private var basePositionMs: Long = 0L
  private var baseRealtimeMs: Long = 0L
  private var playbackSpeed: Float = 1f
  private var trackDurationMs: Long = 0L
  private var syncClockMode: SyncClockMode = SyncClockMode.TRACK_CHANGE_TIMER

  private var tickerJob: Job? = null
  private var fetchJob: Job? = null

  fun applySettings(settings: OverlaySettings) {
    val nextProviders = settings.orderedEnabledProviders()
    val providersChanged = orderedEnabledProviders != nextProviders
    val selectedPkgChanged = selectedNotificationPackage != settings.selectedNotificationPackage
    val extractionChanged = extractionConfig != settings.extraction

    orderedEnabledProviders = nextProviders
    lineCount = settings.lineCount.coerceIn(OverlaySettings.MIN_LINES, OverlaySettings.MAX_LINES)
    activeLineRow = settings.activeLineRow.coerceIn(1, lineCount)
    globalOffsetMs = settings.timelineOffsetMs
    selectedNotificationPackage = settings.selectedNotificationPackage
    extractionConfig = settings.extraction

    _state.update { current ->
      recomputeDisplayLines(current.copy(globalOffsetMs = globalOffsetMs))
    }

    if ((selectedPkgChanged || extractionChanged) && _state.value.detectedNotifications.isNotEmpty()) {
      applySelectedNotificationSource(_state.value.detectedNotifications)
    } else if (providersChanged && _state.value.currentTrack != null) {
      refetchCurrentTrack()
    }
  }

  fun setGlobalOffsetImmediate(offsetMs: Long) {
    val clamped = offsetMs.coerceIn(OverlaySettings.MIN_OFFSET_MS, OverlaySettings.MAX_OFFSET_MS)
    globalOffsetMs = clamped
    _state.update { current ->
      recomputeDisplayLines(current.copy(globalOffsetMs = clamped))
    }
  }

  fun setOverlayRunning(running: Boolean) {
    _state.update { it.copy(overlayRunning = running) }
  }

  fun onNotificationSourcesUpdated(sources: List<DetectedNotificationSource>) {
    _state.update { it.copy(detectedNotifications = sources) }
    applySelectedNotificationSource(sources)
  }

  private fun applySelectedNotificationSource(sources: List<DetectedNotificationSource>) {
    val chosen = if (selectedNotificationPackage.isNotBlank()) {
      sources.firstOrNull { it.packageName == selectedNotificationPackage }
    } else {
      sources.firstOrNull { it.isPlaying && (it.rawTitle.isNotBlank() || it.rawArtist.isNotBlank()) }
        ?: sources.firstOrNull { it.rawTitle.isNotBlank() || it.rawArtist.isNotBlank() }
    }

    _state.update {
      it.copy(
        activeNotificationPackage = chosen?.packageName,
        rawMediaTitle = chosen?.rawTitle.orEmpty(),
        rawMediaArtist = chosen?.rawArtist.orEmpty()
      )
    }

    if (chosen == null || (chosen.rawTitle.isBlank() && chosen.rawArtist.isBlank())) return

    val extracted = MetadataExtractor.extract(
      rawTitle = chosen.rawTitle,
      rawArtist = chosen.rawArtist,
      config = extractionConfig
    )
    if (extracted.title.isBlank() && extracted.artist.isBlank()) return

    val incomingTrack = TrackMetadata(
      title = extracted.title.ifBlank { chosen.rawTitle.ifBlank { chosen.rawArtist } },
      artist = extracted.artist,
      album = chosen.album,
      durationMs = chosen.durationMs,
      detectedFrom = chosen.appLabel
    )

    val currentTrack = _state.value.currentTrack
    val isSameTrack = currentTrack != null && currentTrack.normalizedKey == incomingTrack.normalizedKey
    val hasValidDurationSync = chosen.durationMs > 0L && chosen.positionMs >= 0L

    if (!isSameTrack) {
      trackDurationMs = chosen.durationMs.coerceAtLeast(0L)
      if (hasValidDurationSync) {
        syncClockMode = SyncClockMode.DURATION_SYNC
        basePositionMs = chosen.positionMs.coerceIn(0L, trackDurationMs)
        baseRealtimeMs = chosen.positionUpdateTimeMs.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()
        playbackSpeed = chosen.playbackSpeed.coerceAtLeast(0.25f)
      } else {
        syncClockMode = SyncClockMode.TRACK_CHANGE_TIMER
        basePositionMs = 0L
        baseRealtimeMs = SystemClock.elapsedRealtime()
        playbackSpeed = 1f
      }

      val nowPos = computeCurrentElapsedMs(chosen.isPlaying)
      _state.update {
        recomputeDisplayLines(
          it.copy(
            currentTrack = incomingTrack,
            lyricsResult = null,
            isLoadingLyrics = true,
            statusMessage = "Searching ${activeSourcesLabel()}…",
            isPlaying = chosen.isPlaying,
            elapsedMs = nowPos,
            durationMs = trackDurationMs,
            syncClockMode = syncClockMode,
            activeLineIndex = -1
          )
        )
      }
      if (chosen.isPlaying) startTicker() else stopTicker()
      fetchLyricsFor(incomingTrack)
    } else {
      if (hasValidDurationSync) {
        trackDurationMs = chosen.durationMs
        syncClockMode = SyncClockMode.DURATION_SYNC
        basePositionMs = chosen.positionMs.coerceIn(0L, trackDurationMs)
        baseRealtimeMs = chosen.positionUpdateTimeMs.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()
        playbackSpeed = chosen.playbackSpeed.coerceAtLeast(0.25f)
        val nowPos = computeCurrentElapsedMs(chosen.isPlaying)
        _state.update {
          recomputeDisplayLines(
            it.copy(
              isPlaying = chosen.isPlaying,
              elapsedMs = nowPos,
              durationMs = trackDurationMs,
              syncClockMode = syncClockMode
            )
          )
        }
        if (chosen.isPlaying) startTicker() else stopTicker()
      } else {
        onExternalPlaybackStateChanged(chosen.isPlaying)
      }
    }
  }

  fun onSongChanged(track: TrackMetadata, autoPlay: Boolean = true, initialPositionMs: Long = -1L) {
    val extracted = MetadataExtractor.extract(
      rawTitle = track.title,
      rawArtist = track.artist,
      config = extractionConfig
    )
    val resolvedTrack = track.copy(
      title = extracted.title.ifBlank { track.title },
      artist = extracted.artist
    )

    val current = _state.value.currentTrack
    if (current != null && current.normalizedKey == resolvedTrack.normalizedKey && _state.value.lyricsResult != null) {
      if (resolvedTrack.durationMs > 0L && initialPositionMs >= 0L) {
        trackDurationMs = resolvedTrack.durationMs
        syncClockMode = SyncClockMode.DURATION_SYNC
        basePositionMs = initialPositionMs.coerceIn(0L, trackDurationMs)
        baseRealtimeMs = SystemClock.elapsedRealtime()
        playbackSpeed = 1f
        _state.update {
          recomputeDisplayLines(
            it.copy(
              elapsedMs = basePositionMs,
              durationMs = trackDurationMs,
              syncClockMode = syncClockMode
            )
          )
        }
      }
      if (autoPlay && !_state.value.isPlaying) resume()
      return
    }

    trackDurationMs = resolvedTrack.durationMs.coerceAtLeast(0L)
    if (trackDurationMs > 0L && initialPositionMs >= 0L) {
      syncClockMode = SyncClockMode.DURATION_SYNC
      basePositionMs = initialPositionMs.coerceIn(0L, trackDurationMs)
    } else {
      syncClockMode = SyncClockMode.TRACK_CHANGE_TIMER
      basePositionMs = 0L
    }
    baseRealtimeMs = SystemClock.elapsedRealtime()
    playbackSpeed = 1f

    _state.update {
      recomputeDisplayLines(
        it.copy(
          currentTrack = resolvedTrack,
          rawMediaTitle = track.title,
          rawMediaArtist = track.artist,
          lyricsResult = null,
          isLoadingLyrics = true,
          statusMessage = "Searching ${activeSourcesLabel()}…",
          isPlaying = autoPlay,
          elapsedMs = basePositionMs,
          durationMs = trackDurationMs,
          syncClockMode = syncClockMode,
          activeLineIndex = -1
        )
      )
    }

    if (autoPlay) startTicker() else stopTicker()
    fetchLyricsFor(resolvedTrack)
  }

  fun loadLyricsResult(result: LyricsResult, detectedFrom: String = "Search", autoPlay: Boolean = true) {
    fetchJob?.cancel()
    trackDurationMs = ((result.durationSec ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
    syncClockMode = if (trackDurationMs > 0L) SyncClockMode.DURATION_SYNC else SyncClockMode.TRACK_CHANGE_TIMER
    basePositionMs = 0L
    baseRealtimeMs = SystemClock.elapsedRealtime()
    playbackSpeed = 1f

    val track = TrackMetadata(
      title = result.trackName,
      artist = result.artistName,
      album = result.albumName,
      durationMs = trackDurationMs,
      detectedFrom = detectedFrom
    )

    _state.update {
      recomputeDisplayLines(
        it.copy(
          currentTrack = track,
          lyricsResult = result,
          isLoadingLyrics = false,
          statusMessage = if (result.isSynced) {
            "Synced via ${result.provider.label}"
          } else {
            "Plain lyrics via ${result.provider.label}"
          },
          isPlaying = autoPlay,
          elapsedMs = 0L,
          durationMs = trackDurationMs,
          syncClockMode = syncClockMode,
          activeLineIndex = -1
        )
      )
    }

    if (autoPlay) startTicker() else stopTicker()
  }

  fun refetchCurrentTrack() {
    val track = _state.value.currentTrack ?: return
    _state.update {
      it.copy(
        isLoadingLyrics = true,
        statusMessage = "Searching ${activeSourcesLabel()}…"
      )
    }
    fetchLyricsFor(track)
  }

  fun onExternalPlaybackStateChanged(isPlaying: Boolean) {
    if (_state.value.currentTrack == null) return
    if (isPlaying) resume() else pause()
  }

  fun togglePlayPause() {
    if (_state.value.isPlaying) pause() else resume()
  }

  fun resume() {
    if (_state.value.isPlaying) return
    baseRealtimeMs = SystemClock.elapsedRealtime()
    _state.update { it.copy(isPlaying = true) }
    startTicker()
  }

  fun pause() {
    if (!_state.value.isPlaying) return
    basePositionMs = computeCurrentElapsedMs(isPlayingNow = true)
    stopTicker()
    _state.update {
      recomputeDisplayLines(it.copy(isPlaying = false, elapsedMs = basePositionMs))
    }
  }

  fun restartSongTimer() {
    basePositionMs = 0L
    baseRealtimeMs = SystemClock.elapsedRealtime()
    _state.update {
      recomputeDisplayLines(it.copy(elapsedMs = 0L, activeLineIndex = -1))
    }
  }

  fun seekTo(targetMs: Long) {
    val safeMs = if (trackDurationMs > 0L) {
      targetMs.coerceIn(0L, trackDurationMs)
    } else {
      targetMs.coerceAtLeast(0L)
    }
    basePositionMs = safeMs
    baseRealtimeMs = SystemClock.elapsedRealtime()
    _state.update {
      recomputeDisplayLines(it.copy(elapsedMs = safeMs))
    }
  }

  fun handleSharedText(sharedText: String) {
    val clean = sharedText
      .lineSequence()
      .map { it.trim() }
      .firstOrNull { it.isNotEmpty() && !it.startsWith("http", ignoreCase = true) }
      ?: return

    val byRegex = Regex("""^(.+?)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE)
    val track = byRegex.find(clean)?.let { match ->
      TrackMetadata(
        title = match.groupValues[1].trim(),
        artist = match.groupValues[2].trim(),
        detectedFrom = "Shared"
      )
    } ?: IcyRadioMonitor.parseArtistAndTitle(clean, detectedFrom = "Shared")
      ?: return

    onSongChanged(track, autoPlay = true)
  }

  suspend fun searchTracks(title: String, artist: String): List<LyricsResult> {
    return lyricsRepository.searchTracks(title, artist, orderedEnabledProviders)
  }

  private fun fetchLyricsFor(track: TrackMetadata) {
    fetchJob?.cancel()
    val providersSnapshot = orderedEnabledProviders
    fetchJob = scope.launch {
      val result = lyricsRepository.fetchLyrics(track, providersSnapshot)
      if (result != null) {
        if (trackDurationMs <= 0L && result.durationSec != null && result.durationSec > 0) {
          trackDurationMs = (result.durationSec * 1000.0).toLong()
        }
        _state.update {
          recomputeDisplayLines(
            it.copy(
              lyricsResult = result,
              isLoadingLyrics = false,
              durationMs = trackDurationMs,
              statusMessage = if (result.isSynced) {
                "Synced via ${result.provider.label}"
              } else {
                "Unsynced via ${result.provider.label}"
              }
            )
          )
        }
      } else {
        _state.update {
          recomputeDisplayLines(
            it.copy(
              lyricsResult = null,
              isLoadingLyrics = false,
              statusMessage = "No lyrics found on ${activeSourcesLabel()}"
            )
          )
        }
      }
    }
  }

  private fun startTicker() {
    if (tickerJob?.isActive == true) return
    tickerJob = scope.launch {
      while (isActive) {
        val nowElapsed = computeCurrentElapsedMs(isPlayingNow = _state.value.isPlaying)
        _state.update { current ->
          recomputeDisplayLines(current.copy(elapsedMs = nowElapsed))
        }
        delay(100L)
      }
    }
  }

  private fun stopTicker() {
    tickerJob?.cancel()
    tickerJob = null
  }

  private fun computeCurrentElapsedMs(isPlayingNow: Boolean): Long {
    val raw = if (isPlayingNow) {
      val delta = (SystemClock.elapsedRealtime() - baseRealtimeMs).coerceAtLeast(0L)
      basePositionMs + (delta * playbackSpeed).toLong()
    } else {
      basePositionMs
    }
    return if (trackDurationMs > 0L) raw.coerceIn(0L, trackDurationMs) else raw.coerceAtLeast(0L)
  }

  private fun recomputeDisplayLines(current: LyricsSessionState): LyricsSessionState {
    val track = current.currentTrack
    val lyrics = current.lyricsResult

    if (track == null) {
      return current.copy(
        activeLineIndex = -1,
        displayLines = listOf("unCute Floating Lyrics", "Waiting for song or radio track…")
      )
    }

    if (current.isLoadingLyrics) {
      return current.copy(
        activeLineIndex = -1,
        displayLines = listOf(track.title, track.artist.ifBlank { "Fetching lyrics…" })
      )
    }

    val allLines = lyrics?.lines.orEmpty()
    if (allLines.isEmpty()) {
      return current.copy(
        activeLineIndex = -1,
        displayLines = listOf(
          track.title,
          current.statusMessage ?: track.artist.ifBlank { "No lyrics found" }
        )
      )
    }

    val effectiveMs = (current.elapsedMs + current.globalOffsetMs).coerceAtLeast(0L)
    var activeIdx = -1
    for (i in allLines.indices) {
      if (allLines[i].timeMs <= effectiveMs) {
        activeIdx = i
      } else {
        break
      }
    }

    val visible: List<String>
    val resolvedActiveRowIndex: Int
    if (activeIdx < 0) {
      resolvedActiveRowIndex = 0
      visible = buildList {
        add(track.title)
        val previewCount = (lineCount - 1).coerceAtLeast(1)
        for (k in 0 until previewCount) {
          allLines.getOrNull(k)?.let { add(it.text) }
        }
      }.take(lineCount.coerceAtLeast(2))
    } else {
      val targetRowIdx = (activeLineRow - 1).coerceIn(0, (lineCount - 1).coerceAtLeast(0))
      resolvedActiveRowIndex = targetRowIdx
      visible = List(lineCount) { rowIdx ->
        val lyricIdx = activeIdx - targetRowIdx + rowIdx
        allLines.getOrNull(lyricIdx)?.text.orEmpty()
      }
    }

    return current.copy(
      activeLineIndex = activeIdx,
      activeRowIndex = resolvedActiveRowIndex,
      displayLines = visible
    )
  }

  private fun activeSourcesLabel(): String =
    orderedEnabledProviders.joinToString(", ") { it.label }
}
