package com.example

import com.example.lyrics.ExtractionConfig
import com.example.lyrics.ExtractionMode
import com.example.lyrics.FieldOrder
import com.example.lyrics.IcyRadioMonitor
import com.example.lyrics.LyricsParser
import com.example.lyrics.LyricsProvider
import com.example.lyrics.ManualOverrideTracker
import com.example.lyrics.MetadataExtractor
import com.example.lyrics.MetadataField
import com.example.lyrics.RawMetadataBundle
import com.example.lyrics.SavedExtractionRule
import com.example.lyrics.SplitMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
  fun capturePreCleaning_stripsAlbumSuffixAndKeepsRadioAndHyphenatedNamesIntact() {
    // Exact album match
    assertEquals(
      "Pink Floyd",
      MetadataExtractor.stripAlbumFromArtist("Pink Floyd - The Dark Side of the Moon", "The Dark Side of the Moon")
    )
    // Truncated notification album suffix
    assertEquals(
      "The Beatles",
      MetadataExtractor.stripAlbumFromArtist("The Beatles — Abbey Ro…", "Abbey Road (Remastered)")
    )
    // Finite duration with blank album preserves hyphenated artist name
    val hyphenated = MetadataExtractor.resolvePreferredCaptureFields(
      notifTitle = "Physical",
      notifText = "Olivia Newton-John",
      notifSubText = "",
      sessionTitle = "Physical",
      sessionArtist = "Olivia Newton-John",
      sessionAlbum = "",
      durationMs = 223_000L
    )
    assertEquals("Olivia Newton-John", hyphenated.rawText)

    // Finite duration with spaced separator and blank album strips album part
    val withSpacedAlbum = MetadataExtractor.resolvePreferredCaptureFields(
      notifTitle = "Time",
      notifText = "Pink Floyd - Dark Side",
      notifSubText = "",
      sessionTitle = "Time",
      sessionArtist = "Pink Floyd - Dark Side",
      sessionAlbum = "",
      durationMs = 413_000L
    )
    assertEquals("Pink Floyd", withSpacedAlbum.rawText)

    // Live radio (duration == 0) leaves "Artist - Title" intact
    val liveRadio = MetadataExtractor.resolvePreferredCaptureFields(
      notifTitle = "Metal FM",
      notifText = "King Diamond - The Invisible Guests",
      notifSubText = "",
      sessionTitle = "Metal FM",
      sessionArtist = "King Diamond - The Invisible Guests",
      sessionAlbum = "",
      durationMs = 0L
    )
    assertEquals("King Diamond - The Invisible Guests", liveRadio.rawText)
  }

  @Test
  fun metadataExtractor_offModeIsDirectPassThrough() {
    val bundle = RawMetadataBundle(
      rawTitle = "  Now Playing: Bohemian Rhapsody [LIVE]  ",
      rawText = "  Queen (Remastered)  "
    )
    val result = MetadataExtractor.extract(bundle, ExtractionConfig(mode = ExtractionMode.OFF))
    assertEquals("Now Playing: Bohemian Rhapsody [LIVE]", result.cleanTitle)
    assertEquals("Queen (Remastered)", result.cleanArtist)
    assertNull(result.matchedDelimiter)
  }

  @Test
  fun metadataExtractor_easySplitAutoCustomRegexAndFallback() {
    // Auto-detect radio split with Now Playing prefix and [LIVE] / (Radio Edit) cleanup
    val radioBundle = RawMetadataBundle(
      rawTitle = "Classic Rock 101.5 FM",
      rawText = "Now Playing: Queen - Bohemian Rhapsody [LIVE] (Radio Edit)"
    )
    val autoResult = MetadataExtractor.extract(radioBundle, ExtractionConfig())
    assertEquals("Queen", autoResult.cleanArtist)
    assertEquals("Bohemian Rhapsody", autoResult.cleanTitle)
    assertEquals("-", autoResult.matchedDelimiter)

    // Auto-detect " by " delimiter case-insensitively with TITLE_ARTIST order
    val byBundle = RawMetadataBundle(rawTitle = "Station", rawText = "The Chain BY Fleetwood Mac")
    val byResult = MetadataExtractor.extract(
      byBundle,
      ExtractionConfig(fieldOrder = FieldOrder.TITLE_ARTIST)
    )
    assertEquals("Fleetwood Mac", byResult.cleanArtist)
    assertEquals("The Chain", byResult.cleanTitle)
    assertEquals("by", byResult.matchedDelimiter)

    // Dual-behavior fallback for local player whose Artist field has no delimiter
    val localBundle = RawMetadataBundle(rawTitle = "Instant Crush", rawText = "Daft Punk")
    val localResult = MetadataExtractor.extract(localBundle, ExtractionConfig())
    assertEquals("Daft Punk", localResult.cleanArtist)
    assertEquals("Instant Crush", localResult.cleanTitle)
    assertNull(localResult.matchedDelimiter)

    // Custom delimiter
    val customBundle = RawMetadataBundle(rawTitle = "Station", rawText = "Muse :: Hysteria")
    val customResult = MetadataExtractor.extract(
      customBundle,
      ExtractionConfig(splitMethod = SplitMethod.CUSTOM_DELIMITER, customDelimiter = " :: ")
    )
    assertEquals("Muse", customResult.cleanArtist)
    assertEquals("Hysteria", customResult.cleanTitle)
    assertEquals("::", customResult.matchedDelimiter)

    // Invalid regex never crashes and populates regexError
    val badRegexResult = MetadataExtractor.extract(
      radioBundle,
      ExtractionConfig(splitMethod = SplitMethod.REGEX, regexPattern = "[unclosed")
    )
    assertNotNull(badRegexResult.regexError)
  }

  @Test
  fun metadataExtractor_fieldRegexAndIndependentErrors() {
    val bundle = RawMetadataBundle(
      rawTitle = "Station",
      rawText = "Daft Punk | Instant Crush [FM]"
    )
    val config = ExtractionConfig(
      mode = ExtractionMode.FIELD_REGEX,
      artistField = MetadataField.TEXT,
      titleField = MetadataField.TEXT,
      artistRegex = """^(.+?)\s*\|""",
      titleRegex = """\|\s*(.+)$"""
    )
    val result = MetadataExtractor.extract(bundle, config)
    assertEquals("Daft Punk", result.cleanArtist)
    assertEquals("Instant Crush", result.cleanTitle)
    assertEquals("Field + Regex", result.matchedDelimiter)
    assertNull(result.artistRegexError)
    assertNull(result.titleRegexError)

    val badResult = MetadataExtractor.extract(
      bundle,
      config.copy(artistRegex = "[bad", titleRegex = "(also_bad")
    )
    assertNotNull(badResult.artistRegexError)
    assertNotNull(badResult.titleRegexError)
  }

  @Test
  fun metadataExtractor_ruleMatchingPrioritizesSpecificOverCatchAll() {
    val catchAll = SavedExtractionRule(
      id = "r_all",
      name = "Catch-all",
      sourceFilter = "*",
      config = ExtractionConfig(mode = ExtractionMode.OFF)
    )
    val radioRule = SavedExtractionRule(
      id = "r_radio",
      name = "Radio Paradise",
      sourceFilter = "paradise, com.radioparadise",
      config = ExtractionConfig(mode = ExtractionMode.EASY_SPLIT, fieldOrder = FieldOrder.TITLE_ARTIST)
    )

    val rpBundle = RawMetadataBundle(sourceLabel = "Radio Paradise", sourcePackage = "com.radioparadise.app")
    assertEquals("r_radio", MetadataExtractor.matchRule(rpBundle, listOf(catchAll, radioRule))?.id)

    val otherBundle = RawMetadataBundle(sourceLabel = "Spotify", sourcePackage = "com.spotify.music")
    assertEquals("r_all", MetadataExtractor.matchRule(otherBundle, listOf(catchAll, radioRule))?.id)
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

  @Test
  fun manualOverrideTracker_pinsAcrossNotificationsAndBroadcastsUntilSongChanges() {
    val tracker = ManualOverrideTracker()
    val radioMediaKey = ManualOverrideTracker.buildMediaKey(
      "com.radio.app",
      "Radio Stream 101",
      "Queen - Bohemian Rhapsody (Live)"
    )
    val radioExtractedKey = "queen|bohemian rhapsody (live)"

    assertFalse(tracker.onExternalMediaDetected(radioMediaKey, radioExtractedKey))
    assertTrue(tracker.hasDetectedExternalMedia)

    tracker.pinCurrentExternalMedia()
    assertTrue(tracker.onExternalMediaDetected(radioMediaKey, radioExtractedKey))

    val broadcastKey = ManualOverrideTracker.buildMediaKey(
      "broadcast",
      "Bohemian Rhapsody (Live)",
      "Queen"
    )
    assertTrue(tracker.onExternalMediaDetected(broadcastKey, radioExtractedKey))

    val nextMediaKey = ManualOverrideTracker.buildMediaKey(
      "com.radio.app",
      "Radio Stream 101",
      "Pink Floyd - Time"
    )
    assertFalse(tracker.onExternalMediaDetected(nextMediaKey, "pink floyd|time"))
    tracker.clearOverride()
    assertFalse(tracker.onExternalMediaDetected(nextMediaKey, "pink floyd|time"))
  }
}
