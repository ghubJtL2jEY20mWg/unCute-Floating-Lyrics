package com.uncute.floatinglyrics.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.text.Layout
import android.util.AttributeSet
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.uncute.floatinglyrics.R

/**
 * Lightweight native TextView for the floating overlay that renders crisp pure-white (#FFFFFF)
 * text at 100% opacity over a rounded black character outline with word wrapping.
 */
class OutlinedTextView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = 0
) : TextView(context, attrs, defStyleAttr) {

  private var isDrawingOutline = false

  init {
    isSingleLine = false
    maxLines = Int.MAX_VALUE
    ellipsize = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
      hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
    }
    includeFontPadding = false
    setTextColor(Color.WHITE)
    typeface = ResourcesCompat.getFont(context, R.font.roboto_condensed) ?: typeface

    val padH = DisplayMetricsHelper.dpToPx(context, 1.5f)
    setPadding(padH, 0, padH, 0)
  }

  override fun invalidate() {
    if (isDrawingOutline) return
    super.invalidate()
  }

  override fun onDraw(canvas: Canvas) {
    val textPaint = paint
    val minStrokePx = DisplayMetricsHelper.dpToPxFloat(context, 1.2f)
    val maxStrokePx = DisplayMetricsHelper.dpToPxFloat(context, 3.0f)
    val strokePx = (textSize * 0.16f).coerceIn(minStrokePx, maxStrokePx)

    val savedStyle = textPaint.style
    val savedStrokeWidth = textPaint.strokeWidth
    val savedJoin = textPaint.strokeJoin
    val savedCap = textPaint.strokeCap

    isDrawingOutline = true
    try {
      // Pass 1: crisp rounded black outline
      textPaint.style = Paint.Style.STROKE
      textPaint.strokeWidth = strokePx
      textPaint.strokeJoin = Paint.Join.ROUND
      textPaint.strokeCap = Paint.Cap.ROUND
      setTextColor(Color.BLACK)
      super.onDraw(canvas)

      // Pass 2: pure white 100% opacity fill on top
      textPaint.style = Paint.Style.FILL
      textPaint.strokeWidth = 0f
      setTextColor(Color.WHITE)
      super.onDraw(canvas)
    } finally {
      textPaint.style = savedStyle
      textPaint.strokeWidth = savedStrokeWidth
      textPaint.strokeJoin = savedJoin
      textPaint.strokeCap = savedCap
      isDrawingOutline = false
    }
  }
}
