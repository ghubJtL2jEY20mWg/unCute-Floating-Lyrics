package com.example.lyrics

enum class ExtractionMode(val key: String, val label: String) {
  DEFAULT("default", "Default"),
  EASY_SPLIT("easy_split", "Easy Split"),
  FIELD_REGEX("field_regex", "Field + Regex");

  companion object {
    fun fromKey(key: String?): ExtractionMode =
      entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: DEFAULT
  }
}

enum class MetadataSourceField(val key: String, val label: String) {
  TITLE("title", "Title"),
  ARTIST("artist", "Artist / Text");

  companion object {
    fun fromKey(key: String?): MetadataSourceField =
      entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: ARTIST
  }
}

enum class SplitMethod(val key: String, val label: String) {
  AUTO("auto", "Auto-detect"),
  CUSTOM("custom", "Custom Delim"),
  REGEX("regex", "Regex");

  companion object {
    fun fromKey(key: String?): SplitMethod =
      entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: AUTO
  }
}

enum class FieldOrder(val key: String, val label: String) {
  ARTIST_TITLE("artist_title", "Artist → Title"),
  TITLE_ARTIST("title_artist", "Title → Artist");

  companion object {
    fun fromKey(key: String?): FieldOrder =
      entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: ARTIST_TITLE
  }
}

data class MetadataExtractionConfig(
  val mode: ExtractionMode = ExtractionMode.DEFAULT,
  val sourceField: MetadataSourceField = MetadataSourceField.ARTIST,
  val splitMethod: SplitMethod = SplitMethod.AUTO,
  val customDelimiter: String = " - ",
  val splitRegex: String = """^(.+?)\s*[-–—|•:/]\s*(.+)$""",
  val fieldOrder: FieldOrder = FieldOrder.ARTIST_TITLE,
  val artistSourceField: MetadataSourceField = MetadataSourceField.ARTIST,
  val titleSourceField: MetadataSourceField = MetadataSourceField.TITLE,
  val artistRegex: String = "",
  val titleRegex: String = ""
)

data class ExtractionResult(
  val title: String,
  val artist: String,
  val detectedDelimiter: String? = null,
  val regexError: String? = null
)

object MetadataExtractor {

  private val autoDelimiters = listOf(" - ", " – ", " — ", " | ", " • ", " : ", " / ", " ~ ", "-")

  fun extract(
    rawTitle: String,
    rawArtist: String,
    config: MetadataExtractionConfig
  ): ExtractionResult {
    val cleanTitle = rawTitle.trim()
    val cleanArtist = rawArtist.trim()

    return when (config.mode) {
      ExtractionMode.DEFAULT -> extractDefault(cleanTitle, cleanArtist)
      ExtractionMode.EASY_SPLIT -> extractEasySplit(cleanTitle, cleanArtist, config)
      ExtractionMode.FIELD_REGEX -> extractFieldRegex(cleanTitle, cleanArtist, config)
    }
  }

  private fun extractDefault(cleanTitle: String, cleanArtist: String): ExtractionResult {
    if (cleanArtist.isNotBlank()) {
      return ExtractionResult(title = cleanTitle, artist = cleanArtist)
    }
    if (cleanTitle.isBlank()) {
      return ExtractionResult(title = "", artist = "")
    }
    val parsed = IcyRadioMonitor.parseArtistAndTitle(cleanTitle, "Media Output")
    return if (parsed != null) {
      ExtractionResult(title = parsed.title, artist = parsed.artist, detectedDelimiter = "-")
    } else {
      ExtractionResult(title = cleanTitle, artist = "")
    }
  }

  private fun extractEasySplit(
    cleanTitle: String,
    cleanArtist: String,
    config: MetadataExtractionConfig
  ): ExtractionResult {
    val sourceText = when (config.sourceField) {
      MetadataSourceField.TITLE -> cleanTitle.ifBlank { cleanArtist }
      MetadataSourceField.ARTIST -> cleanArtist.ifBlank { cleanTitle }
    }
    if (sourceText.isBlank()) {
      return ExtractionResult(title = cleanTitle, artist = cleanArtist)
    }

    var firstPart = ""
    var secondPart = ""
    var detectedDelim: String? = null
    var regexErr: String? = null

    when (config.splitMethod) {
      SplitMethod.AUTO -> {
        val delim = autoDelimiters.firstOrNull { d ->
          val idx = sourceText.indexOf(d)
          idx > 0 && idx + d.length < sourceText.length
        }
        if (delim != null) {
          val idx = sourceText.indexOf(delim)
          firstPart = sourceText.substring(0, idx).trim()
          secondPart = sourceText.substring(idx + delim.length).trim()
          detectedDelim = delim.trim().ifEmpty { delim }
        }
      }

      SplitMethod.CUSTOM -> {
        val rawDelim = config.customDelimiter.ifEmpty { "-" }
        val activeDelim = when {
          sourceText.contains(rawDelim) -> rawDelim
          rawDelim.trim().isNotEmpty() && sourceText.contains(rawDelim.trim()) -> rawDelim.trim()
          else -> null
        }
        if (activeDelim != null) {
          val idx = sourceText.indexOf(activeDelim)
          if (idx > 0 && idx + activeDelim.length < sourceText.length) {
            firstPart = sourceText.substring(0, idx).trim()
            secondPart = sourceText.substring(idx + activeDelim.length).trim()
            detectedDelim = activeDelim.trim().ifEmpty { activeDelim }
          }
        }
      }

      SplitMethod.REGEX -> {
        val pattern = config.splitRegex.trim()
        if (pattern.isNotEmpty()) {
          val regexResult = runCatching { Regex(pattern) }
          val regex = regexResult.getOrNull()
          if (regex == null) {
            regexErr = regexResult.exceptionOrNull()?.message?.lineSequence()?.firstOrNull() ?: "Invalid regex"
          } else {
            val match = regex.find(sourceText)
            if (match != null && match.groupValues.size >= 3) {
              firstPart = match.groupValues[1].trim()
              secondPart = match.groupValues[2].trim()
              detectedDelim = "regex"
            } else {
              val parts = sourceText.split(regex, limit = 2)
              if (parts.size == 2) {
                firstPart = parts[0].trim()
                secondPart = parts[1].trim()
                detectedDelim = "regex"
              }
            }
          }
        }
      }
    }

    if (firstPart.isBlank() && secondPart.isBlank()) {
      return ExtractionResult(
        title = cleanTitle.ifBlank { sourceText },
        artist = cleanArtist,
        detectedDelimiter = detectedDelim,
        regexError = regexErr
      )
    }

    val (artist, title) = when (config.fieldOrder) {
      FieldOrder.ARTIST_TITLE -> firstPart to secondPart
      FieldOrder.TITLE_ARTIST -> secondPart to firstPart
    }
    return ExtractionResult(
      title = title.ifBlank { cleanTitle },
      artist = artist,
      detectedDelimiter = detectedDelim,
      regexError = regexErr
    )
  }

  private fun extractFieldRegex(
    cleanTitle: String,
    cleanArtist: String,
    config: MetadataExtractionConfig
  ): ExtractionResult {
    val artistSource = when (config.artistSourceField) {
      MetadataSourceField.TITLE -> cleanTitle
      MetadataSourceField.ARTIST -> cleanArtist
    }
    val titleSource = when (config.titleSourceField) {
      MetadataSourceField.TITLE -> cleanTitle
      MetadataSourceField.ARTIST -> cleanArtist
    }

    val (artistVal, artistErr) = applyOptionalRegex(artistSource, config.artistRegex)
    val (titleVal, titleErr) = applyOptionalRegex(titleSource, config.titleRegex)

    val combinedErr = listOfNotNull(
      artistErr?.let { "Artist regex: $it" },
      titleErr?.let { "Title regex: $it" }
    ).joinToString(" • ").ifBlank { null }

    return ExtractionResult(
      title = titleVal.ifBlank { cleanTitle },
      artist = artistVal,
      detectedDelimiter = if (config.artistRegex.isNotBlank() || config.titleRegex.isNotBlank()) "regex" else "map",
      regexError = combinedErr
    )
  }

  private fun applyOptionalRegex(source: String, patternRaw: String): Pair<String, String?> {
    val pattern = patternRaw.trim()
    if (pattern.isEmpty() || source.isBlank()) return source to null

    val compiled = runCatching { Regex(pattern) }
    val regex = compiled.getOrNull()
      ?: return source to (compiled.exceptionOrNull()?.message?.lineSequence()?.firstOrNull() ?: "Invalid regex")

    val match = regex.find(source) ?: return source to null
    val extracted = if (match.groupValues.size >= 2 && match.groupValues[1].isNotBlank()) {
      match.groupValues[1].trim()
    } else {
      match.value.trim()
    }
    return extracted to null
  }
}
