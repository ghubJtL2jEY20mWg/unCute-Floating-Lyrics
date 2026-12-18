package com.uncute.floatinglyrics.overlay

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlin.math.roundToInt

data class DisplayBounds(
  val widthPx: Int,
  val heightPx: Int,
  val density: Float
) {
  val widthDp: Int
    get() = (widthPx / density).roundToInt().coerceAtLeast(160)

  val heightDp: Int
    get() = (heightPx / density).roundToInt().coerceAtLeast(320)
}

object DisplayMetricsHelper {

  fun getDisplayBounds(context: Context): DisplayBounds {
    val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    val density = context.resources.displayMetrics.density.coerceAtLeast(0.75f)

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bounds = windowManager.maximumWindowMetrics.bounds
      DisplayBounds(
        widthPx = bounds.width().coerceAtLeast(1),
        heightPx = bounds.height().coerceAtLeast(1),
        density = density
      )
    } else {
      val metrics = DisplayMetrics()
      @Suppress("DEPRECATION")
      windowManager.defaultDisplay?.getRealMetrics(metrics)
      val w = if (metrics.widthPixels > 0) metrics.widthPixels else context.resources.displayMetrics.widthPixels
      val h = if (metrics.heightPixels > 0) metrics.heightPixels else context.resources.displayMetrics.heightPixels
      DisplayBounds(
        widthPx = w.coerceAtLeast(1),
        heightPx = h.coerceAtLeast(1),
        density = density
      )
    }
  }

  fun dpToPx(context: Context, dp: Float): Int {
    return (dp * context.resources.displayMetrics.density).roundToInt()
  }

  fun dpToPxFloat(context: Context, dp: Float): Float {
    return dp * context.resources.displayMetrics.density
  }
}
