package com.uncute.floatinglyrics.lyrics

import org.json.JSONArray
import org.json.JSONObject
import java.util.regex.PatternSyntaxException

enum class MetadataField(val displayLabel: String, val key: String) {
  TITLE("Raw Title", "title"),
  TEXT("Raw Artist", "text");

  companion object {
    fun fromKey(key: String?): MetadataField = when (key?.trim()?.lowercase()) {
      "title" -> TITLE
      "text", "artist" -> TEXT
      else -> TEXT
    }
  }
}

enum class ExtractionMode(val displayLabel: String, val key: String) {
  OFF("Off", "off"),
  EASY_SPLIT("Easy Split", "easy_split"),
  FIELD_REGEX("Field + RegexExtract", "field_regex");

  companion object {
    fun fromKey(key: String?): ExtractionMode = when (key?.trim()?.lowercase()) {
      "off", "default" -> OFF
      "easy_split" -> EASY_SPLIT
      "field_regex" -> FIELD_REGEX
      else -> EASY_SPLIT
    }
  }
}

enum class SplitMethod(val displayLabel: String, val key: String) {
  AUTO("Auto-detect", "auto"),
  CUSTOM_DELIMITER("Custom Delimiter", "custom_delimiter"),
  REGEX("Regex", "regex");

  companion object {
    fun fromKey(key: String?): SplitMethod = when (key?.trim()?.lowercase()) {
      "auto" -> AUTO
      "custom_delimiter", "custom" -> CUSTOM_DELIMITER
      "regex" -> REGEX
      else -> AUTO
    }
  }
}

enum class FieldOrder(val displayLabel: String, val key: String) {
  ARTIST_TITLE("Artist → Title", "artist_title"),
  TITLE_ARTIST("Title → Artist", "title_artist");

  companion object {
    fun fromKey(key: String?): FieldOrder = when (key?.trim()?.lowercase()) {
      "title_artist" -> TITLE_ARTIST
      else -> ARTIST_TITLE
    }
  }
}

data class RawMetadataBundle(
  val sourceLabel: String = "",
  val sourcePackage: String = "",
  val rawTitle: String = "",
  val rawText: String = "",
  val rawSubText: String = ""
) {
  fun valueFor(field: MetadataField): String = when (field) {
    MetadataField.TITLE -> rawTitle
    MetadataField.TEXT -> rawText
  }
}

data class ExtractionConfig(
  val mode: ExtractionMode = ExtractionMode.EASY_SPLIT,
  val sourceField: MetadataField = MetadataField.TEXT,
  val splitMethod: SplitMethod = SplitMethod.AUTO,
  val customDelimiter: String = " - ",
  val regexPattern: String = """^(.+?)\s*[-–—|:/]\s*(.+)$""",
  val fieldOrder: FieldOrder = FieldOrder.ARTIST_TITLE,
  val artistField: MetadataField = MetadataField.TEXT,
  val artistRegex: String = "",
  val titleField: MetadataField = MetadataField.TITLE,
  val titleRegex: String = "",
  val stripNowPlayingPrefix: Boolean = true,
  val stripBracketedTags: Boolean = true
) {
  fun toJsonObject(): JSONObject = JSONObject().apply {
    put("mode", mode.key)
    put("sourceField", sourceField.key)
    put("splitMethod", splitMethod.key)
    put("customDelimiter", customDelimiter)
    put("regexPattern", regexPattern)
    put("fieldOrder", fieldOrder.key)
    put("artistField", artistField.key)
    put("artistRegex", artistRegex)
    put("titleField", titleField.key)
    put("titleRegex", titleRegex)
    put("stripNowPlayingPrefix", stripNowPlayingPrefix)
    put("stripBracketedTags", stripBracketedTags)
  }

  companion object {
    fun fromJsonObject(obj: JSONObject?): ExtractionConfig {
      val defaults = ExtractionConfig()
      if (obj == null) return defaults
      return ExtractionConfig(
        mode = ExtractionMode.fromKey(obj.optString("mode", defaults.mode.key)),
        sourceField = MetadataField.fromKey(obj.optString("sourceField", defaults.sourceField.key)),
        splitMethod = SplitMethod.fromKey(obj.optString("splitMethod", defaults.splitMethod.key)),
        customDelimiter = obj.optString("customDelimiter", defaults.customDelimiter),
        regexPattern = obj.optString("regexPattern", obj.optString("splitRegex", defaults.regexPattern)),
        fieldOrder = FieldOrder.fromKey(obj.optString("fieldOrder", defaults.fieldOrder.key)),
        artistField = MetadataField.fromKey(
          obj.optString("artistField", obj.optString("artistSourceField", defaults.artistField.key))
        ),
        artistRegex = obj.optString("artistRegex", defaults.artistRegex),
        titleField = MetadataField.fromKey(
          obj.optString("titleField", obj.optString("titleSourceField", defaults.titleField.key))
        ),
        titleRegex = obj.optString("titleRegex", defaults.titleRegex),
        stripNowPlayingPrefix = obj.optBoolean("stripNowPlayingPrefix", defaults.stripNowPlayingPrefix),
        stripBracketedTags = obj.optBoolean("stripBracketedTags", defaults.stripBracketedTags)
      )
    }
  }
}

data class ExtractionResult(
  val cleanTitle: String = "",
  val cleanArtist: String = "",
  val matchedDelimiter: String? = null,
  val regexError: String? = null,
  val artistRegexError: String? = null,
  val titleRegexError: String? = null
)

data class SavedExtractionRule(
  val id: String,
  val name: String,
  val sourceFilter: String,
  val config: ExtractionConfig,
  val enabled: Boolean = true
) {
  fun toJsonObject(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("sourceFilter", sourceFilter)
    put("enabled", enabled)
    put("config", config.toJsonObject())
  }

  companion object {
    fun fromJsonObject(obj: JSONObject): SavedExtractionRule {
      return SavedExtractionRule(
        id = obj.optString("id", "").ifBlank { "rule_${System.nanoTime()}" },
        name = obj.optString("name", "Saved Rule").ifBlank { "Saved Rule" },
        sourceFilter = obj.optString("sourceFilter", ""),
        config = ExtractionConfig.fromJsonObject(obj.optJSONObject("config")),
        enabled = obj.optBoolean("enabled", true)
      )
    }

    fun listToJsonString(rules: List<SavedExtractionRule>): String {
      val arr = JSONArray()
      rules.forEach { arr.put(it.toJsonObject()) }
      return arr.toString()
    }

    fun listFromJsonString(raw: String?): List<SavedExtractionRule> {
      if (raw.isNullOrBlank()) return emptyList()
      return runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { idx ->
          arr.optJSONObject(idx)?.let { fromJsonObject(it) }
        }
      }.getOrDefault(emptyList())
    }
  }
}

data class CaptureMetadataFields(
  val rawTitle: String,
  val rawText: String,
  val rawSubText: String
)

object MetadataExtractor {

  private val ALBUM_SEPARATORS = listOf(
    " — ", " – ", " - ", " · ", " • ", " | ", " / ",
    "—", "–", "·", "•", "|", "/", "-"
  )

  private val BULLET_ALBUM_SEPARATORS = listOf(" • ", " · ")

  private val AUTO_SPLIT_DELIMITERS = listOf(
    " — ", " – ", " - ", " | ", " / ", " : ", " by ",
    "—", "–", "|", "/", ":", "-"
  )

  private val BY_DELIMITER_REGEX = Regex("""\s+by\s+""", RegexOption.IGNORE_CASE)

  private val NOW_PLAYING_PREFIX_REGEX = Regex(
    """^(?:now\s+playing|currently\s+playing|on\s+air|playing\s+now|playing|up\s+next|live\s+now|listening\s+to)\s*[:\-–—]?\s*""",
    RegexOption.IGNORE_CASE
  )

  private val BRACKETED_TAGS_REGEX = Regex(
    """\s*(?:\[[^\]]*(?:live|fm|hd|am|radio|edit|explicit|clean|remaster|mix|version|official|session|mono|stereo|stream|\d{2,3}\.\d)[^\]]*\]|\([^)]*(?:live|fm|hd|radio\s*edit|radio\s*mix|explicit|clean|remaster|single\s*edit|album\s*version|official|session)[^)]*\))""",
    RegexOption.IGNORE_CASE
  )

  private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")

  fun activeRoleForField(field: MetadataField, config: ExtractionConfig): String? = when (config.mode) {
    ExtractionMode.OFF -> null
    ExtractionMode.EASY_SPLIT -> if (config.sourceField == field) "Split Source" else null
    ExtractionMode.FIELD_REGEX -> when {
      config.artistField == field && config.titleField == field -> "Artist & Title Source"
      config.artistField == field -> "Artist Source"
      config.titleField == field -> "Title Source"
      else -> null
    }
  }

  // ---- A. Pre-cleaning Artist on Capture ----

  fun isFiniteDuration(durationMs: Long): Boolean = durationMs in 1_000L..86_400_000L

  fun stripAlbumFromArtist(artist: String, album: String): String {
    val cleanArtist = artist.trim()
    val cleanAlbum = album.trim()
    if (cleanArtist.isBlank() || cleanAlbum.isBlank()) return cleanArtist

    for (sep in ALBUM_SEPARATORS) {
      var searchFrom = 0
      while (searchFrom < cleanArtist.length) {
        val idx = cleanArtist.indexOf(sep, searchFrom)
        if (idx < 0) break
        val left = cleanArtist.substring(0, idx).trim()
        val right = cleanArtist.substring(idx + sep.length).trim()
        if (left.isNotEmpty() && right.isNotEmpty()) {
          val rightTrimmed = right.trimEnd('.', '…', ' ')
          val matchesAlbum = right.equals(cleanAlbum, ignoreCase = true) ||
            (rightTrimmed.length >= 4 && cleanAlbum.startsWith(rightTrimmed, ignoreCase = true)) ||
            (cleanAlbum.length >= 4 && right.startsWith(cleanAlbum, ignoreCase = true))
          if (matchesAlbum) {
            return left
          }
        }
        searchFrom = idx + sep.length
      }
    }
    return cleanArtist
  }

  private fun stripTrailingBulletAlbum(artist: String): String {
    val clean = artist.trim()
    if (clean.isBlank()) return clean
    for (sep in BULLET_ALBUM_SEPARATORS) {
      val idx = clean.indexOf(sep)
      if (idx > 0 && idx + sep.length < clean.length) {
        val left = clean.substring(0, idx).trim()
        val right = clean.substring(idx + sep.length).trim()
        if (left.isNotEmpty() && right.isNotEmpty()) {
          return left
        }
      }
    }
    return clean
  }

  fun resolvePreferredCaptureFields(
    notifTitle: String,
    notifText: String,
    notifSubText: String,
    sessionTitle: String,
    sessionArtist: String,
    sessionAlbum: String,
    durationMs: Long
  ): CaptureMetadataFields {
    val hasFiniteDuration = isFiniteDuration(durationMs)
    val cleanNotifTitle = notifTitle.trim()
    val cleanNotifText = notifText.trim()
    val cleanNotifSub = notifSubText.trim()
    val cleanSessionTitle = sessionTitle.trim()
    val cleanSessionArtist = sessionArtist.trim()
    val effectiveAlbum = sessionAlbum.trim().ifBlank { cleanNotifSub }

    val resolvedTitle = if (cleanSessionTitle.isNotBlank() && (cleanNotifTitle.isBlank() || hasFiniteDuration)) {
      cleanSessionTitle
    } else {
      cleanNotifTitle
    }

    val resolvedText = resolvePreferredArtistText(
      rawText = cleanNotifText,
      sessionArtist = cleanSessionArtist,
      sessionAlbum = effectiveAlbum,
      resolvedTitle = resolvedTitle,
      hasFiniteDuration = hasFiniteDuration
    )

    return CaptureMetadataFields(
      rawTitle = resolvedTitle,
      rawText = resolvedText,
      rawSubText = effectiveAlbum
    )
  }

  private val DASH_TITLE_SEPARATORS = listOf(" - ", " – ", " — ")

  private fun notifExtendsArtistWithTitle(
    sessionArtist: String,
    notifText: String,
    resolvedTitle: String
  ): Boolean {
    if (sessionArtist.isBlank() || notifText.isBlank()) return false
    val preparedNotif = stripNowPlayingPrefixOnly(notifText)
    if (preparedNotif.length <= sessionArtist.length) return false
    if (!preparedNotif.startsWith(sessionArtist, ignoreCase = true)) return false
    val tail = preparedNotif.substring(sessionArtist.length)
    val sep = DASH_TITLE_SEPARATORS.firstOrNull { tail.startsWith(it) } ?: return false
    val right = tail.substring(sep.length).trim()
    if (right.isEmpty()) return false
    if (right.equals(resolvedTitle, ignoreCase = true)) return false
    if (right.contains("unknown", ignoreCase = true)) return false
    return true
  }

  fun resolvePreferredArtistText(
    rawText: String,
    sessionArtist: String,
    sessionAlbum: String,
    resolvedTitle: String,
    hasFiniteDuration: Boolean
  ): String {
    val cleanedSession = stripAlbumFromArtist(sessionArtist, sessionAlbum)
    val cleanedNotif = stripAlbumFromArtist(rawText, sessionAlbum)
    return if (hasFiniteDuration) {
      val base = when {
        notifExtendsArtistWithTitle(cleanedSession, cleanedNotif, resolvedTitle) -> cleanedNotif
        cleanedSession.isNotBlank() -> cleanedSession
        else -> cleanedNotif
      }
      if (sessionAlbum.isBlank() && resolvedTitle.isNotBlank()) {
        stripTrailingBulletAlbum(base)
      } else {
        base
      }
    } else {
      cleanedNotif.ifBlank { cleanedSession }
    }
  }

  // ---- Extraction Pipeline ----

  fun extract(bundle: RawMetadataBundle, config: ExtractionConfig): ExtractionResult {
    return when (config.mode) {
      ExtractionMode.OFF -> extractOff(bundle)
      ExtractionMode.EASY_SPLIT -> extractEasySplit(bundle, config)
      ExtractionMode.FIELD_REGEX -> extractFieldRegex(bundle, config)
    }
  }

  // ---- B. Mode 1: OFF ----

  private fun extractOff(bundle: RawMetadataBundle): ExtractionResult = ExtractionResult(
    cleanTitle = bundle.rawTitle.trim(),
    cleanArtist = bundle.rawText.trim(),
    matchedDelimiter = null
  )

  // ---- C. Mode 2: EASY_SPLIT ----

  private fun extractEasySplit(bundle: RawMetadataBundle, config: ExtractionConfig): ExtractionResult {
    val rawSource = bundle.valueFor(config.sourceField).trim()
    val prefixStripped = if (config.stripNowPlayingPrefix) {
      stripNowPlayingPrefixOnly(rawSource)
    } else {
      rawSource
    }
    val preparedSource = if (
      config.splitMethod == SplitMethod.AUTO &&
      config.sourceField == MetadataField.TEXT &&
      bundle.rawSubText.isNotBlank()
    ) {
      stripAlbumFromArtist(prefixStripped, bundle.rawSubText)
    } else {
      prefixStripped
    }

    if (preparedSource.isBlank()) {
      return ExtractionResult(
        cleanTitle = cleanText(bundle.rawTitle, config),
        cleanArtist = cleanText(bundle.rawText, config)
      )
    }

    var firstPart = preparedSource
    var secondPart = ""
    var matchedDelimiter: String? = null
    var regexError: String? = null

    when (config.splitMethod) {
      SplitMethod.AUTO -> {
        for (delim in AUTO_SPLIT_DELIMITERS) {
          if (delim == " by ") {
            val match = BY_DELIMITER_REGEX.find(preparedSource)
            if (match != null) {
              val left = preparedSource.substring(0, match.range.first).trim()
              val right = preparedSource.substring(match.range.last + 1).trim()
              if (left.isNotEmpty() && right.isNotEmpty()) {
                firstPart = left
                secondPart = right
                matchedDelimiter = "by"
                break
              }
            }
          } else {
            val idx = preparedSource.indexOf(delim)
            if (idx > 0 && idx + delim.length < preparedSource.length) {
              val left = preparedSource.substring(0, idx).trim()
              val right = preparedSource.substring(idx + delim.length).trim()
              if (left.isNotEmpty() && right.isNotEmpty()) {
                firstPart = left
                secondPart = right
                matchedDelimiter = delim.trim().ifEmpty { delim }
                break
              }
            }
          }
        }
      }

      SplitMethod.CUSTOM_DELIMITER -> {
        val delim = config.customDelimiter
        if (delim.isNotEmpty()) {
          val ignoreCase = delim.trim().equals("by", ignoreCase = true)
          val idx = preparedSource.indexOf(delim, ignoreCase = ignoreCase)
          if (idx > 0 && idx + delim.length < preparedSource.length) {
            val left = preparedSource.substring(0, idx).trim()
            val right = preparedSource.substring(idx + delim.length).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) {
              firstPart = left
              secondPart = right
              matchedDelimiter = delim.trim().ifEmpty { delim }
            }
          }
        }
      }

      SplitMethod.REGEX -> {
        val pattern = config.regexPattern
        if (pattern.isNotBlank()) {
          try {
            val regex = Regex(pattern)
            val match = regex.find(preparedSource)
            if (match != null) {
              if (match.groupValues.size >= 3) {
                firstPart = match.groupValues[1].trim()
                secondPart = match.groupValues[2].trim()
                matchedDelimiter = "Regex"
              } else if (match.groupValues.size == 2) {
                firstPart = match.groupValues[1].trim()
                secondPart = ""
                matchedDelimiter = "Regex"
              }
            }
          } catch (e: PatternSyntaxException) {
            regexError = e.description ?: e.message?.lineSequence()?.firstOrNull() ?: "Invalid regex"
            firstPart = preparedSource
            secondPart = ""
          }
        }
      }
    }

    val (rawArtist, rawTitle) = if (secondPart.isNotBlank()) {
      when (config.fieldOrder) {
        FieldOrder.ARTIST_TITLE -> firstPart to secondPart
        FieldOrder.TITLE_ARTIST -> secondPart to firstPart
      }
    } else {
      val companion = if (config.sourceField == MetadataField.TITLE) {
        bundle.rawText.ifBlank { bundle.rawSubText }
      } else {
        bundle.rawTitle.ifBlank { bundle.rawSubText }
      }
      if (config.fieldOrder == FieldOrder.ARTIST_TITLE && config.sourceField == MetadataField.TEXT) {
        firstPart to companion
      } else {
        companion to firstPart
      }
    }

    return ExtractionResult(
      cleanTitle = cleanText(rawTitle, config),
      cleanArtist = cleanText(rawArtist, config),
      matchedDelimiter = matchedDelimiter,
      regexError = regexError
    )
  }

  // ---- D. Mode 3: FIELD_REGEX ----

  private fun extractFieldRegex(bundle: RawMetadataBundle, config: ExtractionConfig): ExtractionResult {
    val (rawArtist, artistErr) = extractSingleFieldRegex(
      source = bundle.valueFor(config.artistField),
      pattern = config.artistRegex,
      stripNowPlaying = config.stripNowPlayingPrefix
    )
    val (rawTitle, titleErr) = extractSingleFieldRegex(
      source = bundle.valueFor(config.titleField),
      pattern = config.titleRegex,
      stripNowPlaying = config.stripNowPlayingPrefix
    )

    return ExtractionResult(
      cleanTitle = cleanText(rawTitle, config),
      cleanArtist = cleanText(rawArtist, config),
      matchedDelimiter = "Field + Regex",
      artistRegexError = artistErr,
      titleRegexError = titleErr
    )
  }

  private fun extractSingleFieldRegex(
    source: String,
    pattern: String,
    stripNowPlaying: Boolean
  ): Pair<String, String?> {
    val trimmed = source.trim()
    if (trimmed.isEmpty()) return "" to null
    val prepared = if (stripNowPlaying) stripNowPlayingPrefixOnly(trimmed) else trimmed
    if (pattern.isBlank()) return prepared to null

    return try {
      val regex = Regex(pattern)
      val match = regex.find(prepared) ?: return "" to null
      val extracted = if (match.groupValues.size > 1) {
        match.groupValues.drop(1).firstOrNull { it.isNotBlank() } ?: match.value
      } else {
        match.value
      }
      extracted.trim() to null
    } catch (e: PatternSyntaxException) {
      prepared to (e.description ?: e.message?.lineSequence()?.firstOrNull() ?: "Invalid regex")
    }
  }

  // ---- E. cleanText ----

  private fun stripNowPlayingPrefixOnly(value: String): String =
    NOW_PLAYING_PREFIX_REGEX.replaceFirst(value.trim(), "").trim()

  fun cleanText(value: String, config: ExtractionConfig): String {
    var result = value.trim()
    if (result.isEmpty()) return ""

    if (config.stripNowPlayingPrefix) {
      result = NOW_PLAYING_PREFIX_REGEX.replaceFirst(result, "")
    }
    if (config.stripBracketedTags) {
      result = BRACKETED_TAGS_REGEX.replace(result, "")
    }
    result = MULTI_SPACE_REGEX.replace(result, " ")
    return result.trim(' ', '-', '–', '—', '|', ':', '/', '"', '\'')
  }

  // ---- F. Per-Package Rule Matching ----

  fun matchRule(
    bundle: RawMetadataBundle,
    rules: List<SavedExtractionRule>
  ): SavedExtractionRule? {
    val enabledRules = rules.filter { it.enabled }
    if (enabledRules.isEmpty()) return null

    val haystacks = listOf(
      bundle.sourceLabel.lowercase(),
      bundle.sourcePackage.lowercase(),
      bundle.rawTitle.lowercase(),
      bundle.rawSubText.lowercase()
    ).filter { it.isNotBlank() }

    val specificMatch = enabledRules.firstOrNull { rule ->
      val filter = rule.sourceFilter.trim()
      if (filter.isBlank() || filter == "*") return@firstOrNull false
      val keywords = filter.split(",").map { it.trim().lowercase() }.filter { it.isNotBlank() }
      keywords.any { kw -> haystacks.any { it.contains(kw) } }
    }
    if (specificMatch != null) return specificMatch

    return enabledRules.firstOrNull { rule ->
      val filter = rule.sourceFilter.trim()
      filter.isBlank() || filter == "*"
    }
  }
}
