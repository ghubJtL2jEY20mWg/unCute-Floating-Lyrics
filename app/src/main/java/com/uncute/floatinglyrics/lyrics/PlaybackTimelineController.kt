package com.uncute.floatinglyrics.lyrics

import android.os.SystemClock
import com.uncute.floatinglyrics.data.OverlaySettings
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
  val rawMediaBundle: RawMetadataBundle = RawMetadataBundle(),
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
  val activeNotificationPackage: String? = null,
  val canRemoteSeek: Boolean = false,
  val canPlayPauseRemote: Boolean = false,
  val canSkipPrevious: Boolean = false,
  val canSkipNext: Boolean = false,
  val prefersRemoteStop: Boolean = false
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

  private val _autoMatchedConfig = MutableStateFlow<ExtractionConfig?>(null)
  val autoMatchedConfig: StateFlow<ExtractionConfig?> = _autoMatchedConfig.asStateFlow()

  private var orderedEnabledProviders: List<LyricsProvider> = LyricsProvider.DEFAULT_ORDER
  private var lineCount: Int = 2
  private var activeLineRow: Int = 1
  private var globalOffsetMs: Long = 0L
  private var selectedNotificationPackage: String = ""
  private var extractionConfig: ExtractionConfig = ExtractionConfig()
  private var savedRules: List<SavedExtractionRule> = emptyList()
  private var lastRuleMatchedPackage: String? = null
  private var lastRuleMatchedByRule: Boolean = false

  // Tracks the identity of the currently playing external media item (both raw notification/broadcast
  // key and extracted artist|title key) so a manual search selection stays active across both
  // NotificationListener updates and media broadcasts until the external player actually changes songs.
  private val manualOverrideTracker = ManualOverrideTracker()

  // Monotonic clock / interpolated session position state
  private var basePositionMs: Long = 0L
  private var baseRealtimeMs: Long = 0L
  private var playbackSpeed: Float = 1f
  private var trackDurationMs: Long = 0L
  private var syncClockMode: SyncClockMode = SyncClockMode.TRACK_CHANGE_TIMER

  private var tickerJob: Job? = null
  private var fetchJob: Job? = null

  fun consumeAutoMatchedConfig() {
    _autoMatchedConfig.value = null
  }

  fun applySettings(settings: OverlaySettings) {
    val nextProviders = settings.orderedEnabledProviders()
    val providersChanged = orderedEnabledProviders != nextProviders
    val selectedPkgChanged = selectedNotificationPackage != settings.selectedNotificationPackage
    val extractionChanged = extractionConfig != settings.extraction
    val rulesChanged = savedRules != settings.savedRules

    orderedEnabledProviders = nextProviders
    lineCount = settings.lineCount.coerceIn(OverlaySettings.MIN_LINES, OverlaySettings.MAX_LINES)
    activeLineRow = settings.activeLineRow.coerceIn(1, lineCount)
    globalOffsetMs = settings.timelineOffsetMs
    selectedNotificationPackage = settings.selectedNotificationPackage
    extractionConfig = settings.extraction
    savedRules = settings.savedRules

    _state.update { current ->
      recomputeDisplayLines(current.copy(globalOffsetMs = globalOffsetMs))
    }

    if ((selectedPkgChanged || extractionChanged || rulesChanged) && _state.value.detectedNotifications.isNotEmpty()) {
      applySelectedNotificationSource(
        sources = _state.value.detectedNotifications,
        forceReapplyExtraction = extractionChanged,
        allowRuleSwitch = selectedPkgChanged || rulesChanged
      )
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

  fun shutdown() {
    fetchJob?.cancel()
    fetchJob = null
    stopTicker()
    _state.update { it.copy(overlayRunning = false, isPlaying = false) }
  }

  fun onNotificationSourcesUpdated(sources: List<DetectedNotificationSource>) {
    _state.update { it.copy(detectedNotifications = sources) }
    applySelectedNotificationSource(sources, forceReapplyExtraction = false, allowRuleSwitch = true)
  }

  private fun applySelectedNotificationSource(
    sources: List<DetectedNotificationSource>,
    forceReapplyExtraction: Boolean = false,
    allowRuleSwitch: Boolean = true
  ) {
    val chosen = if (selectedNotificationPackage.isNotBlank()) {
      sources.firstOrNull { it.packageName == selectedNotificationPackage }
    } else {
      sources.firstOrNull { it.isPlaying && (it.rawTitle.isNotBlank() || it.rawArtist.isNotBlank()) }
        ?: sources.firstOrNull { it.rawTitle.isNotBlank() || it.rawArtist.isNotBlank() }
    }

    val rawBundle = if (chosen != null) {
      RawMetadataBundle(
        sourceLabel = chosen.appLabel,
        sourcePackage = chosen.packageName,
        rawTitle = chosen.rawTitle,
        rawText = chosen.rawArtist,
        rawSubText = chosen.rawSubText.ifBlank { chosen.album }
      )
    } else {
      RawMetadataBundle()
    }

    _state.update {
      it.copy(
        activeNotificationPackage = chosen?.packageName,
        rawMediaTitle = chosen?.rawTitle.orEmpty(),
        rawMediaArtist = chosen?.rawArtist.orEmpty(),
        rawMediaBundle = rawBundle,
        canRemoteSeek = chosen?.canRemoteSeek == true,
        canPlayPauseRemote = chosen?.canPlayPause == true,
        canSkipPrevious = chosen?.canSkipPrevious == true,
        canSkipNext = chosen?.canSkipNext == true,
        prefersRemoteStop = chosen?.prefersStop == true
      )
    }

    if (chosen == null || (chosen.rawTitle.isBlank() && chosen.rawArtist.isBlank())) return

    // Per-package saved rule matching when switching packages or updating rules
    val packageChanged = chosen.packageName != lastRuleMatchedPackage
    if (allowRuleSwitch && (packageChanged || savedRules.isNotEmpty() && lastRuleMatchedPackage == null)) {
      lastRuleMatchedPackage = chosen.packageName
      val matchedRule = MetadataExtractor.matchRule(rawBundle, savedRules)
      if (matchedRule != null) {
        lastRuleMatchedByRule = true
        if (matchedRule.config != extractionConfig) {
          extractionConfig = matchedRule.config
          _autoMatchedConfig.value = matchedRule.config
        }
      } else if (packageChanged && lastRuleMatchedByRule) {
        lastRuleMatchedByRule = false
        val defaultConfig = ExtractionConfig()
        if (extractionConfig != defaultConfig) {
          extractionConfig = defaultConfig
          _autoMatchedConfig.value = defaultConfig
        }
      }
    }

    val extracted = MetadataExtractor.extract(rawBundle, extractionConfig)
    if (extracted.cleanTitle.isBlank() && extracted.cleanArtist.isBlank()) return

    val incomingTrack = TrackMetadata(
      title = extracted.cleanTitle.ifBlank { chosen.rawTitle.ifBlank { chosen.rawArtist } },
      artist = extracted.cleanArtist,
      album = chosen.album,
      durationMs = chosen.durationMs,
      detectedFrom = chosen.appLabel
    )

    val incomingMediaKey =
      ManualOverrideTracker.buildMediaKey(chosen.packageName, chosen.rawTitle, chosen.rawArtist)
    val isManualOverrideActive = !forceReapplyExtraction && manualOverrideTracker.onExternalMediaDetected(
      mediaKey = incomingMediaKey,
      extractedTrackKey = incomingTrack.normalizedKey
    )

    val currentTrack = _state.value.currentTrack
    val isSameTrack = isManualOverrideActive ||
      (currentTrack != null && currentTrack.normalizedKey == incomingTrack.normalizedKey)
    val hasValidDurationSync = chosen.durationMs > 0L && chosen.positionMs >= 0L

    if (!isSameTrack) {
      // A genuinely new song started — clear any manual search override
      manualOverrideTracker.clearOverride()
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
    val incomingBroadcastKey =
      ManualOverrideTracker.buildMediaKey("broadcast", track.title, track.artist)

    val rawBundle = RawMetadataBundle(
      sourceLabel = track.detectedFrom,
      sourcePackage = "",
      rawTitle = track.title,
      rawText = track.artist,
      rawSubText = track.album
    )
    val effectiveConfig = MetadataExtractor.matchRule(rawBundle, savedRules)?.config ?: extractionConfig
    val extracted = MetadataExtractor.extract(rawBundle, effectiveConfig)
    val resolvedTrack = track.copy(
      title = extracted.cleanTitle.ifBlank { track.title },
      artist = extracted.cleanArtist
    )

    val isManualOverrideActive = manualOverrideTracker.onExternalMediaDetected(
      mediaKey = incomingBroadcastKey,
      extractedTrackKey = resolvedTrack.normalizedKey
    )
    val current = _state.value.currentTrack
    if (isManualOverrideActive ||
      (current != null && current.normalizedKey == resolvedTrack.normalizedKey && _state.value.lyricsResult != null)
    ) {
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

    manualOverrideTracker.clearOverride()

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
          rawMediaBundle = rawBundle,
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

    val currentState = _state.value
    val hasActiveExternalTrack = currentState.currentTrack != null && manualOverrideTracker.hasDetectedExternalMedia
    // Pin this manual lyrics selection to the currently playing external song so incoming
    // notification/session/broadcast updates don't overwrite it until the song actually changes.
    manualOverrideTracker.pinCurrentExternalMedia()

    val resultDurationMs = ((result.durationSec ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
    val preservedElapsedMs = if (hasActiveExternalTrack) {
      computeCurrentElapsedMs(currentState.isPlaying)
    } else {
      0L
    }

    if (hasActiveExternalTrack) {
      if (trackDurationMs <= 0L && resultDurationMs > 0L) {
        trackDurationMs = resultDurationMs
      }
      basePositionMs = if (trackDurationMs > 0L && preservedElapsedMs >= trackDurationMs) {
        0L
      } else {
        preservedElapsedMs.coerceAtLeast(0L)
      }
      baseRealtimeMs = SystemClock.elapsedRealtime()
    } else {
      trackDurationMs = resultDurationMs
      syncClockMode = if (trackDurationMs > 0L) SyncClockMode.DURATION_SYNC else SyncClockMode.TRACK_CHANGE_TIMER
      basePositionMs = 0L
      baseRealtimeMs = SystemClock.elapsedRealtime()
      playbackSpeed = 1f
    }

    val shouldPlay = if (hasActiveExternalTrack) currentState.isPlaying else autoPlay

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
          isPlaying = shouldPlay,
          elapsedMs = basePositionMs,
          durationMs = trackDurationMs,
          syncClockMode = syncClockMode,
          activeLineIndex = -1
        )
      )
    }

    if (shouldPlay) startTicker() else stopTicker()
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

  fun seekTo(targetMs: Long): Long {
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
    return safeMs
  }

  fun nudgePosition(deltaMs: Long): Long? {
    if (_state.value.currentTrack == null) return null
    val currentMs = computeCurrentElapsedMs(_state.value.isPlaying)
    return seekTo(currentMs + deltaMs)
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

/**
 * Pure-Kotlin helper that tracks the currently detected external media item and pins a manual
 * lyrics selection against both raw media keys (NotificationListener/Broadcast) and extracted
 * normalized track keys so repeat updates never overwrite manually chosen lyrics.
 */
internal class ManualOverrideTracker {
  private var lastDetectedMediaKey: String? = null
  private var lastDetectedTrackKey: String? = null
  private var pinnedMediaKey: String? = null
  private var pinnedTrackKey: String? = null

  val hasDetectedExternalMedia: Boolean
    get() = lastDetectedMediaKey != null || lastDetectedTrackKey != null

  fun onExternalMediaDetected(mediaKey: String, extractedTrackKey: String): Boolean {
    lastDetectedMediaKey = mediaKey
    lastDetectedTrackKey = extractedTrackKey

    val matchesPinnedMedia = pinnedMediaKey != null && pinnedMediaKey == mediaKey
    val matchesPinnedTrack = pinnedTrackKey != null &&
      extractedTrackKey.isNotBlank() &&
      pinnedTrackKey == extractedTrackKey
    return matchesPinnedMedia || matchesPinnedTrack
  }

  fun pinCurrentExternalMedia() {
    pinnedMediaKey = lastDetectedMediaKey
    pinnedTrackKey = lastDetectedTrackKey
  }

  fun clearOverride() {
    pinnedMediaKey = null
    pinnedTrackKey = null
  }

  companion object {
    fun buildMediaKey(sourceId: String, rawTitle: String, rawArtist: String): String =
      "${sourceId.trim().lowercase()}|${rawTitle.trim().lowercase()}|${rawArtist.trim().lowercase()}"
  }
}
