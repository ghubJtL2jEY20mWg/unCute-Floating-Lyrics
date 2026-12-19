package com.uncute.floatinglyrics.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.uncute.floatinglyrics.data.OverlaySettings
import com.uncute.floatinglyrics.data.OverlayTextAlign
import com.uncute.floatinglyrics.data.SettingsRepository
import com.uncute.floatinglyrics.lyrics.ExtractionConfig
import com.uncute.floatinglyrics.lyrics.LyricsProvider
import com.uncute.floatinglyrics.lyrics.LyricsResult
import com.uncute.floatinglyrics.lyrics.LyricsSessionState
import com.uncute.floatinglyrics.lyrics.PlaybackTimelineController
import com.uncute.floatinglyrics.lyrics.SavedExtractionRule
import com.uncute.floatinglyrics.media.LyricsNotificationListener
import com.uncute.floatinglyrics.overlay.DisplayMetricsHelper
import com.uncute.floatinglyrics.overlay.LyricsOverlayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val repository = SettingsRepository(application.applicationContext)

  val settings: StateFlow<OverlaySettings> = repository.settingsFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = OverlaySettings()
  )

  val session: StateFlow<LyricsSessionState> = PlaybackTimelineController.state

  private val _searchResults = MutableStateFlow<List<LyricsResult>>(emptyList())
  val searchResults: StateFlow<List<LyricsResult>> = _searchResults.asStateFlow()

  private val _isSearching = MutableStateFlow(false)
  val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

  private val _searchMessage = MutableStateFlow<String?>(null)
  val searchMessage: StateFlow<String?> = _searchMessage.asStateFlow()

  private val _snackbarMessage = MutableStateFlow<String?>(null)
  val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

  init {
    viewModelScope.launch {
      repository.settingsFlow.collect { latest ->
        PlaybackTimelineController.applySettings(latest)
      }
    }
    viewModelScope.launch {
      PlaybackTimelineController.autoMatchedConfig.collect { matched ->
        if (matched != null) {
          PlaybackTimelineController.consumeAutoMatchedConfig()
          repository.updateExtractionConfig(matched)
        }
      }
    }
  }

  fun clearSnackbar() {
    _snackbarMessage.value = null
  }

  fun startOverlay() {
    LyricsOverlayService.start(getApplication())
  }

  fun stopOverlay() {
    LyricsOverlayService.stop(getApplication())
  }

  fun exitApp() {
    LyricsOverlayService.exitApp(getApplication())
  }

  fun refreshNotificationSources() {
    LyricsNotificationListener.requestRefresh()
  }

  fun selectNotificationSource(packageName: String) = viewModelScope.launch {
    repository.updateSelectedNotificationPackage(packageName)
    LyricsNotificationListener.requestRefresh()
  }

  fun updateOpacity(percent: Int) = viewModelScope.launch {
    repository.updateOpacity(percent)
  }

  fun updateCornerRadius(dp: Int) = viewModelScope.launch {
    repository.updateCornerRadius(dp)
  }

  fun updateTitleSize(sp: Float) = viewModelScope.launch {
    repository.updateTitleSize(sp)
  }

  fun updateWidth(widthDp: Int, maxWidthDp: Int) = viewModelScope.launch {
    repository.updateWidth(widthDp, maxWidthDp)
  }

  fun updateHeight(heightDp: Int) = viewModelScope.launch {
    repository.updateHeight(heightDp)
  }

  fun updateTextAlign(align: OverlayTextAlign) = viewModelScope.launch {
    repository.updateTextAlign(align)
  }

  fun updateClickThrough(enabled: Boolean) = viewModelScope.launch {
    repository.updateClickThrough(enabled)
  }

  fun updateShowTitleArtistFirstLine(enabled: Boolean) = viewModelScope.launch {
    repository.updateShowTitleArtistFirstLine(enabled)
  }

  fun updateLineCount(lines: Int) = viewModelScope.launch {
    repository.updateLineCount(lines)
  }

  fun updateActiveLineRow(row: Int) = viewModelScope.launch {
    repository.updateActiveLineRow(row)
  }

  fun centerHorizontally() = viewModelScope.launch {
    val ctx = getApplication<Application>()
    val display = DisplayMetricsHelper.getDisplayBounds(ctx)
    val clamped = settings.value.clamped(display.widthDp)
    val widthPx = DisplayMetricsHelper.dpToPx(ctx, clamped.widthDp.toFloat())
    val centeredX = ((display.widthPx - widthPx) / 2).coerceAtLeast(0)
    repository.centerHorizontally(centeredX)
    _snackbarMessage.value = "Overlay centered horizontally"
  }

  fun toggleProvider(provider: LyricsProvider) = viewModelScope.launch {
    val current = settings.value
    val nextEnabled = current.enabledProviders.toMutableSet()
    if (provider.key in nextEnabled) {
      if (nextEnabled.size <= 1) {
        _snackbarMessage.value = "Keep at least one lyrics source enabled"
        return@launch
      }
      nextEnabled.remove(provider.key)
    } else {
      nextEnabled.add(provider.key)
    }
    repository.updateProviders(current.providerOrder, nextEnabled)
  }

  fun moveProvider(provider: LyricsProvider, delta: Int) = viewModelScope.launch {
    val current = settings.value
    val list = current.orderedProviders().map { it.key }.toMutableList()
    val idx = list.indexOf(provider.key)
    val targetIdx = idx + delta
    if (idx < 0 || targetIdx !in list.indices) return@launch
    list.removeAt(idx)
    list.add(targetIdx, provider.key)
    repository.updateProviders(list, current.enabledProviders)
  }

  fun updateExtractionConfig(config: ExtractionConfig) = viewModelScope.launch {
    repository.updateExtractionConfig(config)
  }

  fun saveExtractionRule(name: String, sourceFilter: String, config: ExtractionConfig) = viewModelScope.launch {
    val cleanName = name.trim().ifBlank { "Saved Rule" }
    val cleanFilter = sourceFilter.trim()
    val existing = settings.value.savedRules.toMutableList()
    val existingIdx = existing.indexOfFirst {
      it.sourceFilter.trim().equals(cleanFilter, ignoreCase = true)
    }
    val newRule = SavedExtractionRule(
      id = if (existingIdx >= 0) existing[existingIdx].id else "rule_${System.currentTimeMillis()}",
      name = cleanName,
      sourceFilter = cleanFilter,
      config = config,
      enabled = true
    )
    if (existingIdx >= 0) {
      existing[existingIdx] = newRule
    } else {
      existing.add(0, newRule)
    }
    repository.updateSavedRules(existing)
    repository.updateExtractionConfig(config)
    _snackbarMessage.value = "Saved rule: $cleanName"
  }

  fun applyExtractionRule(rule: SavedExtractionRule) = viewModelScope.launch {
    repository.updateExtractionConfig(rule.config)
    _snackbarMessage.value = "Applied rule: ${rule.name}"
  }

  fun deleteExtractionRule(ruleId: String) = viewModelScope.launch {
    val updated = settings.value.savedRules.filterNot { it.id == ruleId }
    repository.updateSavedRules(updated)
    _snackbarMessage.value = "Deleted saved rule"
  }

  fun updateGlobalOffset(offsetMs: Long) {
    val clamped = offsetMs.coerceIn(OverlaySettings.MIN_OFFSET_MS, OverlaySettings.MAX_OFFSET_MS)
    PlaybackTimelineController.setGlobalOffsetImmediate(clamped)
    viewModelScope.launch {
      repository.updateTimelineOffset(clamped)
    }
  }

  fun nudgeGlobalOffset(deltaMs: Long) {
    val next = (session.value.globalOffsetMs + deltaMs)
      .coerceIn(OverlaySettings.MIN_OFFSET_MS, OverlaySettings.MAX_OFFSET_MS)
    updateGlobalOffset(next)
  }

  fun updateSyncGlobalOffsetWithLines(enabled: Boolean) = viewModelScope.launch {
    repository.updateSyncGlobalOffsetWithLines(enabled)
  }

  fun updateSyncedLinesHalfWindow(count: Int) = viewModelScope.launch {
    repository.updateSyncedLinesHalfWindow(count)
  }

  fun updateShowArtistTitleFirstLineInSyncedLines(enabled: Boolean) = viewModelScope.launch {
    repository.updateShowArtistTitleFirstLineInSyncedLines(enabled)
  }

  fun onSyncedLineTapped(lineTimeMs: Long) {
    val currentSettings = settings.value
    if (currentSettings.syncGlobalOffsetWithLines) {
      val elapsed = session.value.elapsedMs
      val desiredOffset = lineTimeMs - elapsed
      val clampedOffset = desiredOffset.coerceIn(OverlaySettings.MIN_OFFSET_MS, OverlaySettings.MAX_OFFSET_MS)
      updateGlobalOffset(clampedOffset)
      if (desiredOffset != clampedOffset) {
        PlaybackTimelineController.seekTo((lineTimeMs - clampedOffset).coerceAtLeast(0L))
      }
    } else {
      val targetClock = (lineTimeMs - currentSettings.timelineOffsetMs).coerceAtLeast(0L)
      PlaybackTimelineController.seekTo(targetClock)
    }
  }

  fun togglePlayPause() {
    val current = session.value
    if (current.canPlayPauseRemote) {
      LyricsNotificationListener.togglePlayPause(
        packageName = current.activeNotificationPackage,
        fallbackIsPlaying = current.isPlaying
      )
    }
    PlaybackTimelineController.togglePlayPause()
  }

  fun skipToPrevious() {
    LyricsNotificationListener.skipToPrevious(session.value.activeNotificationPackage)
  }

  fun skipToNext() {
    LyricsNotificationListener.skipToNext(session.value.activeNotificationPackage)
  }

  fun restartSongTimer() {
    PlaybackTimelineController.restartSongTimer()
  }

  fun seekPreview(ms: Long) {
    PlaybackTimelineController.seekTo(ms)
  }

  fun seekCommit(ms: Long) {
    val clampedMs = PlaybackTimelineController.seekTo(ms)
    val current = session.value
    if (current.canRemoteSeek) {
      LyricsNotificationListener.seekTo(current.activeNotificationPackage, clampedMs)
    }
  }

  fun seekTo(ms: Long) {
    seekCommit(ms)
  }

  fun nudgePlaybackPosition(deltaMs: Long) {
    val targetMs = PlaybackTimelineController.nudgePosition(deltaMs) ?: return
    val current = session.value
    if (current.canRemoteSeek) {
      LyricsNotificationListener.seekTo(current.activeNotificationPackage, targetMs)
    }
  }

  fun searchTracks(title: String, artist: String) {
    if (title.isBlank() && artist.isBlank()) {
      _searchMessage.value = "Enter an artist or track title"
      return
    }
    viewModelScope.launch {
      _isSearching.value = true
      _searchMessage.value = null
      val results = PlaybackTimelineController.searchTracks(title, artist)
      _searchResults.value = results
      _isSearching.value = false
      if (results.isEmpty()) {
        _searchMessage.value = "No matches found on enabled lyrics sources"
      }
    }
  }

  fun selectSearchResult(result: LyricsResult) {
    PlaybackTimelineController.loadLyricsResult(result, detectedFrom = "Search", autoPlay = true)
    _snackbarMessage.value = "Loaded: ${result.trackName} (${result.provider.label})"
  }

  fun handleSharedText(sharedText: String) {
    PlaybackTimelineController.handleSharedText(sharedText)
    _snackbarMessage.value = "Loaded shared track — timer started at 0:00"
  }

  fun exportSettingsToUri(uri: Uri) {
    viewModelScope.launch {
      val result = withContext(Dispatchers.IO) {
        runCatching {
          val json = settings.value.toJsonString()
          getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
          } ?: error("Unable to open destination file")
        }
      }
      _snackbarMessage.value = if (result.isSuccess) {
        "Settings exported as JSON"
      } else {
        "Export failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
      }
    }
  }

  fun importSettingsFromUri(uri: Uri) {
    viewModelScope.launch {
      val ctx = getApplication<Application>()
      val maxWidthDp = DisplayMetricsHelper.getDisplayBounds(ctx).widthDp
      val parsed = withContext(Dispatchers.IO) {
        runCatching {
          val raw = ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText() } ?: error("Unable to read selected file")
          OverlaySettings.fromJsonString(raw, maxWidthDp).getOrThrow()
        }
      }
      if (parsed.isSuccess) {
        repository.saveAll(parsed.getOrThrow())
        _snackbarMessage.value = "Settings restored from JSON"
      } else {
        _snackbarMessage.value = "Restore failed: invalid settings file"
      }
    }
  }
}
