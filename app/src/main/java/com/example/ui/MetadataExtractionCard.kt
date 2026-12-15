package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.lyrics.ExtractionMode
import com.example.lyrics.FieldOrder
import com.example.lyrics.MetadataExtractionConfig
import com.example.lyrics.MetadataExtractor
import com.example.lyrics.MetadataSourceField
import com.example.lyrics.SplitMethod

@Composable
fun MetadataExtractionCard(
  config: MetadataExtractionConfig,
  rawTitle: String,
  rawArtist: String,
  onConfigChanged: (MetadataExtractionConfig) -> Unit,
  modifier: Modifier = Modifier
) {
  val hasLiveRaw = rawTitle.isNotBlank() || rawArtist.isNotBlank()
  val previewTitle = if (hasLiveRaw) rawTitle else "Radio Station FM"
  val previewArtist = if (hasLiveRaw) rawArtist else "Queen - Bohemian Rhapsody"

  val previewResult = remember(config, previewTitle, previewArtist) {
    MetadataExtractor.extract(previewTitle, previewArtist, config)
  }

  val statusBadge = when (config.mode) {
    ExtractionMode.DEFAULT -> "Default"
    ExtractionMode.EASY_SPLIT -> when (config.splitMethod) {
      SplitMethod.AUTO -> "Split: ${previewResult.detectedDelimiter ?: "Auto"}"
      SplitMethod.CUSTOM -> "Split: ${config.customDelimiter.trim().ifEmpty { "-" }}"
      SplitMethod.REGEX -> "Regex Split"
    }
    ExtractionMode.FIELD_REGEX -> "Field + Regex"
  }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("metadata_extraction_card"),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      // Header + status pill
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(
          text = "Artist & Title Extraction",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        Surface(
          color = if (config.mode == ExtractionMode.DEFAULT) {
            MaterialTheme.colorScheme.surfaceVariant
          } else {
            MaterialTheme.colorScheme.primaryContainer
          },
          shape = RoundedCornerShape(6.dp)
        ) {
          Text(
            text = statusBadge,
            style = MaterialTheme.typography.labelSmall,
            color = if (config.mode == ExtractionMode.DEFAULT) {
              MaterialTheme.colorScheme.onSurfaceVariant
            } else {
              MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
          )
        }
      }

      // Simple Templates row (1-tap radio presets)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
      ) {
        TemplateChip(
          label = "Standard",
          selected = config.mode == ExtractionMode.DEFAULT,
          onClick = { onConfigChanged(config.copy(mode = ExtractionMode.DEFAULT)) },
          testTag = "extract_template_default"
        )
        TemplateChip(
          label = "Artist - Song (in Artist)",
          selected = config.mode == ExtractionMode.EASY_SPLIT &&
            config.sourceField == MetadataSourceField.ARTIST &&
            config.splitMethod == SplitMethod.AUTO &&
            config.fieldOrder == FieldOrder.ARTIST_TITLE,
          onClick = {
            onConfigChanged(
              config.copy(
                mode = ExtractionMode.EASY_SPLIT,
                sourceField = MetadataSourceField.ARTIST,
                splitMethod = SplitMethod.AUTO,
                fieldOrder = FieldOrder.ARTIST_TITLE
              )
            )
          },
          testTag = "extract_template_radio_artist_song"
        )
        TemplateChip(
          label = "Song - Artist (in Artist)",
          selected = config.mode == ExtractionMode.EASY_SPLIT &&
            config.sourceField == MetadataSourceField.ARTIST &&
            config.splitMethod == SplitMethod.AUTO &&
            config.fieldOrder == FieldOrder.TITLE_ARTIST,
          onClick = {
            onConfigChanged(
              config.copy(
                mode = ExtractionMode.EASY_SPLIT,
                sourceField = MetadataSourceField.ARTIST,
                splitMethod = SplitMethod.AUTO,
                fieldOrder = FieldOrder.TITLE_ARTIST
              )
            )
          },
          testTag = "extract_template_radio_song_artist"
        )
        TemplateChip(
          label = "Artist - Song (in Title)",
          selected = config.mode == ExtractionMode.EASY_SPLIT &&
            config.sourceField == MetadataSourceField.TITLE &&
            config.splitMethod == SplitMethod.AUTO &&
            config.fieldOrder == FieldOrder.ARTIST_TITLE,
          onClick = {
            onConfigChanged(
              config.copy(
                mode = ExtractionMode.EASY_SPLIT,
                sourceField = MetadataSourceField.TITLE,
                splitMethod = SplitMethod.AUTO,
                fieldOrder = FieldOrder.ARTIST_TITLE
              )
            )
          },
          testTag = "extract_template_title_split"
        )
        TemplateChip(
          label = "Swap A ↔ T",
          selected = config.mode == ExtractionMode.FIELD_REGEX &&
            config.artistSourceField == MetadataSourceField.TITLE &&
            config.titleSourceField == MetadataSourceField.ARTIST &&
            config.artistRegex.isBlank() && config.titleRegex.isBlank(),
          onClick = {
            onConfigChanged(
              config.copy(
                mode = ExtractionMode.FIELD_REGEX,
                artistSourceField = MetadataSourceField.TITLE,
                titleSourceField = MetadataSourceField.ARTIST,
                artistRegex = "",
                titleRegex = ""
              )
            )
          },
          testTag = "extract_template_swap"
        )
      }

      // Extraction Mode selector
      SectionMiniLabel("Extraction Mode")
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
      ) {
        ExtractionMode.entries.forEach { mode ->
          ExtractOptionPill(
            label = mode.label,
            selected = config.mode == mode,
            onClick = { onConfigChanged(config.copy(mode = mode)) },
            modifier = Modifier
              .weight(1f)
              .testTag("extract_mode_${mode.key}")
          )
        }
      }

      when (config.mode) {
        ExtractionMode.DEFAULT -> Unit

        ExtractionMode.EASY_SPLIT -> {
          SectionMiniLabel("Source Field")
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            MetadataSourceField.entries.forEach { field ->
              ExtractOptionPill(
                label = field.label,
                selected = config.sourceField == field,
                onClick = { onConfigChanged(config.copy(sourceField = field)) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("extract_source_${field.key}")
              )
            }
          }

          SectionMiniLabel("Split Method")
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
          ) {
            SplitMethod.entries.forEach { method ->
              ExtractOptionPill(
                label = method.label,
                selected = config.splitMethod == method,
                onClick = { onConfigChanged(config.copy(splitMethod = method)) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("extract_split_${method.key}")
              )
            }
          }

          if (config.splitMethod == SplitMethod.CUSTOM) {
            OutlinedTextField(
              value = config.customDelimiter,
              onValueChange = { onConfigChanged(config.copy(customDelimiter = it)) },
              label = { Text("Delimiter (e.g. - or |)", style = MaterialTheme.typography.labelSmall) },
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyMedium,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("extract_custom_delim_input"),
              shape = RoundedCornerShape(8.dp)
            )
          } else if (config.splitMethod == SplitMethod.REGEX) {
            OutlinedTextField(
              value = config.splitRegex,
              onValueChange = { onConfigChanged(config.copy(splitRegex = it)) },
              label = { Text("Regex (2 capture groups or split)", style = MaterialTheme.typography.labelSmall) },
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyMedium,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("extract_split_regex_input"),
              shape = RoundedCornerShape(8.dp)
            )
          }

          SectionMiniLabel("Field Order")
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            FieldOrder.entries.forEach { order ->
              ExtractOptionPill(
                label = order.label,
                selected = config.fieldOrder == order,
                onClick = { onConfigChanged(config.copy(fieldOrder = order)) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("extract_order_${order.key}")
              )
            }
          }
        }

        ExtractionMode.FIELD_REGEX -> {
          SectionMiniLabel("Artist Source & Optional Regex (Group 1)")
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            MetadataSourceField.entries.forEach { field ->
              ExtractOptionPill(
                label = field.label,
                selected = config.artistSourceField == field,
                onClick = { onConfigChanged(config.copy(artistSourceField = field)) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("extract_artist_src_${field.key}")
              )
            }
          }
          OutlinedTextField(
            value = config.artistRegex,
            onValueChange = { onConfigChanged(config.copy(artistRegex = it)) },
            placeholder = { Text("Optional regex, e.g. ^(.+?)\\s*-", style = MaterialTheme.typography.bodyMedium) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("extract_artist_regex_input"),
            shape = RoundedCornerShape(8.dp)
          )

          SectionMiniLabel("Title Source & Optional Regex (Group 1)")
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            MetadataSourceField.entries.forEach { field ->
              ExtractOptionPill(
                label = field.label,
                selected = config.titleSourceField == field,
                onClick = { onConfigChanged(config.copy(titleSourceField = field)) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("extract_title_src_${field.key}")
              )
            }
          }
          OutlinedTextField(
            value = config.titleRegex,
            onValueChange = { onConfigChanged(config.copy(titleRegex = it)) },
            placeholder = { Text("Optional regex, e.g. -\\s*(.+)$", style = MaterialTheme.typography.bodyMedium) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("extract_title_regex_input"),
            shape = RoundedCornerShape(8.dp)
          )
        }
      }

      if (previewResult.regexError != null) {
        Text(
          text = previewResult.regexError,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.error
        )
      }

      // Live / Sample Parsed Result Strip
      HorizontalDivider(color = MaterialTheme.colorScheme.outline)
      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
          Text(
            text = (if (hasLiveRaw) "Live Raw" else "Sample") +
              "  T: \"${previewTitle.ifBlank { "—" }}\"  •  A: \"${previewArtist.ifBlank { "—" }}\"",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = "Result  Artist: ${previewResult.artist.ifBlank { "—" }}  •  Title: ${previewResult.title.ifBlank { "—" }}",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }
}

@Composable
private fun SectionMiniLabel(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
  )
}

@Composable
private fun TemplateChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String
) {
  FilledTonalButton(
    onClick = onClick,
    modifier = Modifier
      .height(28.dp)
      .testTag(testTag),
    shape = RoundedCornerShape(7.dp),
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
    colors = ButtonDefaults.filledTonalButtonColors(
      containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceVariant
      },
      contentColor = if (selected) {
        MaterialTheme.colorScheme.secondary
      } else {
        MaterialTheme.colorScheme.onSurfaceVariant
      }
    )
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
      ),
      maxLines = 1
    )
  }
}

@Composable
private fun ExtractOptionPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  FilledTonalButton(
    onClick = onClick,
    modifier = modifier.height(32.dp),
    shape = RoundedCornerShape(8.dp),
    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    colors = ButtonDefaults.filledTonalButtonColors(
      containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
      } else {
        MaterialTheme.colorScheme.surfaceVariant
      },
      contentColor = if (selected) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.onSurfaceVariant
      }
    )
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium.copy(
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
      ),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}
