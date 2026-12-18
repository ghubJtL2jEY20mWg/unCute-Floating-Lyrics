package com.uncute.floatinglyrics.lyrics

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

object LyricsParser {

  private val lrcTimestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
  private val lrcOffsetRegex = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
  private val inlineWordTagRegex = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

  fun parseLrc(raw: String): List<LyricLine> {
    if (raw.isBlank()) return emptyList()
    val headerOffsetMs = lrcOffsetRegex.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
    val result = mutableListOf<LyricLine>()

    raw.lineSequence().forEach { line ->
      val trimmed = line.trim()
      if (trimmed.isEmpty()) return@forEach
      val matches = lrcTimestampRegex.findAll(trimmed).toList()
      if (matches.isEmpty()) return@forEach

      val text = trimmed
        .replace(lrcTimestampRegex, "")
        .replace(inlineWordTagRegex, "")
        .replace(Regex("""\s+"""), " ")
        .trim()

      matches.forEach { match ->
        val min = match.groupValues[1].toLongOrNull() ?: 0L
        val sec = match.groupValues[2].toLongOrNull() ?: 0L
        val fracRaw = match.groupValues[3]
        val millis = when (fracRaw.length) {
          0 -> 0L
          1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
          2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
          else -> fracRaw.take(3).toLongOrNull() ?: 0L
        }
        val timeMs = (min * 60_000L + sec * 1_000L + millis + headerOffsetMs).coerceAtLeast(0L)
        if (text.isNotEmpty()) {
          result.add(LyricLine(timeMs = timeMs, text = text))
        }
      }
    }

    return result.sortedBy { it.timeMs }
  }

  fun parseTtml(xml: String): List<LyricLine> {
    if (xml.isBlank()) return emptyList()
    val lines = mutableListOf<LyricLine>()
    runCatching {
      val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
      val parser = factory.newPullParser()
      parser.setInput(StringReader(xml))

      var eventType = parser.eventType
      var inParagraph = false
      var currentBeginMs = -1L
      val textBuffer = StringBuilder()

      while (eventType != XmlPullParser.END_DOCUMENT) {
        when (eventType) {
          XmlPullParser.START_TAG -> {
            val tagName = parser.name?.substringAfter(':')?.lowercase()
            if (tagName == "p") {
              inParagraph = true
              textBuffer.setLength(0)
              val beginAttr = parser.getAttributeValue(null, "begin")
                ?: parser.getAttributeValue(null, "ttml:begin")
              currentBeginMs = parseTtmlTimestamp(beginAttr)
            } else if (inParagraph && tagName == "br") {
              if (textBuffer.isNotEmpty() && !textBuffer.endsWith(" ")) {
                textBuffer.append(' ')
              }
            }
          }

          XmlPullParser.TEXT -> {
            if (inParagraph) {
              val chunk = parser.text
              if (!chunk.isNullOrEmpty()) {
                textBuffer.append(chunk)
              }
            }
          }

          XmlPullParser.END_TAG -> {
            val tagName = parser.name?.substringAfter(':')?.lowercase()
            if (tagName == "p" && inParagraph) {
              val cleanText = textBuffer.toString().replace(Regex("""\s+"""), " ").trim()
              if (cleanText.isNotEmpty() && currentBeginMs >= 0L) {
                lines.add(LyricLine(timeMs = currentBeginMs, text = cleanText))
              }
              inParagraph = false
              currentBeginMs = -1L
            }
          }
        }
        eventType = parser.next()
      }
    }
    return lines.sortedBy { it.timeMs }
  }

  fun parsePlain(raw: String, durationSec: Double? = null): List<LyricLine> {
    val nonEmpty = raw.lineSequence()
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .toList()
    if (nonEmpty.isEmpty()) return emptyList()
    val totalMs = ((durationSec ?: 180.0) * 1000.0).toLong().coerceAtLeast(30_000L)
    val stepMs = (totalMs / nonEmpty.size.coerceAtLeast(1)).coerceIn(2_500L, 6_000L)
    return nonEmpty.mapIndexed { index, text ->
      LyricLine(timeMs = index * stepMs, text = text)
    }
  }

  fun parseTtmlTimestamp(value: String?): Long {
    val raw = value?.trim()?.lowercase() ?: return -1L
    if (raw.isEmpty()) return -1L

    if (raw.endsWith("ms")) {
      return raw.removeSuffix("ms").toDoubleOrNull()?.toLong()?.coerceAtLeast(0L) ?: -1L
    }
    if (raw.endsWith("s") && !raw.contains(':')) {
      val secs = raw.removeSuffix("s").toDoubleOrNull() ?: return -1L
      return (secs * 1000.0).toLong().coerceAtLeast(0L)
    }

    val parts = raw.split(':')
    return when (parts.size) {
      1 -> {
        val secs = parts[0].toDoubleOrNull() ?: return -1L
        (secs * 1000.0).toLong().coerceAtLeast(0L)
      }
      2 -> {
        val min = parts[0].toLongOrNull() ?: return -1L
        val sec = parts[1].toDoubleOrNull() ?: return -1L
        (min * 60_000L + (sec * 1000.0).toLong()).coerceAtLeast(0L)
      }
      3 -> {
        val hrs = parts[0].toLongOrNull() ?: return -1L
        val min = parts[1].toLongOrNull() ?: return -1L
        val sec = parts[2].toDoubleOrNull() ?: return -1L
        (hrs * 3_600_000L + min * 60_000L + (sec * 1000.0).toLong()).coerceAtLeast(0L)
      }
      else -> -1L
    }
  }
}
