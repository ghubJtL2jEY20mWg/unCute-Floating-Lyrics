package com.uncute.floatinglyrics.lyrics

enum class LyricsProvider(val key: String, val label: String) {
  LRCLIB("lrclib", "LRCLIB"),
  UNISON("unison", "Unison"),
  LRCMUX("lrcmux", "lrcmux");

  companion object {
    val DEFAULT_ORDER: List<LyricsProvider> = listOf(LRCLIB, UNISON, LRCMUX)
    val DEFAULT_ORDER_KEYS: List<String> = DEFAULT_ORDER.map { it.key }
    val DEFAULT_ENABLED_KEYS: Set<String> = DEFAULT_ORDER.map { it.key }.toSet()

    fun fromKey(key: String?): LyricsProvider? =
      entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) }

    fun normalizeOrder(keys: List<String>): List<LyricsProvider> {
      val ordered = keys.mapNotNull { fromKey(it) }.distinct().toMutableList()
      DEFAULT_ORDER.forEach { provider ->
        if (provider !in ordered) ordered.add(provider)
      }
      return ordered
    }
  }
}

enum class SyncClockMode(val badge: String) {
  DURATION_SYNC("DURATION SYNC"),
  TRACK_CHANGE_TIMER("TRACK-CHANGE CLOCK")
}

data class LyricLine(
  val timeMs: Long,
  val text: String
)

data class LyricsResult(
  val id: String,
  val trackName: String,
  val artistName: String,
  val albumName: String = "",
  val durationSec: Double? = null,
  val provider: LyricsProvider,
  val isSynced: Boolean,
  val lines: List<LyricLine>
)

data class TrackMetadata(
  val title: String,
  val artist: String,
  val album: String = "",
  val durationMs: Long = 0L,
  val detectedFrom: String = "Manual"
) {
  val normalizedKey: String
    get() = "${artist.trim().lowercase()}|${title.trim().lowercase()}"

  val displayHeader: String
    get() = if (artist.isNotBlank()) "$title — $artist" else title
}

data class DetectedNotificationSource(
  val id: String,
  val packageName: String,
  val appLabel: String,
  val rawTitle: String,
  val rawArtist: String,
  val rawSubText: String = "",
  val title: String,
  val artist: String,
  val album: String,
  val durationMs: Long,
  val positionMs: Long,
  val isPlaying: Boolean,
  val playbackSpeed: Float,
  val positionUpdateTimeMs: Long,
  val hasMediaSession: Boolean,
  val canRemoteSeek: Boolean = false,
  val canPlayPause: Boolean = false,
  val canSkipPrevious: Boolean = false,
  val canSkipNext: Boolean = false,
  val prefersStop: Boolean = false
) {
  val subtitlePreview: String
    get() = when {
      rawTitle.isNotBlank() && rawArtist.isNotBlank() -> "$rawTitle — $rawArtist"
      rawTitle.isNotBlank() -> rawTitle
      rawArtist.isNotBlank() -> rawArtist
      else -> "Active media output"
    }
}

sealed interface RadioMonitorStatus {
  data object Disconnected : RadioMonitorStatus
  data class Connecting(val url: String) : RadioMonitorStatus
  data class Connected(val stationName: String, val lastTitle: String?) : RadioMonitorStatus
  data class Error(val message: String) : RadioMonitorStatus
}
