package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.OverlaySettings
import com.example.data.OverlayTextAlign
import kotlin.math.roundToInt

@Composable
fun OverlayConfigCard(
  settings: OverlaySettings,
  maxDisplayWidthDp: Int,
  onClickThroughChanged: (Boolean) -> Unit,
  onLineCountChanged: (Int) -> Unit,
  onActiveLineRowChanged: (Int) -> Unit,
  onFontSizeChanged: (Float) -> Unit,
  onWidthChanged: (Int) -> Unit,
  onHeightChanged: (Int) -> Unit,
  onOpacityChanged: (Int) -> Unit,
  onCornerRadiusChanged: (Int) -> Unit,
  onTextAlignChanged: (OverlayTextAlign) -> Unit,
  onCenterHorizontally: () -> Unit,
  onSaveSettings: () -> Unit,
  onRestoreSettings: () -> Unit,
  modifier: Modifier = Modifier
) {
  val clamped = settings.clamped(maxDisplayWidthDp)
  val isFullWidth = clamped.widthDp >= maxDisplayWidthDp
  val isCompact = clamped.heightDp < OverlaySettings.COMPACT_HEIGHT_THRESHOLD_DP
  val widthMetricsLabel = if (isFullWidth) "${clamped.widthDp}dp (Full)" else "${clamped.widthDp}dp"
  val compactSuffix = if (isCompact) " • Compact" else ""
  val rowMetrics = if (clamped.lineCount > 1) "R${clamped.activeLineRow}/${clamped.lineCount}L" else "1L"
  val metricsSummary =
    "$widthMetricsLabel × ${clamped.heightDp}dp • ${clamped.titleSizeSp.roundToInt()}sp • $rowMetrics • ${clamped.opacityPercent}%$compactSuffix"

  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(
          text = stringResource(R.string.overlay_config_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        if (clamped.isHorizontallyCentered) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(999.dp)
          ) {
            Text(
              text = "CENTERED",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
          }
        }
      }

      // Compact single-line metrics bar
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(8.dp)
          )
          .padding(horizontal = 10.dp, vertical = 6.dp)
          .testTag("overlay_metrics_bar")
      ) {
        Text(
          text = metricsSummary,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      // Lines Displayed slider (1..20)
      CompactSliderRow(
        label = stringResource(R.string.config_lines_displayed),
        valueLabel = "${clamped.lineCount} ${if (clamped.lineCount == 1) "line" else "lines"}",
        value = clamped.lineCount.toFloat(),
        valueRange = OverlaySettings.MIN_LINES.toFloat()..OverlaySettings.MAX_LINES.toFloat(),
        steps = OverlaySettings.MAX_LINES - OverlaySettings.MIN_LINES - 1,
        onValueChange = { onLineCountChanged(it.roundToInt()) },
        testTag = "lines_count_slider"
      )

      // Current Line Row slider (1..lineCount)
      if (clamped.lineCount > 1) {
        CompactSliderRow(
          label = "Current Line Row",
          valueLabel = "Row ${clamped.activeLineRow} of ${clamped.lineCount}",
          value = clamped.activeLineRow.toFloat(),
          valueRange = 1f..clamped.lineCount.toFloat(),
          steps = (clamped.lineCount - 2).coerceAtLeast(0),
          onValueChange = { onActiveLineRowChanged(it.roundToInt()) },
          testTag = "active_line_row_slider"
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline)

      // Click-Through Mode toggle placed RIGHT ABOVE the Text Size slider
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            text = stringResource(R.string.config_click_through),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text = stringResource(R.string.config_click_through_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        Switch(
          checked = clamped.clickThrough,
          onCheckedChange = onClickThroughChanged,
          modifier = Modifier.testTag("click_through_switch")
        )
      }

      // Uniform Text Size slider (immediately below Click-Through Mode)
      CompactSliderRow(
        label = stringResource(R.string.config_title_size),
        valueLabel = "${clamped.titleSizeSp.roundToInt()}sp",
        value = clamped.titleSizeSp,
        valueRange = OverlaySettings.MIN_FONT_SP..OverlaySettings.MAX_FONT_SP,
        steps = 19,
        onValueChange = { onFontSizeChanged(it.roundToInt().toFloat()) },
        testTag = "title_size_slider"
      )

      // Window Width slider (160dp..full display width)
      CompactSliderRow(
        label = stringResource(R.string.config_window_width),
        valueLabel = widthMetricsLabel,
        value = clamped.widthDp.toFloat(),
        valueRange = OverlaySettings.MIN_WIDTH_DP.toFloat()..maxDisplayWidthDp.coerceAtLeast(OverlaySettings.MIN_WIDTH_DP + 1).toFloat(),
        steps = 0,
        onValueChange = { onWidthChanged(it.roundToInt()) },
        testTag = "window_width_slider"
      )

      // Center Horizontally button (compact)
      OutlinedButton(
        onClick = onCenterHorizontally,
        modifier = Modifier
          .fillMaxWidth()
          .height(36.dp)
          .testTag("center_horizontally_button"),
        shape = RoundedCornerShape(9.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_center_horiz),
          contentDescription = stringResource(R.string.cd_center_horiz),
          modifier = Modifier.size(16.dp),
          tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.config_center_horizontally),
          style = MaterialTheme.typography.labelLarge
        )
      }

      // Window Height slider (20dp..400dp)
      CompactSliderRow(
        label = stringResource(R.string.config_window_height),
        valueLabel = if (isCompact) "${clamped.heightDp}dp (Compact)" else "${clamped.heightDp}dp",
        value = clamped.heightDp.toFloat(),
        valueRange = OverlaySettings.MIN_HEIGHT_DP.toFloat()..OverlaySettings.MAX_HEIGHT_DP.toFloat(),
        steps = 0,
        onValueChange = { onHeightChanged(it.roundToInt()) },
        testTag = "window_height_slider"
      )

      // Background Opacity slider (5%..100%)
      CompactSliderRow(
        label = stringResource(R.string.config_bg_opacity),
        valueLabel = "${clamped.opacityPercent}%",
        value = clamped.opacityPercent.toFloat(),
        valueRange = OverlaySettings.MIN_OPACITY.toFloat()..OverlaySettings.MAX_OPACITY.toFloat(),
        steps = 0,
        onValueChange = { onOpacityChanged(it.roundToInt()) },
        testTag = "bg_opacity_slider"
      )

      // Corner Roundness slider (0dp..28dp)
      CompactSliderRow(
        label = stringResource(R.string.config_corner_radius),
        valueLabel = "${clamped.cornerRadiusDp}dp",
        value = clamped.cornerRadiusDp.toFloat(),
        valueRange = OverlaySettings.MIN_CORNER_RADIUS_DP.toFloat()..OverlaySettings.MAX_CORNER_RADIUS_DP.toFloat(),
        steps = 27,
        onValueChange = { onCornerRadiusChanged(it.roundToInt()) },
        testTag = "corner_radius_slider"
      )

      // Text Alignment selector
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        AlignOptionButton(
          label = stringResource(R.string.config_align_left),
          iconRes = R.drawable.ic_align_left,
          contentDescription = stringResource(R.string.cd_align_left),
          selected = clamped.textAlign == OverlayTextAlign.LEFT,
          onClick = { onTextAlignChanged(OverlayTextAlign.LEFT) },
          modifier = Modifier.weight(1f).testTag("align_left_button")
        )
        AlignOptionButton(
          label = stringResource(R.string.config_align_center),
          iconRes = R.drawable.ic_align_center,
          contentDescription = stringResource(R.string.cd_align_center),
          selected = clamped.textAlign == OverlayTextAlign.CENTER,
          onClick = { onTextAlignChanged(OverlayTextAlign.CENTER) },
          modifier = Modifier.weight(1f).testTag("align_center_button")
        )
        AlignOptionButton(
          label = stringResource(R.string.config_align_right),
          iconRes = R.drawable.ic_align_right,
          contentDescription = stringResource(R.string.cd_align_right),
          selected = clamped.textAlign == OverlayTextAlign.RIGHT,
          onClick = { onTextAlignChanged(OverlayTextAlign.RIGHT) },
          modifier = Modifier.weight(1f).testTag("align_right_button")
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline)

      // Save Settings & Restore Settings JSON buttons at the bottom
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        FilledTonalButton(
          onClick = onSaveSettings,
          modifier = Modifier
            .weight(1f)
            .height(38.dp)
            .testTag("save_settings_button"),
          shape = RoundedCornerShape(9.dp),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
          colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.primary
          )
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_save),
            contentDescription = stringResource(R.string.cd_save_settings),
            modifier = Modifier.size(16.dp)
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = stringResource(R.string.config_save_settings),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }

        OutlinedButton(
          onClick = onRestoreSettings,
          modifier = Modifier
            .weight(1f)
            .height(38.dp)
            .testTag("restore_settings_button"),
          shape = RoundedCornerShape(9.dp),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_restore),
            contentDescription = stringResource(R.string.cd_restore_settings),
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurface
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = stringResource(R.string.config_restore_settings),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }
    }
  }
}

@Composable
private fun CompactSliderRow(
  label: String,
  valueLabel: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  steps: Int,
  onValueChange: (Float) -> Unit,
  testTag: String
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface
      )
      Text(
        text = valueLabel,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary
      )
    }
    Slider(
      value = value.coerceIn(valueRange.start, valueRange.endInclusive),
      onValueChange = onValueChange,
      valueRange = valueRange,
      steps = steps,
      modifier = Modifier
        .fillMaxWidth()
        .height(26.dp)
        .testTag(testTag),
      colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
      )
    )
  }
}

@Composable
private fun AlignOptionButton(
  label: String,
  iconRes: Int,
  contentDescription: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  FilledTonalButton(
    onClick = onClick,
    modifier = modifier.height(34.dp),
    shape = RoundedCornerShape(8.dp),
    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    colors = ButtonDefaults.filledTonalButtonColors(
      containerColor = if (selected) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.surfaceVariant
      },
      contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
      } else {
        MaterialTheme.colorScheme.onSurfaceVariant
      }
    )
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = contentDescription,
      modifier = Modifier.size(14.dp)
    )
    Spacer(modifier = Modifier.width(4.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}
