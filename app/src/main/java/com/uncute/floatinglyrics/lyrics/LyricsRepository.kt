package com.uncute.floatinglyrics.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class LyricsRepository(
  private val client: OkHttpClient = defaultOkHttpClient()
) {

  suspend fun fetchLyrics(
    track: TrackMetadata,
    orderedEnabledProviders: List<LyricsProvider>
  ): LyricsResult? = withContext(Dispatchers.IO) {
    val cleanTitle = cleanTrackQuery(track.title)
    val cleanArtist = cleanTrackQuery(track.artist)
    if (cleanTitle.isBlank()) return@withContext null

    val durationSec = if (track.durationMs > 0L) (track.durationMs / 1000.0) else null
    val providers = orderedEnabledProviders.ifEmpty { listOf(LyricsProvider.LRCLIB) }

    var bestPlainFallback: LyricsResult? = null
    for (provider in providers) {
      val result = when (provider) {
        LyricsProvider.LRCLIB -> fetchFromLrclib(cleanTitle, cleanArtist, track.album, durationSec)
        LyricsProvider.UNISON -> fetchFromUnison(cleanTitle, cleanArtist, track.album, durationSec)
        LyricsProvider.LRCMUX -> fetchFromLrcmux(cleanTitle, cleanArtist, track.album, durationSec)
      }
      if (result != null) {
        if (result.isSynced) return@withContext result
        if (bestPlainFallback == null) bestPlainFallback = result
      }
    }
    bestPlainFallback
  }

  suspend fun searchTracks(
    trackQuery: String,
    artistQuery: String,
    orderedEnabledProviders: List<LyricsProvider>
  ): List<LyricsResult> = withContext(Dispatchers.IO) {
    val title = trackQuery.trim()
    val artist = artistQuery.trim()
    if (title.isBlank() && artist.isBlank()) return@withContext emptyList()

    val providers = orderedEnabledProviders.ifEmpty { listOf(LyricsProvider.LRCLIB) }
    val priorityIndex = providers.withIndex().associate { it.value to it.index }

    coroutineScope {
      val deferreds = providers.map { provider ->
        async {
          when (provider) {
            LyricsProvider.LRCLIB -> searchLrclib(title, artist)
            LyricsProvider.UNISON -> searchUnison(title, artist)
            LyricsProvider.LRCMUX -> searchLrcmux(title, artist)
          }
        }
      }
      deferreds.awaitAll()
        .flatten()
        .sortedWith(
          compareByDescending<LyricsResult> { it.isSynced }
            .thenBy { priorityIndex[it.provider] ?: Int.MAX_VALUE }
        )
    }
  }

  // ---- 1. LRCLIB ----

  private fun fetchFromLrclib(
    title: String,
    artist: String,
    album: String,
    durationSec: Double?
  ): LyricsResult? {
    return fetchLrclibCompatible(
      baseUrl = "https://lrclib.net",
      provider = LyricsProvider.LRCLIB,
      title = title,
      artist = artist,
      album = album,
      durationSec = durationSec
    )
  }

  private fun searchLrclib(title: String, artist: String): List<LyricsResult> {
    return searchLrclibCompatible(
      baseUrl = "https://lrclib.net",
      provider = LyricsProvider.LRCLIB,
      title = title,
      artist = artist
    ).results
  }

  // ---- 2. Unison / Better Lyrics ----

  private fun fetchFromUnison(
    title: String,
    artist: String,
    album: String,
    durationSec: Double?
  ): LyricsResult? {
    val betterUrl = "https://api.betterlyrics.org/getLyrics".toHttpUrl().newBuilder()
      .addQueryParameter("s", title)
      .apply {
        if (artist.isNotBlank()) addQueryParameter("a", artist)
        if (album.isNotBlank()) addQueryParameter("al", album)
        if (durationSec != null && durationSec > 0) {
          addQueryParameter("d", durationSec.toInt().toString())
        }
      }
      .build()

    executeGet(betterUrl.toString())?.let { body ->
      parseUnisonPayload(body, title, artist)?.let { return it }
    }

    val searchResults = searchUnisonDirect(listOf(artist, title).filter { it.isNotBlank() }.joinToString(" "))
    val synced = searchResults.filter { it.isSynced }
    if (synced.isNotEmpty()) {
      return if (durationSec != null && durationSec > 0) {
        synced.minByOrNull { r -> abs((r.durationSec ?: durationSec) - durationSec) }
      } else {
        synced.first()
      }
    }
    return searchResults.firstOrNull()
  }

  private fun searchUnison(title: String, artist: String): List<LyricsResult> {
    val results = mutableListOf<LyricsResult>()
    if (title.isNotBlank()) {
      val betterUrl = "https://api.betterlyrics.org/getLyrics".toHttpUrl().newBuilder()
        .addQueryParameter("s", title)
        .apply { if (artist.isNotBlank()) addQueryParameter("a", artist) }
        .build()
      executeGet(betterUrl.toString())?.let { body ->
        parseUnisonPayload(body, title, artist)?.let { results.add(it) }
      }
    }

    val query = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ")
    if (query.isNotBlank()) {
      results.addAll(searchUnisonDirect(query))
    }

    return results.distinctBy { "${it.trackName.lowercase()}|${it.artistName.lowercase()}|${it.lines.size}" }
  }

  private fun searchUnisonDirect(query: String): List<LyricsResult> {
    val url = "https://unison.boidu.dev/lyrics/search".toHttpUrl().newBuilder()
      .addQueryParameter("q", query)
      .build()

    val body = executeGet(url.toString()) ?: return emptyList()
    val results = mutableListOf<LyricsResult>()

    runCatching {
      val trimmed = body.trim()
      if (trimmed.startsWith("[")) {
        val arr = JSONArray(trimmed)
        for (i in 0 until arr.length()) {
          arr.optJSONObject(i)?.let { item ->
            parseUnisonRecord(item, "", "")?.let { results.add(it) }
          }
        }
      } else if (trimmed.startsWith("{")) {
        val root = JSONObject(trimmed)
        val dataArr = root.optJSONArray("data") ?: root.optJSONArray("results")
        if (dataArr != null) {
          for (i in 0 until dataArr.length()) {
            dataArr.optJSONObject(i)?.let { item ->
              parseUnisonRecord(item, "", "")?.let { results.add(it) }
            }
          }
        } else {
          parseUnisonPayload(trimmed, "", "")?.let { results.add(it) }
        }
      }
    }
    return results
  }

  private fun parseUnisonPayload(
    body: String,
    fallbackTitle: String,
    fallbackArtist: String
  ): LyricsResult? {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
    if (root.has("success") && !root.optBoolean("success", true)) return null
    val dataObj = root.optJSONObject("data") ?: root
    return parseUnisonRecord(dataObj, fallbackTitle, fallbackArtist)
  }

  private fun parseUnisonRecord(
    obj: JSONObject,
    fallbackTitle: String,
    fallbackArtist: String
  ): LyricsResult? {
    val rawLyrics = obj.optString("lyrics", "")
      .ifBlank { obj.optString("ttml", "") }
      .ifBlank { obj.optString("syncedLyrics", "") }
      .ifBlank { obj.optString("lrc", "") }
    if (rawLyrics.isBlank() || rawLyrics == "null") return null

    val format = obj.optString("format", "").lowercase()
    val duration = obj.optDouble("duration", Double.NaN).takeIf { !it.isNaN() && it > 0 }

    val parsedLines: List<LyricLine>
    val isSynced: Boolean

    when {
      format == "ttml" || rawLyrics.trimStart().startsWith("<") -> {
        val ttml = LyricsParser.parseTtml(rawLyrics)
        if (ttml.isNotEmpty()) {
          parsedLines = ttml
          isSynced = true
        } else {
          parsedLines = LyricsParser.parsePlain(rawLyrics, duration)
          isSynced = false
        }
      }

      format == "lrc" || rawLyrics.contains(Regex("""\[\d{1,3}:\d{2}""")) -> {
        val lrc = LyricsParser.parseLrc(rawLyrics)
        if (lrc.isNotEmpty()) {
          parsedLines = lrc
          isSynced = true
        } else {
          parsedLines = LyricsParser.parsePlain(rawLyrics, duration)
          isSynced = false
        }
      }

      else -> {
        parsedLines = LyricsParser.parsePlain(rawLyrics, duration)
        isSynced = false
      }
    }

    if (parsedLines.isEmpty()) return null

    val songTitle = obj.optString("song", obj.optString("trackName", obj.optString("title", fallbackTitle)))
      .ifBlank { fallbackTitle.ifBlank { "Unknown Track" } }
    val artistName = obj.optString("artist", obj.optString("artistName", fallbackArtist))
      .ifBlank { fallbackArtist }
    val albumName = obj.optString("album", obj.optString("albumName", ""))

    return LyricsResult(
      id = "unison_${obj.optString("id", System.nanoTime().toString())}",
      trackName = songTitle,
      artistName = artistName,
      albumName = albumName,
      durationSec = duration,
      provider = LyricsProvider.UNISON,
      isSynced = isSynced,
      lines = parsedLines
    )
  }

  // ---- 3. lrcmux (https://api.lrcmux.dev/compat/lrclib) ----

  private fun lrcmuxCandidateBases(): List<String> {
    val cached = resolvedLrcmuxBase
    return if (cached != null) {
      listOf(cached) + LRCMUX_COMPAT_BASE_URLS.filterNot { it == cached }
    } else {
      LRCMUX_COMPAT_BASE_URLS
    }
  }

  private fun fetchFromLrcmux(
    title: String,
    artist: String,
    album: String,
    durationSec: Double?
  ): LyricsResult? {
    for (baseUrl in lrcmuxCandidateBases()) {
      val outcome = fetchLrclibCompatibleWithOutcome(
        baseUrl = baseUrl,
        provider = LyricsProvider.LRCMUX,
        title = title,
        artist = artist,
        album = album,
        durationSec = durationSec
      )
      if (outcome.result != null) {
        resolvedLrcmuxBase = baseUrl
        return outcome.result
      }
      if (outcome.endpointReachable) {
        resolvedLrcmuxBase = baseUrl
        return null
      }
    }
    return null
  }

  private fun searchLrcmux(title: String, artist: String): List<LyricsResult> {
    for (baseUrl in lrcmuxCandidateBases()) {
      val searchOutcome = searchLrclibCompatible(
        baseUrl = baseUrl,
        provider = LyricsProvider.LRCMUX,
        title = title,
        artist = artist
      )
      if (searchOutcome.results.isNotEmpty()) {
        resolvedLrcmuxBase = baseUrl
        return searchOutcome.results
      }
      if (searchOutcome.endpointReachable) {
        resolvedLrcmuxBase = baseUrl
        if (title.isNotBlank() && artist.isNotBlank()) {
          fetchLrclibCompatibleWithOutcome(
            baseUrl = baseUrl,
            provider = LyricsProvider.LRCMUX,
            title = title,
            artist = artist,
            album = "",
            durationSec = null,
            allowSearchFallback = false
          ).result?.let { return listOf(it) }
        }
        return emptyList()
      }
    }
    return emptyList()
  }

  // ---- Shared LRCLIB-compatible fetcher/parser (LRCLIB, lrcmux) ----

  private data class HttpOutcome(
    val statusCode: Int,
    val body: String?
  ) {
    val isSuccess: Boolean get() = statusCode in 200..299 && body != null
  }

  private data class FetchOutcome(
    val result: LyricsResult?,
    val endpointReachable: Boolean
  )

  private data class SearchOutcome(
    val results: List<LyricsResult>,
    val endpointReachable: Boolean
  )

  private fun fetchLrclibCompatible(
    baseUrl: String,
    provider: LyricsProvider,
    title: String,
    artist: String,
    album: String,
    durationSec: Double?
  ): LyricsResult? {
    return fetchLrclibCompatibleWithOutcome(
      baseUrl = baseUrl,
      provider = provider,
      title = title,
      artist = artist,
      album = album,
      durationSec = durationSec
    ).result
  }

  private fun fetchLrclibCompatibleWithOutcome(
    baseUrl: String,
    provider: LyricsProvider,
    title: String,
    artist: String,
    album: String,
    durationSec: Double?,
    allowSearchFallback: Boolean = true
  ): FetchOutcome {
    var getReachable = false
    // 1. Exact GET endpoint with track_name, artist_name, optional album_name & duration
    if (artist.isNotBlank()) {
      val getUrl = "$baseUrl/api/get".toHttpUrl().newBuilder()
        .addQueryParameter("track_name", title)
        .addQueryParameter("artist_name", artist)
        .apply {
          if (album.isNotBlank()) addQueryParameter("album_name", album)
          if (durationSec != null && durationSec > 0) {
            addQueryParameter("duration", durationSec.toInt().toString())
          }
        }
        .build()

      val resp = executeGetWithStatus(getUrl.toString())
      if (resp.isSuccess) {
        getReachable = true
        runCatching { JSONObject(resp.body!!) }.getOrNull()?.let { obj ->
          val target = obj.optJSONObject("data") ?: obj
          parseLrclibCompatibleObject(target, provider, title, artist)?.let {
            return FetchOutcome(it, endpointReachable = true)
          }
        }
      } else if (resp.statusCode == 404 && resp.body?.contains("TrackNotFound", ignoreCase = true) == true) {
        getReachable = true
      }
    }

    if (!allowSearchFallback) {
      return FetchOutcome(null, endpointReachable = getReachable)
    }

    // 2. Fallback to search endpoint, preferring closest duration match among synced lyrics
    val searchOutcome = searchLrclibCompatible(baseUrl, provider, title, artist)
    val results = searchOutcome.results
    val synced = results.filter { it.isSynced }
    val best = if (synced.isNotEmpty()) {
      if (durationSec != null && durationSec > 0) {
        synced.minByOrNull { r -> abs((r.durationSec ?: durationSec) - durationSec) }
      } else {
        synced.first()
      }
    } else {
      results.firstOrNull()
    }
    return FetchOutcome(best, endpointReachable = getReachable || searchOutcome.endpointReachable)
  }

  private fun searchLrclibCompatible(
    baseUrl: String,
    provider: LyricsProvider,
    title: String,
    artist: String
  ): SearchOutcome {
    val specificBuilder = "$baseUrl/api/search".toHttpUrl().newBuilder()
    if (title.isNotBlank() && artist.isNotBlank()) {
      specificBuilder.addQueryParameter("track_name", title)
      specificBuilder.addQueryParameter("artist_name", artist)
    } else {
      val q = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ")
      specificBuilder.addQueryParameter("q", q)
    }

    val firstResp = executeGetWithStatus(specificBuilder.build().toString())
    if (!firstResp.isSuccess) {
      return SearchOutcome(emptyList(), endpointReachable = false)
    }

    val parsed = parseSearchPayload(firstResp.body!!, provider, title, artist)
    if (parsed.isNotEmpty() || title.isBlank() || artist.isBlank()) {
      return SearchOutcome(parsed, endpointReachable = true)
    }

    // Fallback to broad `q` search if strict track_name + artist_name returned an empty list
    val qBuilder = "$baseUrl/api/search".toHttpUrl().newBuilder()
      .addQueryParameter("q", "$artist $title".trim())
      .build()
    val fallbackResp = executeGetWithStatus(qBuilder.toString())
    val fallbackParsed = if (fallbackResp.isSuccess) {
      parseSearchPayload(fallbackResp.body!!, provider, title, artist)
    } else {
      emptyList()
    }
    return SearchOutcome(fallbackParsed, endpointReachable = true)
  }

  private fun parseSearchPayload(
    body: String,
    provider: LyricsProvider,
    fallbackTitle: String,
    fallbackArtist: String
  ): List<LyricsResult> {
    val trimmed = body.trim()
    val results = mutableListOf<LyricsResult>()
    runCatching {
      if (trimmed.startsWith("[")) {
        val array = JSONArray(trimmed)
        for (i in 0 until array.length()) {
          val obj = array.optJSONObject(i) ?: continue
          parseLrclibCompatibleObject(obj, provider, fallbackTitle, fallbackArtist)?.let { results.add(it) }
        }
      } else if (trimmed.startsWith("{")) {
        val root = JSONObject(trimmed)
        val arr = root.optJSONArray("results") ?: root.optJSONArray("data")
        if (arr != null) {
          for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseLrclibCompatibleObject(obj, provider, fallbackTitle, fallbackArtist)?.let { results.add(it) }
          }
        } else {
          parseLrclibCompatibleObject(root, provider, fallbackTitle, fallbackArtist)?.let { results.add(it) }
        }
      }
    }
    return results
  }

  internal fun parseLrclibCompatibleObject(
    obj: JSONObject,
    provider: LyricsProvider,
    fallbackTitle: String,
    fallbackArtist: String
  ): LyricsResult? {
    val syncedRaw = obj.optString("syncedLyrics", "")
      .takeIf { it != "null" && it.isNotBlank() }
      ?: obj.optString("lrc", "").takeIf { it != "null" && it.isNotBlank() }
      ?: obj.optString("synced", "").takeIf { it != "null" && it.isNotBlank() }
    val plainRaw = obj.optString("plainLyrics", "")
      .takeIf { it != "null" && it.isNotBlank() }
      ?: obj.optString("plain", "").takeIf { it != "null" && it.isNotBlank() }
      ?: obj.optString("lyrics", "").takeIf { it != "null" && it.isNotBlank() }
    val duration = obj.optDouble("duration", Double.NaN).takeIf { !it.isNaN() && it > 0 }
      ?: obj.optDouble("durationMs", Double.NaN).takeIf { !it.isNaN() && it > 0 }?.div(1000.0)

    val syncedLines = when {
      syncedRaw != null && syncedRaw.trimStart().startsWith("<") -> LyricsParser.parseTtml(syncedRaw)
      syncedRaw != null -> LyricsParser.parseLrc(syncedRaw)
      else -> parseStructuredLinesArray(obj.optJSONArray("lines"))
    }

    val lines = if (syncedLines.isNotEmpty()) {
      syncedLines
    } else if (plainRaw != null) {
      if (plainRaw.contains(Regex("""\[\d{1,3}:\d{2}"""))) {
        LyricsParser.parseLrc(plainRaw).ifEmpty { LyricsParser.parsePlain(plainRaw, duration) }
      } else {
        LyricsParser.parsePlain(plainRaw, duration)
      }
    } else {
      return null
    }

    val isSyncedResult = syncedLines.isNotEmpty() ||
      (plainRaw != null && plainRaw.contains(Regex("""\[\d{1,3}:\d{2}""")) && LyricsParser.parseLrc(plainRaw).isNotEmpty())

    val trackName = obj.optString("trackName", obj.optString("name", obj.optString("title", fallbackTitle)))
      .ifBlank { fallbackTitle.ifBlank { "Unknown Track" } }
    val artistName = obj.optString("artistName", obj.optString("artist", fallbackArtist))
      .ifBlank { fallbackArtist }
    val albumName = obj.optString("albumName", obj.optString("album", ""))

    return LyricsResult(
      id = "${provider.key}_${obj.optString("id", System.nanoTime().toString())}",
      trackName = trackName,
      artistName = artistName,
      albumName = albumName,
      durationSec = duration,
      provider = provider,
      isSynced = isSyncedResult,
      lines = lines
    )
  }

  private fun parseStructuredLinesArray(arr: JSONArray?): List<LyricLine> {
    if (arr == null || arr.length() == 0) return emptyList()
    val lines = mutableListOf<LyricLine>()
    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      val text = item.optString("text", item.optString("words", "")).trim()
      if (text.isEmpty()) continue
      val timeMs = when {
        item.has("startTimeMs") -> item.optLong("startTimeMs", -1L)
        item.has("startTime") -> item.optLong("startTime", -1L)
        item.has("timeMs") -> item.optLong("timeMs", -1L)
        else -> -1L
      }
      if (timeMs >= 0L) {
        lines.add(LyricLine(timeMs = timeMs, text = text))
      }
    }
    return lines.sortedBy { it.timeMs }
  }

  private fun executeGet(url: String): String? {
    val outcome = executeGetWithStatus(url)
    return if (outcome.isSuccess) outcome.body else null
  }

  private fun executeGetWithStatus(url: String): HttpOutcome {
    val request = Request.Builder()
      .url(url)
      .header("User-Agent", USER_AGENT)
      .header("Accept", "application/json, text/plain, */*")
      .get()
      .build()

    return runCatching {
      client.newCall(request).execute().use { response ->
        val body = response.body?.string()
        HttpOutcome(statusCode = response.code, body = body)
      }
    }.getOrDefault(HttpOutcome(statusCode = -1, body = null))
  }

  companion object {
    private const val USER_AGENT = "unCuteFloatingLyrics/1.0 (Android; https://github.com/uncute/floating-lyrics)"

    internal val LRCMUX_COMPAT_BASE_URLS = listOf(
      "https://api.lrcmux.dev/compat/lrclib",
      "https://lrcmux.dev/compat/lrclib",
      "https://api.lrcmux.dev"
    )

    @Volatile
    private var resolvedLrcmuxBase: String? = null

    fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()

    fun cleanTrackQuery(raw: String): String {
      return raw
        .replace(Regex("""\s*\((?:official|lyric|audio|remaster|hd|hq|live|radio\s*edit)[^)]*\)""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*\[(?:official|lyric|audio|remaster|hd|hq|live)[^]]*]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
    }
  }
}
