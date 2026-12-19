package com.uncute.floatinglyrics.data

import com.uncute.floatinglyrics.lyrics.ExtractionConfig
import com.uncute.floatinglyrics.lyrics.LyricsProvider
import com.uncute.floatinglyrics.lyrics.SavedExtractionRule
import org.json.JSONArray
import org.json.JSONObject

enum class OverlayTextAlign(val key: String) {
  LEFT("left"),
  CENTER("center"),
  RIGHT("right");

  companion object {
    fun fromKey(key: String?): OverlayTextAlign =
      entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: LEFT
  }
}

data class OverlaySettings(
  val opacityPercent: Int = 70,                  // 5..100
  val cornerRadiusDp: Int = 14,                  // 0..28
  val titleSizeSp: Float = 16f,                  // 8..28
  val subtitleSizeSp: Float = 16f,               // 8..28 (kept equal for even lines)
  val widthDp: Int = 280,                        // 160..fullDisplayWidthDp
  val heightDp: Int = 54,                        // 20..400
  val textAlign: OverlayTextAlign = OverlayTextAlign.LEFT,
  val showStatusDot: Boolean = false,
  val clickThrough: Boolean = false,
  val showTitleArtistFirstLine: Boolean = false,
  val lineCount: Int = 2,                        // 1..20
  val activeLineRow: Int = 1,                    // 1..lineCount (which row displays the current lyric)
  val positionX: Int = 0,
  val positionY: Int = 120,
  val isHorizontallyCentered: Boolean = true,
  val isFullWidth: Boolean = false,
  val providerOrder: List<String> = LyricsProvider.DEFAULT_ORDER_KEYS,
  val enabledProviders: Set<String> = LyricsProvider.DEFAULT_ENABLED_KEYS,
  val selectedNotificationPackage: String = "",  // "" = Currently Playing (Auto)
  val timelineOffsetMs: Long = 0L,               // -20000..+20000
  val syncGlobalOffsetWithLines: Boolean = true,
  val syncedLinesHalfWindow: Int = 4,            // 1..6 lines before & after active line
  val showArtistTitleFirstLineInSyncedLines: Boolean = false,
  val extraction: ExtractionConfig = ExtractionConfig(),
  val savedRules: List<SavedExtractionRule> = emptyList()
) {
  fun orderedProviders(): List<LyricsProvider> = LyricsProvider.normalizeOrder(providerOrder)

  fun orderedEnabledProviders(): List<LyricsProvider> {
    val active = orderedProviders().filter { it.key in enabledProviders }
    return active.ifEmpty { listOf(LyricsProvider.LRCLIB) }
  }

  fun clamped(maxWidthDp: Int): OverlaySettings {
    val safeMaxWidth = maxWidthDp.coerceAtLeast(MIN_WIDTH_DP)
    val resolvedWidth = if (isFullWidth) safeMaxWidth else widthDp.coerceIn(MIN_WIDTH_DP, safeMaxWidth)
    val normalizedOrder = LyricsProvider.normalizeOrder(providerOrder).map { it.key }
    val validEnabled = enabledProviders.filter { LyricsProvider.fromKey(it) != null }.toSet()
      .ifEmpty { setOf(normalizedOrder.first()) }

    val safeLines = lineCount.coerceIn(MIN_LINES, MAX_LINES)
    return copy(
      opacityPercent = opacityPercent.coerceIn(MIN_OPACITY, MAX_OPACITY),
      cornerRadiusDp = cornerRadiusDp.coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP),
      titleSizeSp = titleSizeSp.coerceIn(MIN_FONT_SP, MAX_FONT_SP),
      subtitleSizeSp = subtitleSizeSp.coerceIn(MIN_FONT_SP, MAX_FONT_SP),
      widthDp = resolvedWidth,
      heightDp = heightDp.coerceIn(MIN_HEIGHT_DP, MAX_HEIGHT_DP),
      lineCount = safeLines,
      activeLineRow = activeLineRow.coerceIn(1, safeLines),
      providerOrder = normalizedOrder,
      enabledProviders = validEnabled,
      timelineOffsetMs = timelineOffsetMs.coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS),
      syncedLinesHalfWindow = syncedLinesHalfWindow.coerceIn(MIN_SYNCED_HALF_WINDOW, MAX_SYNCED_HALF_WINDOW),
      isFullWidth = resolvedWidth >= safeMaxWidth
    )
  }

  fun toJsonString(): String {
    val json = JSONObject().apply {
      put("schemaVersion", 4)
      put("opacityPercent", opacityPercent)
      put("cornerRadiusDp", cornerRadiusDp)
      put("titleSizeSp", titleSizeSp.toDouble())
      put("subtitleSizeSp", subtitleSizeSp.toDouble())
      put("widthDp", widthDp)
      put("heightDp", heightDp)
      put("textAlign", textAlign.key)
      put("showStatusDot", showStatusDot)
      put("clickThrough", clickThrough)
      put("showTitleArtistFirstLine", showTitleArtistFirstLine)
      put("lineCount", lineCount)
      put("activeLineRow", activeLineRow)
      put("positionX", positionX)
      put("positionY", positionY)
      put("isHorizontallyCentered", isHorizontallyCentered)
      put("isFullWidth", isFullWidth)
      put("providerOrder", JSONArray(providerOrder))
      put("enabledProviders", JSONArray(enabledProviders.toList()))
      put("selectedNotificationPackage", selectedNotificationPackage)
      put("timelineOffsetMs", timelineOffsetMs)
      put("syncGlobalOffsetWithLines", syncGlobalOffsetWithLines)
      put("syncedLinesHalfWindow", syncedLinesHalfWindow)
      put("showArtistTitleFirstLineInSyncedLines", showArtistTitleFirstLineInSyncedLines)
      put("extraction", extraction.toJsonObject())
      put("savedRules", JSONArray().apply {
        savedRules.forEach { put(it.toJsonObject()) }
      })
    }
    return json.toString(2)
  }

  companion object {
    const val MIN_OPACITY = 5
    const val MAX_OPACITY = 100
    const val MIN_CORNER_RADIUS_DP = 0
    const val MAX_CORNER_RADIUS_DP = 28
    const val MIN_FONT_SP = 8f
    const val MAX_FONT_SP = 28f
    const val MIN_WIDTH_DP = 160
    const val MIN_HEIGHT_DP = 20
    const val MAX_HEIGHT_DP = 400
    const val COMPACT_HEIGHT_THRESHOLD_DP = 34
    const val NO_GAP_HEIGHT_THRESHOLD_DP = 46
    const val MIN_LINES = 1
    const val MAX_LINES = 20
    const val MIN_OFFSET_MS = -20_000L
    const val MAX_OFFSET_MS = 20_000L
    const val MIN_SYNCED_HALF_WINDOW = 1
    const val MAX_SYNCED_HALF_WINDOW = 6

    fun fromJsonString(raw: String, maxWidthDp: Int): Result<OverlaySettings> = runCatching {
      val json = JSONObject(raw)
      val defaults = OverlaySettings()

      val orderList = json.optJSONArray("providerOrder")?.let { arr ->
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
      } ?: defaults.providerOrder

      val enabledSet = json.optJSONArray("enabledProviders")?.let { arr ->
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
      } ?: run {
        if (json.has("useLrclib") || json.has("useUnison")) {
          buildSet {
            if (json.optBoolean("useLrclib", true)) add(LyricsProvider.LRCLIB.key)
            if (json.optBoolean("useUnison", true)) add(LyricsProvider.UNISON.key)
            add(LyricsProvider.LRCMUX.key)
          }
        } else {
          defaults.enabledProviders
        }
      }

      val extraction = ExtractionConfig.fromJsonObject(json.optJSONObject("extraction"))
      val savedRules = json.optJSONArray("savedRules")?.let { arr ->
        (0 until arr.length()).mapNotNull { idx ->
          arr.optJSONObject(idx)?.let { SavedExtractionRule.fromJsonObject(it) }
        }
      } ?: emptyList()

      OverlaySettings(
        opacityPercent = json.optInt("opacityPercent", defaults.opacityPercent),
        cornerRadiusDp = json.optInt("cornerRadiusDp", defaults.cornerRadiusDp),
        titleSizeSp = json.optDouble("titleSizeSp", defaults.titleSizeSp.toDouble()).toFloat(),
        subtitleSizeSp = json.optDouble("subtitleSizeSp", defaults.subtitleSizeSp.toDouble()).toFloat(),
        widthDp = json.optInt("widthDp", defaults.widthDp),
        heightDp = json.optInt("heightDp", defaults.heightDp),
        textAlign = OverlayTextAlign.fromKey(json.optString("textAlign", defaults.textAlign.key)),
        showStatusDot = json.optBoolean("showStatusDot", false),
        clickThrough = json.optBoolean("clickThrough", defaults.clickThrough),
        showTitleArtistFirstLine = json.optBoolean("showTitleArtistFirstLine", defaults.showTitleArtistFirstLine),
        lineCount = json.optInt("lineCount", defaults.lineCount),
        activeLineRow = json.optInt("activeLineRow", defaults.activeLineRow),
        positionX = json.optInt("positionX", defaults.positionX),
        positionY = json.optInt("positionY", defaults.positionY),
        isHorizontallyCentered = json.optBoolean("isHorizontallyCentered", defaults.isHorizontallyCentered),
        isFullWidth = json.optBoolean("isFullWidth", defaults.isFullWidth),
        providerOrder = orderList,
        enabledProviders = enabledSet,
        selectedNotificationPackage = json.optString("selectedNotificationPackage", defaults.selectedNotificationPackage),
        timelineOffsetMs = json.optLong("timelineOffsetMs", defaults.timelineOffsetMs),
        syncGlobalOffsetWithLines = json.optBoolean("syncGlobalOffsetWithLines", defaults.syncGlobalOffsetWithLines),
        syncedLinesHalfWindow = json.optInt("syncedLinesHalfWindow", defaults.syncedLinesHalfWindow),
        showArtistTitleFirstLineInSyncedLines = json.optBoolean(
          "showArtistTitleFirstLineInSyncedLines",
          defaults.showArtistTitleFirstLineInSyncedLines
        ),
        extraction = extraction,
        savedRules = savedRules
      ).clamped(maxWidthDp)
    }
  }
}
