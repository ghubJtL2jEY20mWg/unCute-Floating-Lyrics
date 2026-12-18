package com.uncute.floatinglyrics.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.uncute.floatinglyrics.R

val RobotoFontFamily = FontFamily(
  Font(R.font.roboto, FontWeight.Normal),
  Font(R.font.roboto, FontWeight.Medium),
  Font(R.font.roboto, FontWeight.SemiBold),
  Font(R.font.roboto, FontWeight.Bold)
)

val RobotoCondensedFontFamily = FontFamily(
  Font(R.font.roboto_condensed, FontWeight.Normal),
  Font(R.font.roboto_condensed, FontWeight.Medium),
  Font(R.font.roboto_condensed, FontWeight.SemiBold),
  Font(R.font.roboto_condensed, FontWeight.Bold)
)

val Typography = Typography(
  headlineMedium = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 19.sp,
    lineHeight = 23.sp
  ),
  titleLarge = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 16.sp,
    lineHeight = 20.sp
  ),
  titleMedium = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 14.sp,
    lineHeight = 18.sp
  ),
  bodyLarge = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 14.sp,
    lineHeight = 18.sp
  ),
  bodyMedium = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 16.sp
  ),
  bodySmall = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 16.sp
  ),
  labelLarge = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp
  ),
  labelMedium = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 11.sp,
    lineHeight = 14.sp
  ),
  labelSmall = TextStyle(
    fontFamily = RobotoFontFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 10.sp,
    lineHeight = 13.sp
  )
)
