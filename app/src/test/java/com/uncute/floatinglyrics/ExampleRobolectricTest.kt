package com.uncute.floatinglyrics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.uncute.floatinglyrics.data.OverlaySettings
import com.uncute.floatinglyrics.data.OverlayTextAlign
import com.uncute.floatinglyrics.lyrics.LyricsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("unCute Floating Lyrics", appName)
  }

  @Test
  fun `parse lrc and ttml lyrics`() {
    val lrc = LyricsParser.parseLrc("[00:12.34] Hello world\n[00:15.50] Second line")
    assertEquals(2, lrc.size)
    assertEquals(12340L, lrc[0].timeMs)
    assertEquals("Hello world", lrc[0].text)

    val ttml = """
      <tt xmlns="http://www.w3.org/ns/ttml">
        <body><div>
          <p begin="00:01.250" end="00:04.000"><span>First</span> <span>lyric</span></p>
        </div></body>
      </tt>
    """.trimIndent()
    val parsedTtml = LyricsParser.parseTtml(ttml)
    assertEquals(1, parsedTtml.size)
    assertEquals(1250L, parsedTtml[0].timeMs)
    assertEquals("First lyric", parsedTtml[0].text)
  }

  @Test
  fun `overlay settings json round trip`() {
    val original = OverlaySettings(
      opacityPercent = 60,
      cornerRadiusDp = 18,
      titleSizeSp = 18f,
      subtitleSizeSp = 12f,
      widthDp = 300,
      heightDp = 32,
      textAlign = OverlayTextAlign.CENTER,
      showStatusDot = false,
      clickThrough = true,
      lineCount = 3,
      timelineOffsetMs = -750L
    )
    val restored = OverlaySettings.fromJsonString(original.toJsonString(), maxWidthDp = 412)
    assertTrue(restored.isSuccess)
    assertEquals(original, restored.getOrThrow())
  }
}
