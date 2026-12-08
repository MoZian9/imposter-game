package com.mozian.imposter.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mozian.imposter.R

object Palette {
    val Bg = Color(0xFF150B2E)
    val BgDeep = Color(0xFF0D0620)
    val Surface = Color(0xFF241546)
    val SurfaceHi = Color(0xFF321C5E)
    val Pink = Color(0xFFFF2D78)
    val Yellow = Color(0xFFFFD23F)
    val Cyan = Color(0xFF22D3EE)
    val Lime = Color(0xFFA3E635)
    val Violet = Color(0xFF8B5CF6)
    val Orange = Color(0xFFFF8A3D)
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFFB6A9D6)
    val Danger = Color(0xFFFF4D4D)
}

val Cairo = FontFamily(
    Font(R.font.cairo, FontWeight.Normal),
    Font(R.font.cairo, FontWeight.Medium),
    Font(R.font.cairo, FontWeight.SemiBold),
    Font(R.font.cairo, FontWeight.Bold),
    Font(R.font.cairo, FontWeight.Black)
)

private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 44.sp),
    displayMedium = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 34.sp),
    headlineLarge = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 28.sp),
    headlineMedium = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 23.sp),
    titleLarge = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
    bodyLarge = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Normal, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Normal, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 16.sp),
    labelMedium = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp)
)

private val AppColors = darkColorScheme(
    primary = Palette.Pink,
    onPrimary = Color.White,
    secondary = Palette.Yellow,
    onSecondary = Palette.BgDeep,
    tertiary = Palette.Cyan,
    onTertiary = Palette.BgDeep,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHi,
    onSurfaceVariant = Palette.TextDim,
    error = Palette.Danger,
    onError = Color.White
)

@Composable
fun ImposterTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, typography = AppTypography, shapes = AppShapes, content = content)
}
