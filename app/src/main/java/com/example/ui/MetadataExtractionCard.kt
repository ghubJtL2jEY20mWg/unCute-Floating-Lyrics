package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.lyrics.ExtractionConfig
import com.example.lyrics.ExtractionMode
import com.example.lyrics.FieldOrder
import com.example.lyrics.MetadataExtractor
import com.example.lyrics.MetadataField
import com.example.lyrics.RawMetadataBundle
import com.example.lyrics.SavedExtractionRule
import com.example.lyrics.SplitMethod
import com.example.ui.theme.RobotoFontFamily

@Composable
fun MetadataExtractionCard(
  rawBundle: RawMetadataBundle,
  config: ExtractionConfig,
  savedRules: List<SavedExtractionRule>,
  overlayRunning: Boolean,
  onConfigChanged: (ExtractionConfig) -> Unit,
  onSaveRule: (name: String, sourceFilter: String, config: ExtractionConfig) -> Unit,
  onApplyRule: (SavedExtractionRule) -> Unit,
  onDeleteRule: (String) -> Unit,
  onToggleStartStop: () -> Unit,
  modifier: Modifier = Modifier
) {
  val extractionResult = remember(rawBundle, config) {
    MetadataExtractor.extract(rawBundle, config)
  }

  var showSaveRuleDialog by remember { mutableStateOf(false) }

  val titleRole = MetadataExtractor.activeRoleForField(MetadataField.TITLE, config)
  val textRole = MetadataExtractor.activeRoleForField(MetadataField.TEXT, config)

  val headerBadgeText: String? = when (config.mode) {
    ExtractionMode.OFF -> "Off"
    ExtractionMode.EASY_SPLIT -> extractionResult.matchedDelimiter?.let { "Split: $it" }
    ExtractionMode.FIELD_REGEX -> "Field + Regex"
  }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("metadata_extraction_card"),
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      // --- SECTION A: 4-ROW READ-ONLY METADATA TABLE ---
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("metadata_preview_table"),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          MetadataTableRow(
            label = "Clean Title",
            value = extractionResult.cleanTitle,
            activeRoleLabel = null
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
          MetadataTableRow(
            label = "Clean Artist",
            value = extractionResult.cleanArtist,
            activeRoleLabel = null
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
          MetadataTableRow(
            label = "Raw Title",
            value = rawBundle.rawTitle,
            activeRoleLabel = titleRole
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
          MetadataTableRow(
            label = "Raw Artist",
            value = rawBundle.rawText,
            activeRoleLabel = textRole
          )
        }
      }

      // --- SECTION B: COMPACT ACTION BUTTON ROW ---
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        OutlinedButton(
          onClick = { showSaveRuleDialog = true },
          modifier = Modifier
            .weight(1f)
            .height(38.dp)
            .testTag("save_extraction_rule_button"),
          shape = RoundedCornerShape(10.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_bookmark_add),
            contentDescription = "Save Rule",
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = "Save Rule",
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
          )
        }

        if (overlayRunning) {
          FilledTonalButton(
            onClick = onToggleStartStop,
            modifier = Modifier
              .weight(1f)
              .height(38.dp)
              .testTag("extraction_panel_start_stop_button"),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
              containerColor = MaterialTheme.colorScheme.errorContainer,
              contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_stop),
              contentDescription = "Stop",
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = "Stop",
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis
            )
          }
        } else {
          Button(
            onClick = onToggleStartStop,
            modifier = Modifier
              .weight(1f)
              .height(38.dp)
              .testTag("extraction_panel_start_stop_button"),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_play),
              contentDescription = "Start",
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = "Start",
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis
            )
          }
        }
      }

      // --- HORIZONTAL DIVIDER ---
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

      // --- SECTION C: EXTRACTION CONTROLS ---
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        // 1. Section Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              painter = painterResource(R.drawable.ic_tune),
              contentDescription = "Extraction Controls",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "EXTRACTION CONTROLS",
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp
              ),
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }

          if (headerBadgeText != null) {
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = MaterialTheme.colorScheme.secondaryContainer
            ) {
              Text(
                text = headerBadgeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
              )
            }
          }
        }

        // 2. Extraction Mode (always visible)
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
          Text(
            text = "Extraction Mode",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            CompactFilterChip(
              label = ExtractionMode.OFF.displayLabel,
              selected = config.mode == ExtractionMode.OFF,
              onClick = { onConfigChanged(config.copy(mode = ExtractionMode.OFF)) },
              modifier = Modifier
                .weight(0.58f)
                .testTag("extract_mode_off")
            )
            CompactFilterChip(
              label = ExtractionMode.EASY_SPLIT.displayLabel,
              selected = config.mode == ExtractionMode.EASY_SPLIT,
              onClick = { onConfigChanged(config.copy(mode = ExtractionMode.EASY_SPLIT)) },
              modifier = Modifier
                .weight(1.0f)
                .testTag("extract_mode_easy_split")
            )
            CompactFilterChip(
              label = ExtractionMode.FIELD_REGEX.displayLabel,
              selected = config.mode == ExtractionMode.FIELD_REGEX,
              onClick = { onConfigChanged(config.copy(mode = ExtractionMode.FIELD_REGEX)) },
              modifier = Modifier
                .weight(1.48f)
                .testTag("extract_mode_field_regex")
            )
          }
        }

        // 3. Mode-Dependent Content
        when (config.mode) {
          ExtractionMode.OFF -> Unit

          ExtractionMode.EASY_SPLIT -> {
            // Source Field
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
              Text(
                text = "Source Field",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                CompactFilterChip(
                  label = "Title",
                  selected = config.sourceField == MetadataField.TITLE,
                  onClick = { onConfigChanged(config.copy(sourceField = MetadataField.TITLE)) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("extract_source_title")
                )
                CompactFilterChip(
                  label = "Artist",
                  selected = config.sourceField == MetadataField.TEXT,
                  onClick = { onConfigChanged(config.copy(sourceField = MetadataField.TEXT)) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("extract_source_text")
                )
              }
            }

            // Split Method
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
              Text(
                text = "Split Method",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                CompactFilterChip(
                  label = SplitMethod.AUTO.displayLabel,
                  selected = config.splitMethod == SplitMethod.AUTO,
                  onClick = { onConfigChanged(config.copy(splitMethod = SplitMethod.AUTO)) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("extract_split_auto")
                )
                CompactFilterChip(
                  label = SplitMethod.CUSTOM_DELIMITER.displayLabel,
                  selected = config.splitMethod == SplitMethod.CUSTOM_DELIMITER,
                  onClick = { onConfigChanged(config.copy(splitMethod = SplitMethod.CUSTOM_DELIMITER)) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("extract_split_custom_delimiter")
                )
                CompactFilterChip(
                  label = SplitMethod.REGEX.displayLabel,
                  selected = config.splitMethod == SplitMethod.REGEX,
                  onClick = { onConfigChanged(config.copy(splitMethod = SplitMethod.REGEX)) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("extract_split_regex")
                )
              }
            }

            // Conditional input (AnimatedVisibility)
            AnimatedVisibility(visible = config.splitMethod == SplitMethod.CUSTOM_DELIMITER) {
              CompactTextField(
                label = "Custom Delimiter",
                value = config.customDelimiter,
                onValueChange = { onConfigChanged(config.copy(customDelimiter = it)) },
                placeholder = """e.g. " - ", " / ", " by """",
                modifier = Modifier.testTag("extract_custom_delim_input")
              )
            }

            AnimatedVisibility(visible = config.splitMethod == SplitMethod.REGEX) {
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CompactTextField(
                  label = "Regex with 2 Capture Groups",
                  value = config.regexPattern,
                  onValueChange = { onConfigChanged(config.copy(regexPattern = it)) },
                  placeholder = """^(.+?)\s*[-–—|:/]\s*(.+)$""",
                  isError = extractionResult.regexError != null,
                  modifier = Modifier.testTag("extract_split_regex_input")
                )
                if (extractionResult.regexError != null) {
                  Text(
                    text = extractionResult.regexError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                  )
                }
              }
            }

            // Field Order
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
              Text(
                text = "Field Order",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                CompactFilterChip(
                  label = FieldOrder.ARTIST_TITLE.displayLabel,
                  selected = config.fieldOrder == FieldOrder.ARTIST_TITLE,
                  onClick = { onConfigChanged(config.copy(fieldOrder = FieldOrder.ARTIST_TITLE)) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("extract_order_artist_title")
                )
                CompactFilterChip(
                  label = FieldOrder.TITLE_ARTIST.displayLabel,
                  selected = config.fieldOrder == FieldOrder.TITLE_ARTIST,
                  onClick = { onConfigChanged(config.copy(fieldOrder = FieldOrder.TITLE_ARTIST)) },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("extract_order_title_artist")
                )
              }
            }
          }

          ExtractionMode.FIELD_REGEX -> {
            // Artist Sub-Card
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
              ) {
                Text(
                  text = "Artist Source Field",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.secondary
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  CompactFilterChip(
                    label = "Title",
                    selected = config.artistField == MetadataField.TITLE,
                    onClick = { onConfigChanged(config.copy(artistField = MetadataField.TITLE)) },
                    modifier = Modifier
                      .weight(1f)
                      .testTag("extract_artist_src_title")
                  )
                  CompactFilterChip(
                    label = "Artist",
                    selected = config.artistField == MetadataField.TEXT,
                    onClick = { onConfigChanged(config.copy(artistField = MetadataField.TEXT)) },
                    modifier = Modifier
                      .weight(1f)
                      .testTag("extract_artist_src_text")
                  )
                }
                CompactTextField(
                  label = "Artist RegexExtract (optional)",
                  value = config.artistRegex,
                  onValueChange = { onConfigChanged(config.copy(artistRegex = it)) },
                  placeholder = """^(.+?)\s*-\s*  (blank = full field)""",
                  isError = extractionResult.artistRegexError != null,
                  modifier = Modifier.testTag("extract_artist_regex_input")
                )
                if (extractionResult.artistRegexError != null) {
                  Text(
                    text = extractionResult.artistRegexError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                  )
                }
              }
            }

            // Title Sub-Card
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
              ) {
                Text(
                  text = "Title Source Field",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.primary
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                  CompactFilterChip(
                    label = "Title",
                    selected = config.titleField == MetadataField.TITLE,
                    onClick = { onConfigChanged(config.copy(titleField = MetadataField.TITLE)) },
                    modifier = Modifier
                      .weight(1f)
                      .testTag("extract_title_src_title")
                  )
                  CompactFilterChip(
                    label = "Artist",
                    selected = config.titleField == MetadataField.TEXT,
                    onClick = { onConfigChanged(config.copy(titleField = MetadataField.TEXT)) },
                    modifier = Modifier
                      .weight(1f)
                      .testTag("extract_title_src_text")
                  )
                }
                CompactTextField(
                  label = "Title RegexExtract (optional)",
                  value = config.titleRegex,
                  onValueChange = { onConfigChanged(config.copy(titleRegex = it)) },
                  placeholder = """-\s*(.+)$  (blank = full field)""",
                  isError = extractionResult.titleRegexError != null,
                  modifier = Modifier.testTag("extract_title_regex_input")
                )
                if (extractionResult.titleRegexError != null) {
                  Text(
                    text = extractionResult.titleRegexError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                  )
                }
              }
            }
          }
        }

        // 4. Cleanup Toggles (visible whenever mode != OFF)
        if (config.mode != ExtractionMode.OFF) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(0.dp)
          ) {
            ToggleSwitchRow(
              title = "Strip \"Now Playing:\" prefixes",
              checked = config.stripNowPlayingPrefix,
              onCheckedChange = { onConfigChanged(config.copy(stripNowPlayingPrefix = it)) },
              modifier = Modifier.testTag("toggle_strip_now_playing")
            )
            ToggleSwitchRow(
              title = "Strip [LIVE] / [FM] / (Radio Edit) tags",
              checked = config.stripBracketedTags,
              onCheckedChange = { onConfigChanged(config.copy(stripBracketedTags = it)) },
              modifier = Modifier.testTag("toggle_strip_bracketed_tags")
            )
          }
        }
      }
    }
  }

  if (showSaveRuleDialog) {
    SaveExtractionRuleDialog(
      defaultName = rawBundle.sourceLabel.ifBlank {
        rawBundle.sourcePackage.substringAfterLast('.').ifBlank { "Default Rule" }
      },
      defaultFilter = rawBundle.sourcePackage.ifBlank {
        rawBundle.sourceLabel.ifBlank { "*" }
      },
      currentConfig = config,
      savedRules = savedRules,
      onDismiss = { showSaveRuleDialog = false },
      onSave = { name, filter ->
        onSaveRule(name, filter, config)
        showSaveRuleDialog = false
      },
      onApplyRule = { rule ->
        onApplyRule(rule)
        showSaveRuleDialog = false
      },
      onDeleteRule = onDeleteRule
    )
  }
}

@Composable
private fun MetadataTableRow(
  label: String,
  value: String,
  activeRoleLabel: String?
) {
  val isHighlighted = activeRoleLabel != null
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .then(
        if (isHighlighted) {
          Modifier.background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.11f))
        } else {
          Modifier
        }
      )
      .padding(horizontal = 10.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(
      modifier = Modifier.width(96.dp),
      verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
          fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Medium
        ),
        color = if (isHighlighted) {
          MaterialTheme.colorScheme.secondary
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      if (activeRoleLabel != null) {
        Text(
          text = activeRoleLabel,
          fontFamily = RobotoFontFamily,
          fontSize = 10.sp,
          lineHeight = 12.sp,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.secondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }

    Text(
      text = value.ifBlank { "—" },
      modifier = Modifier.weight(1f),
      fontFamily = RobotoFontFamily,
      fontSize = 12.sp,
      lineHeight = 16.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      color = if (value.isBlank()) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
      } else {
        MaterialTheme.colorScheme.onSurface
      }
    )
  }
}

@Composable
private fun CompactFilterChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    modifier = modifier,
    label = {
      Text(
        text = label,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
      )
    }
  )
}

@Composable
private fun CompactTextField(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
  placeholder: String,
  isError: Boolean = false,
  modifier: Modifier = Modifier
) {
  var isFocused by remember { mutableStateOf(false) }

  val borderColor = when {
    isFocused -> MaterialTheme.colorScheme.primary
    isError -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.outlineVariant
  }
  val borderWidth = if (isFocused) 1.5.dp else 1.dp

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(8.dp),
      color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
      border = BorderStroke(borderWidth, borderColor)
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart
      ) {
        if (value.isEmpty()) {
          Text(
            text = placeholder,
            fontFamily = RobotoFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        BasicTextField(
          value = value,
          onValueChange = onValueChange,
          singleLine = true,
          textStyle = TextStyle(
            fontFamily = RobotoFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurface
          ),
          cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
          modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
        )
      }
    }
  }
}

@Composable
private fun ToggleSwitchRow(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier
) {
  val thumbOffset by animateDpAsState(
    targetValue = if (checked) 18.dp else 3.dp,
    label = "toggle_switch_thumb_offset"
  )

  Row(
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 30.dp)
      .toggleable(
        value = checked,
        role = Role.Switch,
        onValueChange = onCheckedChange
      )
      .padding(vertical = 3.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier
        .weight(1f)
        .padding(end = 10.dp)
    )

    Box(
      modifier = Modifier
        .size(width = 36.dp, height = 20.dp)
        .clip(CircleShape)
        .background(
          if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
        )
        .then(
          if (!checked) {
            Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
          } else {
            Modifier
          }
        ),
      contentAlignment = Alignment.CenterStart
    ) {
      Box(
        modifier = Modifier
          .offset(x = thumbOffset)
          .size(14.dp)
          .clip(CircleShape)
          .background(
            if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
          )
      )
    }
  }
}

@Composable
private fun SaveExtractionRuleDialog(
  defaultName: String,
  defaultFilter: String,
  currentConfig: ExtractionConfig,
  savedRules: List<SavedExtractionRule>,
  onDismiss: () -> Unit,
  onSave: (name: String, sourceFilter: String) -> Unit,
  onApplyRule: (SavedExtractionRule) -> Unit,
  onDeleteRule: (String) -> Unit
) {
  var ruleName by remember(defaultName) { mutableStateOf(defaultName) }
  var sourceFilter by remember(defaultFilter) { mutableStateOf(defaultFilter) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = "Save Extraction Rule",
        style = MaterialTheme.typography.titleMedium
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Mode: ${currentConfig.mode.displayLabel}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.secondary
        )
        CompactTextField(
          label = "Rule Name",
          value = ruleName,
          onValueChange = { ruleName = it },
          placeholder = "e.g. Radio Paradise",
          modifier = Modifier.testTag("save_rule_name_input")
        )
        CompactTextField(
          label = "Package / Source Keywords (comma-separated, or * for catch-all)",
          value = sourceFilter,
          onValueChange = { sourceFilter = it },
          placeholder = "e.g. com.radio.app, radio",
          modifier = Modifier.testTag("save_rule_filter_input")
        )

        if (savedRules.isNotEmpty()) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
          Text(
            text = "Saved Rules (${savedRules.size})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            savedRules.forEach { rule ->
              Surface(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { onApplyRule(rule) },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween
                ) {
                  Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                    Text(
                      text = rule.name,
                      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                    Text(
                      text = "${rule.sourceFilter.ifBlank { "*" }} • ${rule.config.mode.displayLabel}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )
                  }
                  IconButton(
                    onClick = { onDeleteRule(rule.id) },
                    modifier = Modifier.size(32.dp)
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.ic_delete),
                      contentDescription = "Delete ${rule.name}",
                      tint = MaterialTheme.colorScheme.error,
                      modifier = Modifier.size(16.dp)
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(
            ruleName.trim().ifBlank { "Saved Rule" },
            sourceFilter.trim()
          )
        },
        modifier = Modifier.testTag("confirm_save_rule_button")
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    }
  )
}
