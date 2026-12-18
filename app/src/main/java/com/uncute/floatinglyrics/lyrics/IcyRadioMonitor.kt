package com.uncute.floatinglyrics.lyrics

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Lightweight Shoutcast / Icecast ICY metadata reader.
 * Requests `Icy-MetaData: 1`, skips audio bytes between `icy-metaint` frames,
 * and parses live `StreamTitle='Artist - Title';` updates as soon as songs change.
 */
class IcyRadioMonitor(
  private val scope: CoroutineScope,
  private val onStatusChanged: (RadioMonitorStatus) -> Unit,
  private val onTrackDetected: (TrackMetadata) -> Unit
) {
  private val client = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(25, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

  private var monitorJob: Job? = null

  fun start(streamUrl: String) {
    val cleanUrl = streamUrl.trim()
    if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
      !cleanUrl.startsWith("https://", ignoreCase = true)
    ) {
      onStatusChanged(RadioMonitorStatus.Error("Enter a valid http:// or https:// stream URL"))
      return
    }

    stop()
    onStatusChanged(RadioMonitorStatus.Connecting(cleanUrl))

    monitorJob = scope.launch(Dispatchers.IO) {
      val request = Request.Builder()
        .url(cleanUrl)
        .header("Icy-MetaData", "1")
        .header("User-Agent", "FloatingLyrics/1.0 (ICY Metadata Reader)")
        .build()

      try {
        client.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            onStatusChanged(RadioMonitorStatus.Error("Stream returned HTTP ${response.code}"))
            return@launch
          }

          val stationName = response.header("icy-name")?.takeIf { it.isNotBlank() }
            ?: cleanUrl.substringAfter("://").substringBefore("/")
          val metaInt = response.header("icy-metaint")?.toIntOrNull()
          if (metaInt == null || metaInt <= 0) {
            onStatusChanged(
              RadioMonitorStatus.Error("Stream connected ($stationName) but does not broadcast ICY track metadata")
            )
            return@launch
          }

          onStatusChanged(RadioMonitorStatus.Connected(stationName = stationName, lastTitle = null))

          val input = response.body?.byteStream() ?: run {
            onStatusChanged(RadioMonitorStatus.Error("Empty stream body"))
            return@launch
          }

          readIcyLoop(input, metaInt, stationName)
        }
      } catch (e: Exception) {
        if (isActive) {
          onStatusChanged(RadioMonitorStatus.Error(e.message ?: "Radio monitor disconnected"))
        }
      }
    }
  }

  fun stop() {
    monitorJob?.cancel()
    monitorJob = null
    onStatusChanged(RadioMonitorStatus.Disconnected)
  }

  private fun CoroutineScope.readIcyLoop(
    input: InputStream,
    metaInt: Int,
    stationName: String
  ) {
    val skipBuffer = ByteArray(4096)
    var lastStreamTitle: String? = null

    while (isActive) {
      var remaining = metaInt
      while (remaining > 0 && isActive) {
        val toRead = minOf(remaining, skipBuffer.size)
        val read = input.read(skipBuffer, 0, toRead)
        if (read == -1) return
        remaining -= read
      }

      val lengthByte = input.read()
      if (lengthByte == -1) return
      val metaLength = lengthByte * 16
      if (metaLength <= 0) continue

      val metaBytes = ByteArray(metaLength)
      var offset = 0
      while (offset < metaLength && isActive) {
        val read = input.read(metaBytes, offset, metaLength - offset)
        if (read == -1) return
        offset += read
      }

      val metaText = String(metaBytes, Charsets.UTF_8).trimEnd('\u0000')
      val streamTitle = extractStreamTitle(metaText)
      if (!streamTitle.isNullOrBlank() && streamTitle != lastStreamTitle) {
        lastStreamTitle = streamTitle
        onStatusChanged(RadioMonitorStatus.Connected(stationName = stationName, lastTitle = streamTitle))
        val parsed = parseArtistAndTitle(streamTitle, detectedFrom = "ICY Radio ($stationName)")
        if (parsed != null) {
          onTrackDetected(parsed)
        }
      }
    }
  }

  companion object {
    private val streamTitleRegex = Regex("""StreamTitle='(.*?)';""", RegexOption.IGNORE_CASE)

    fun extractStreamTitle(metaBlock: String): String? {
      return streamTitleRegex.find(metaBlock)?.groupValues?.getOrNull(1)?.trim()
    }

    fun parseArtistAndTitle(raw: String, detectedFrom: String): TrackMetadata? {
      val cleaned = raw.trim()
      if (cleaned.isEmpty()) return null
      val separators = listOf(" - ", " – ", " — ", " | ")
      for (sep in separators) {
        val idx = cleaned.indexOf(sep)
        if (idx > 0 && idx < cleaned.length - sep.length) {
          val artist = cleaned.substring(0, idx).trim()
          val title = cleaned.substring(idx + sep.length).trim()
          if (title.isNotEmpty()) {
            return TrackMetadata(title = title, artist = artist, detectedFrom = detectedFrom)
          }
        }
      }
      return TrackMetadata(title = cleaned, artist = "", detectedFrom = detectedFrom)
    }
  }
}
