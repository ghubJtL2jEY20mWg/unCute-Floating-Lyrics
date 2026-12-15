package com.example

import com.example.lyrics.ExtractionMode
import com.example.lyrics.FieldOrder
import com.example.lyrics.IcyRadioMonitor
import com.example.lyrics.LyricsParser
import com.example.lyrics.LyricsProvider
import com.example.lyrics.MetadataExtractionConfig
import com.example.lyrics.MetadataExtractor
import com.example.lyrics.MetadataSourceField
import com.example.lyrics.SplitMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun parseLrc_handlesTimestampsAndOffset() {
    val lrc = """
      [offset:500]
      [00:10.00] First line
      [00:14.25][01:02.50] Repeated chorus
    """.trimIndent()
    val lines = LyricsParser.parseLrc(lrc)
    assertEquals(3, lines.size)
    assertEquals(10_500L, lines[0].timeMs)
    assertEquals("First line", lines[0].text)
    assertEquals(14_750L, lines[1].timeMs)
    assertEquals("Repeated chorus", lines[1].text)
    assertEquals(63_000L, lines[2].timeMs)
  }

  @Test
  fun parseTtmlTimestamp_supportsStandardFormats() {
    assertEquals(1_250L, LyricsParser.parseTtmlTimestamp("00:01.250"))
    assertEquals(65_500L, LyricsParser.parseTtmlTimestamp("00:01:05.500"))
    assertEquals(12_340L, LyricsParser.parseTtmlTimestamp("12.34s"))
    assertEquals(750L, LyricsParser.parseTtmlTimestamp("750ms"))
  }

  @Test
  fun icyMonitor_extractsStreamTitleAndSplitsArtistTrack() {
    val title = IcyRadioMonitor.extractStreamTitle("StreamTitle='Fleetwood Mac - The Chain';StreamUrl='';")
    assertEquals("Fleetwood Mac - The Chain", title)
    val parsed = IcyRadioMonitor.parseArtistAndTitle(title!!, "ICY Radio")
    assertNotNull(parsed)
    assertEquals("Fleetwood Mac", parsed!!.artist)
    assertEquals("The Chain", parsed.title)
  }

  @Test
  fun metadataExtractor_easySplitArtistFieldForRadio() {
    val config = MetadataExtractionConfig(
      mode = ExtractionMode.EASY_SPLIT,
      sourceField = MetadataSourceField.ARTIST,
      splitMethod = SplitMethod.AUTO,
      fieldOrder = FieldOrder.ARTIST_TITLE
    )
    val result = MetadataExtractor.extract(
      rawTitle = "Classic Rock 101.5 FM",
      rawArtist = "Queen - Bohemian Rhapsody",
      config = config
    )
    assertEquals("Queen", result.artist)
    assertEquals("Bohemian Rhapsody", result.title)
    assertNull(result.regexError)
  }

  @Test
  fun metadataExtractor_fieldRegexAndInvalidRegexSafety() {
    val config = MetadataExtractionConfig(
      mode = ExtractionMode.FIELD_REGEX,
      artistSourceField = MetadataSourceField.ARTIST,
      titleSourceField = MetadataSourceField.ARTIST,
      artistRegex = """^(.+?)\s*\|""",
      titleRegex = """\|\s*(.+)$"""
    )
    val result = MetadataExtractor.extract(
      rawTitle = "Station",
      rawArtist = "Daft Punk | Instant Crush",
      config = config
    )
    assertEquals("Daft Punk", result.artist)
    assertEquals("Instant Crush", result.title)
    assertNull(result.regexError)

    val badRegexConfig = config.copy(artistRegex = "[unclosed")
    val badResult = MetadataExtractor.extract("Station", "Daft Punk | Instant Crush", badRegexConfig)
    assertNotNull(badResult.regexError)
  }

  @Test
  fun providerOrder_normalizesDefaultAndCustomPriority() {
    val defaultOrder = LyricsProvider.DEFAULT_ORDER
    assertEquals(
      listOf(LyricsProvider.LRCLIB, LyricsProvider.UNISON, LyricsProvider.LRCMUX, LyricsProvider.KARALYR),
      defaultOrder
    )
    val custom = LyricsProvider.normalizeOrder(listOf("karalyr", "lrcmux"))
    assertEquals(
      listOf(LyricsProvider.KARALYR, LyricsProvider.LRCMUX, LyricsProvider.LRCLIB, LyricsProvider.UNISON),
      custom
    )
  }
}
