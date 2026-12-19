package com.uncute.floatinglyrics.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.uncute.floatinglyrics.lyrics.ExtractionConfig
import com.uncute.floatinglyrics.lyrics.ExtractionMode
import com.uncute.floatinglyrics.lyrics.FieldOrder
import com.uncute.floatinglyrics.lyrics.LyricsProvider
import com.uncute.floatinglyrics.lyrics.MetadataField
import com.uncute.floatinglyrics.lyrics.SavedExtractionRule
import com.uncute.floatinglyrics.lyrics.SplitMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.overlaySettingsDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "floating_lyrics_settings"
)

class SettingsRepository(private val context: Context) {

  private object Keys {
    val OPACITY_PERCENT = intPreferencesKey("opacity_percent")
    val CORNER_RADIUS_DP = intPreferencesKey("corner_radius_dp")
    val TITLE_SIZE_SP = floatPreferencesKey("title_size_sp")
    val SUBTITLE_SIZE_SP = floatPreferencesKey("subtitle_size_sp")
    val WIDTH_DP = intPreferencesKey("width_dp")
    val HEIGHT_DP = intPreferencesKey("height_dp")
    val TEXT_ALIGN = stringPreferencesKey("text_align")
    val SHOW_STATUS_DOT = booleanPreferencesKey("show_status_dot")
    val CLICK_THROUGH = booleanPreferencesKey("click_through")
    val SHOW_TITLE_ARTIST_FIRST_LINE = booleanPreferencesKey("show_title_artist_first_line")
    val LINE_COUNT = intPreferencesKey("line_count")
    val ACTIVE_LINE_ROW = intPreferencesKey("active_line_row")
    val POSITION_X = intPreferencesKey("position_x")
    val POSITION_Y = intPreferencesKey("position_y")
    val IS_HORIZONTALLY_CENTERED = booleanPreferencesKey("is_horizontally_centered")
    val IS_FULL_WIDTH = booleanPreferencesKey("is_full_width")
    val PROVIDER_ORDER = stringPreferencesKey("provider_order")
    val ENABLED_PROVIDERS = stringPreferencesKey("enabled_providers")
    val SELECTED_NOTIFICATION_PKG = stringPreferencesKey("selected_notification_pkg")
    val TIMELINE_OFFSET_MS = longPreferencesKey("timeline_offset_ms")
    val SYNC_GLOBAL_OFFSET_WITH_LINES = booleanPreferencesKey("sync_global_offset_with_lines")
    val SYNCED_LINES_HALF_WINDOW = intPreferencesKey("synced_lines_half_window")
    val SHOW_ARTIST_TITLE_IN_SYNCED_LINES = booleanPreferencesKey("show_artist_title_in_synced_lines")

    val EXT_MODE = stringPreferencesKey("ext_mode")
    val EXT_SOURCE_FIELD = stringPreferencesKey("ext_source_field")
    val EXT_SPLIT_METHOD = stringPreferencesKey("ext_split_method")
    val EXT_CUSTOM_DELIMITER = stringPreferencesKey("ext_custom_delimiter")
    val EXT_REGEX_PATTERN = stringPreferencesKey("ext_split_regex")
    val EXT_FIELD_ORDER = stringPreferencesKey("ext_field_order")
    val EXT_ARTIST_FIELD = stringPreferencesKey("ext_artist_source")
    val EXT_TITLE_FIELD = stringPreferencesKey("ext_title_source")
    val EXT_ARTIST_REGEX = stringPreferencesKey("ext_artist_regex")
    val EXT_TITLE_REGEX = stringPreferencesKey("ext_title_regex")
    val EXT_STRIP_NOW_PLAYING = booleanPreferencesKey("ext_strip_now_playing")
    val EXT_STRIP_BRACKETED_TAGS = booleanPreferencesKey("ext_strip_bracketed_tags")
    val EXT_SAVED_RULES = stringPreferencesKey("ext_saved_rules_json")
  }

  val settingsFlow: Flow<OverlaySettings> = context.overlaySettingsDataStore.data.map { prefs ->
    val defaults = OverlaySettings()
    val rawOrder = prefs[Keys.PROVIDER_ORDER]
    val providerOrder = if (!rawOrder.isNullOrBlank()) {
      LyricsProvider.normalizeOrder(rawOrder.split(",")).map { it.key }
    } else {
      defaults.providerOrder
    }

    val rawEnabled = prefs[Keys.ENABLED_PROVIDERS]
    val enabledProviders = if (rawEnabled != null) {
      rawEnabled.split(",")
        .map { it.trim() }
        .filter { LyricsProvider.fromKey(it) != null }
        .toSet()
        .ifEmpty { setOf(providerOrder.first()) }
    } else {
      defaults.enabledProviders
    }

    val extDefaults = defaults.extraction
    val extraction = ExtractionConfig(
      mode = ExtractionMode.fromKey(prefs[Keys.EXT_MODE] ?: extDefaults.mode.key),
      sourceField = MetadataField.fromKey(prefs[Keys.EXT_SOURCE_FIELD] ?: extDefaults.sourceField.key),
      splitMethod = SplitMethod.fromKey(prefs[Keys.EXT_SPLIT_METHOD] ?: extDefaults.splitMethod.key),
      customDelimiter = prefs[Keys.EXT_CUSTOM_DELIMITER] ?: extDefaults.customDelimiter,
      regexPattern = prefs[Keys.EXT_REGEX_PATTERN] ?: extDefaults.regexPattern,
      fieldOrder = FieldOrder.fromKey(prefs[Keys.EXT_FIELD_ORDER] ?: extDefaults.fieldOrder.key),
      artistField = MetadataField.fromKey(prefs[Keys.EXT_ARTIST_FIELD] ?: extDefaults.artistField.key),
      artistRegex = prefs[Keys.EXT_ARTIST_REGEX] ?: extDefaults.artistRegex,
      titleField = MetadataField.fromKey(prefs[Keys.EXT_TITLE_FIELD] ?: extDefaults.titleField.key),
      titleRegex = prefs[Keys.EXT_TITLE_REGEX] ?: extDefaults.titleRegex,
      stripNowPlayingPrefix = prefs[Keys.EXT_STRIP_NOW_PLAYING] ?: extDefaults.stripNowPlayingPrefix,
      stripBracketedTags = prefs[Keys.EXT_STRIP_BRACKETED_TAGS] ?: extDefaults.stripBracketedTags
    )

    val savedRules = SavedExtractionRule.listFromJsonString(prefs[Keys.EXT_SAVED_RULES])

    OverlaySettings(
      opacityPercent = (prefs[Keys.OPACITY_PERCENT] ?: defaults.opacityPercent)
        .coerceIn(OverlaySettings.MIN_OPACITY, OverlaySettings.MAX_OPACITY),
      cornerRadiusDp = (prefs[Keys.CORNER_RADIUS_DP] ?: defaults.cornerRadiusDp)
        .coerceIn(OverlaySettings.MIN_CORNER_RADIUS_DP, OverlaySettings.MAX_CORNER_RADIUS_DP),
      titleSizeSp = (prefs[Keys.TITLE_SIZE_SP] ?: defaults.titleSizeSp)
        .coerceIn(OverlaySettings.MIN_FONT_SP, OverlaySettings.MAX_FONT_SP),
      subtitleSizeSp = (prefs[Keys.SUBTITLE_SIZE_SP] ?: defaults.subtitleSizeSp)
        .coerceIn(OverlaySettings.MIN_FONT_SP, OverlaySettings.MAX_FONT_SP),
      widthDp = (prefs[Keys.WIDTH_DP] ?: defaults.widthDp).coerceAtLeast(OverlaySettings.MIN_WIDTH_DP),
      heightDp = (prefs[Keys.HEIGHT_DP] ?: defaults.heightDp)
        .coerceIn(OverlaySettings.MIN_HEIGHT_DP, OverlaySettings.MAX_HEIGHT_DP),
      textAlign = OverlayTextAlign.fromKey(prefs[Keys.TEXT_ALIGN]),
      showStatusDot = prefs[Keys.SHOW_STATUS_DOT] ?: false,
      clickThrough = prefs[Keys.CLICK_THROUGH] ?: defaults.clickThrough,
      showTitleArtistFirstLine = prefs[Keys.SHOW_TITLE_ARTIST_FIRST_LINE] ?: defaults.showTitleArtistFirstLine,
      lineCount = (prefs[Keys.LINE_COUNT] ?: defaults.lineCount)
        .coerceIn(OverlaySettings.MIN_LINES, OverlaySettings.MAX_LINES),
      activeLineRow = (prefs[Keys.ACTIVE_LINE_ROW] ?: defaults.activeLineRow)
        .coerceIn(1, (prefs[Keys.LINE_COUNT] ?: defaults.lineCount).coerceIn(OverlaySettings.MIN_LINES, OverlaySettings.MAX_LINES)),
      positionX = prefs[Keys.POSITION_X] ?: defaults.positionX,
      positionY = prefs[Keys.POSITION_Y] ?: defaults.positionY,
      isHorizontallyCentered = prefs[Keys.IS_HORIZONTALLY_CENTERED] ?: defaults.isHorizontallyCentered,
      isFullWidth = prefs[Keys.IS_FULL_WIDTH] ?: defaults.isFullWidth,
      providerOrder = providerOrder,
      enabledProviders = enabledProviders,
      selectedNotificationPackage = prefs[Keys.SELECTED_NOTIFICATION_PKG] ?: defaults.selectedNotificationPackage,
      timelineOffsetMs = (prefs[Keys.TIMELINE_OFFSET_MS] ?: defaults.timelineOffsetMs)
        .coerceIn(OverlaySettings.MIN_OFFSET_MS, OverlaySettings.MAX_OFFSET_MS),
      syncGlobalOffsetWithLines = prefs[Keys.SYNC_GLOBAL_OFFSET_WITH_LINES] ?: defaults.syncGlobalOffsetWithLines,
      syncedLinesHalfWindow = (prefs[Keys.SYNCED_LINES_HALF_WINDOW] ?: defaults.syncedLinesHalfWindow)
        .coerceIn(OverlaySettings.MIN_SYNCED_HALF_WINDOW, OverlaySettings.MAX_SYNCED_HALF_WINDOW),
      showArtistTitleFirstLineInSyncedLines = prefs[Keys.SHOW_ARTIST_TITLE_IN_SYNCED_LINES]
        ?: defaults.showArtistTitleFirstLineInSyncedLines,
      extraction = extraction,
      savedRules = savedRules
    )
  }

  suspend fun updateOpacity(percent: Int) {
    context.overlaySettingsDataStore.edit {
      it[Keys.OPACITY_PERCENT] = percent.coerceIn(OverlaySettings.MIN_OPACITY, OverlaySettings.MAX_OPACITY)
    }
  }

  suspend fun updateCornerRadius(dp: Int) {
    context.overlaySettingsDataStore.edit {
      it[Keys.CORNER_RADIUS_DP] = dp.coerceIn(OverlaySettings.MIN_CORNER_RADIUS_DP, OverlaySettings.MAX_CORNER_RADIUS_DP)
    }
  }

  suspend fun updateTitleSize(sp: Float) {
    val clamped = sp.coerceIn(OverlaySettings.MIN_FONT_SP, OverlaySettings.MAX_FONT_SP)
    context.overlaySettingsDataStore.edit {
      it[Keys.TITLE_SIZE_SP] = clamped
      it[Keys.SUBTITLE_SIZE_SP] = clamped
    }
  }

  suspend fun updateWidth(widthDp: Int, maxWidthDp: Int) {
    val safeMax = maxWidthDp.coerceAtLeast(OverlaySettings.MIN_WIDTH_DP)
    val clamped = widthDp.coerceIn(OverlaySettings.MIN_WIDTH_DP, safeMax)
    context.overlaySettingsDataStore.edit {
      it[Keys.WIDTH_DP] = clamped
      it[Keys.IS_FULL_WIDTH] = clamped >= safeMax
    }
  }

  suspend fun updateHeight(heightDp: Int) {
    context.overlaySettingsDataStore.edit {
      it[Keys.HEIGHT_DP] = heightDp.coerceIn(OverlaySettings.MIN_HEIGHT_DP, OverlaySettings.MAX_HEIGHT_DP)
    }
  }

  suspend fun updateTextAlign(align: OverlayTextAlign) {
    context.overlaySettingsDataStore.edit {
      it[Keys.TEXT_ALIGN] = align.key
    }
  }

  suspend fun updateClickThrough(enabled: Boolean) {
    context.overlaySettingsDataStore.edit {
      it[Keys.CLICK_THROUGH] = enabled
    }
  }

  suspend fun updateShowTitleArtistFirstLine(enabled: Boolean) {
    context.overlaySettingsDataStore.edit {
      it[Keys.SHOW_TITLE_ARTIST_FIRST_LINE] = enabled
    }
  }

  suspend fun updateLineCount(lines: Int) {
    val safeLines = lines.coerceIn(OverlaySettings.MIN_LINES, OverlaySettings.MAX_LINES)
    context.overlaySettingsDataStore.edit {
      it[Keys.LINE_COUNT] = safeLines
      val currentRow = it[Keys.ACTIVE_LINE_ROW] ?: 1
      if (currentRow > safeLines) {
        it[Keys.ACTIVE_LINE_ROW] = safeLines
      }
    }
  }

  suspend fun updateActiveLineRow(row: Int) {
    context.overlaySettingsDataStore.edit {
      val maxRows = (it[Keys.LINE_COUNT] ?: OverlaySettings().lineCount)
        .coerceIn(OverlaySettings.MIN_LINES, OverlaySettings.MAX_LINES)
      it[Keys.ACTIVE_LINE_ROW] = row.coerceIn(1, maxRows)
    }
  }

  suspend fun updatePosition(x: Int, y: Int, horizontallyCentered: Boolean) {
    context.overlaySettingsDataStore.edit {
      it[Keys.POSITION_X] = x
      it[Keys.POSITION_Y] = y
      it[Keys.IS_HORIZONTALLY_CENTERED] = horizontallyCentered
    }
  }

  suspend fun centerHorizontally(centeredX: Int) {
    context.overlaySettingsDataStore.edit {
      it[Keys.POSITION_X] = centeredX
      it[Keys.IS_HORIZONTALLY_CENTERED] = true
    }
  }

  suspend fun updateProviders(order: List<String>, enabled: Set<String>) {
    if (enabled.isEmpty()) return
    val normalized = LyricsProvider.normalizeOrder(order).map { it.key }
    context.overlaySettingsDataStore.edit {
      it[Keys.PROVIDER_ORDER] = normalized.joinToString(",")
      it[Keys.ENABLED_PROVIDERS] = enabled.joinToString(",")
    }
  }

  suspend fun updateSelectedNotificationPackage(packageName: String) {
    context.overlaySettingsDataStore.edit {
      it[Keys.SELECTED_NOTIFICATION_PKG] = packageName.trim()
    }
  }

  suspend fun updateTimelineOffset(offsetMs: Long) {
    context.overlaySettingsDataStore.edit {
      it[Keys.TIMELINE_OFFSET_MS] = offsetMs.coerceIn(OverlaySettings.MIN_OFFSET_MS, OverlaySettings.MAX_OFFSET_MS)
    }
  }

  suspend fun updateSyncGlobalOffsetWithLines(enabled: Boolean) {
    context.overlaySettingsDataStore.edit {
      it[Keys.SYNC_GLOBAL_OFFSET_WITH_LINES] = enabled
    }
  }

  suspend fun updateSyncedLinesHalfWindow(count: Int) {
    context.overlaySettingsDataStore.edit {
      it[Keys.SYNCED_LINES_HALF_WINDOW] = count.coerceIn(
        OverlaySettings.MIN_SYNCED_HALF_WINDOW,
        OverlaySettings.MAX_SYNCED_HALF_WINDOW
      )
    }
  }

  suspend fun updateShowArtistTitleFirstLineInSyncedLines(enabled: Boolean) {
    context.overlaySettingsDataStore.edit {
      it[Keys.SHOW_ARTIST_TITLE_IN_SYNCED_LINES] = enabled
    }
  }

  suspend fun updateExtractionConfig(config: ExtractionConfig) {
    context.overlaySettingsDataStore.edit {
      it[Keys.EXT_MODE] = config.mode.key
      it[Keys.EXT_SOURCE_FIELD] = config.sourceField.key
      it[Keys.EXT_SPLIT_METHOD] = config.splitMethod.key
      it[Keys.EXT_CUSTOM_DELIMITER] = config.customDelimiter
      it[Keys.EXT_REGEX_PATTERN] = config.regexPattern
      it[Keys.EXT_FIELD_ORDER] = config.fieldOrder.key
      it[Keys.EXT_ARTIST_FIELD] = config.artistField.key
      it[Keys.EXT_TITLE_FIELD] = config.titleField.key
      it[Keys.EXT_ARTIST_REGEX] = config.artistRegex
      it[Keys.EXT_TITLE_REGEX] = config.titleRegex
      it[Keys.EXT_STRIP_NOW_PLAYING] = config.stripNowPlayingPrefix
      it[Keys.EXT_STRIP_BRACKETED_TAGS] = config.stripBracketedTags
    }
  }

  suspend fun updateSavedRules(rules: List<SavedExtractionRule>) {
    context.overlaySettingsDataStore.edit {
      it[Keys.EXT_SAVED_RULES] = SavedExtractionRule.listToJsonString(rules)
    }
  }

  suspend fun saveAll(settings: OverlaySettings) {
    context.overlaySettingsDataStore.edit { prefs ->
      prefs[Keys.OPACITY_PERCENT] = settings.opacityPercent
      prefs[Keys.CORNER_RADIUS_DP] = settings.cornerRadiusDp
      prefs[Keys.TITLE_SIZE_SP] = settings.titleSizeSp
      prefs[Keys.SUBTITLE_SIZE_SP] = settings.subtitleSizeSp
      prefs[Keys.WIDTH_DP] = settings.widthDp
      prefs[Keys.HEIGHT_DP] = settings.heightDp
      prefs[Keys.TEXT_ALIGN] = settings.textAlign.key
      prefs[Keys.SHOW_STATUS_DOT] = settings.showStatusDot
      prefs[Keys.CLICK_THROUGH] = settings.clickThrough
      prefs[Keys.SHOW_TITLE_ARTIST_FIRST_LINE] = settings.showTitleArtistFirstLine
      prefs[Keys.LINE_COUNT] = settings.lineCount
      prefs[Keys.ACTIVE_LINE_ROW] = settings.activeLineRow
      prefs[Keys.POSITION_X] = settings.positionX
      prefs[Keys.POSITION_Y] = settings.positionY
      prefs[Keys.IS_HORIZONTALLY_CENTERED] = settings.isHorizontallyCentered
      prefs[Keys.IS_FULL_WIDTH] = settings.isFullWidth
      prefs[Keys.PROVIDER_ORDER] = settings.providerOrder.joinToString(",")
      prefs[Keys.ENABLED_PROVIDERS] = settings.enabledProviders.joinToString(",")
      prefs[Keys.SELECTED_NOTIFICATION_PKG] = settings.selectedNotificationPackage
      prefs[Keys.TIMELINE_OFFSET_MS] = settings.timelineOffsetMs
      prefs[Keys.SYNC_GLOBAL_OFFSET_WITH_LINES] = settings.syncGlobalOffsetWithLines
      prefs[Keys.SYNCED_LINES_HALF_WINDOW] = settings.syncedLinesHalfWindow
      prefs[Keys.SHOW_ARTIST_TITLE_IN_SYNCED_LINES] = settings.showArtistTitleFirstLineInSyncedLines
      prefs[Keys.EXT_MODE] = settings.extraction.mode.key
      prefs[Keys.EXT_SOURCE_FIELD] = settings.extraction.sourceField.key
      prefs[Keys.EXT_SPLIT_METHOD] = settings.extraction.splitMethod.key
      prefs[Keys.EXT_CUSTOM_DELIMITER] = settings.extraction.customDelimiter
      prefs[Keys.EXT_REGEX_PATTERN] = settings.extraction.regexPattern
      prefs[Keys.EXT_FIELD_ORDER] = settings.extraction.fieldOrder.key
      prefs[Keys.EXT_ARTIST_FIELD] = settings.extraction.artistField.key
      prefs[Keys.EXT_TITLE_FIELD] = settings.extraction.titleField.key
      prefs[Keys.EXT_ARTIST_REGEX] = settings.extraction.artistRegex
      prefs[Keys.EXT_TITLE_REGEX] = settings.extraction.titleRegex
      prefs[Keys.EXT_STRIP_NOW_PLAYING] = settings.extraction.stripNowPlayingPrefix
      prefs[Keys.EXT_STRIP_BRACKETED_TAGS] = settings.extraction.stripBracketedTags
      prefs[Keys.EXT_SAVED_RULES] = SavedExtractionRule.listToJsonString(settings.savedRules)
    }
  }
}
