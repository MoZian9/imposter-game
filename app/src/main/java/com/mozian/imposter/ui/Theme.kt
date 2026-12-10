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

/**
 * Colours sampled directly out of the owner's artwork. One theme, one place:
 * every screen reads these and nothing hardcodes a colour.
 */
object Palette {
    // Sampled out of the owner's artwork (image-c3045470.jpg, the full-square version).
    val Bg = Color(0xFF310272)        // the artwork's dominant violet ground
    val BgDeep = Color(0xFF1D0239)    // its shadowed edge
    val Glow = Color(0xFF32035C)      // the darker violet glow
    val Surface = Color(0xFF3D0A85)   // panels, lifted off the ground
    val SurfaceHi = Color(0xFF4E1099) // pressed / selected panels
    val Gold = Color(0xFFFDD504)      // the title's bright gold
    val GoldDeep = Color(0xFFDB7F09)  // its shaded gold edge
    val Magenta = Color(0xFF6D036C)   // the purple-magenta mid tone
    val Plum = Color(0xFF8E05A0)      // brighter violet accent
    val Amber = Color(0xFFFDA743)     // the warm gold in the hourglass
    val Mint = Color(0xFF37D67A)      // the green hood
    val Sky = Color(0xFF9B4DFF)       // light violet accent
    val Crimson = Color(0xFFDF070E)   // the red hood, used for danger
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFFD6C4F0)
    val Danger = Crimson
}

/** The display face: Lemonada, bundled so every phone draws the same letterforms. Headings and the
 *  key labels use it; body copy stays on Cairo, which reads better small. */
val Display = FontFamily(
    Font(R.font.lemonada_medium, FontWeight.Medium),
    Font(R.font.lemonada_semibold, FontWeight.SemiBold),
    Font(R.font.lemonada_bold, FontWeight.Bold),
    Font(R.font.lemonada_bold, FontWeight.Black)
)

val Cairo = FontFamily(
    Font(R.font.cairo, FontWeight.Normal),
    Font(R.font.cairo, FontWeight.Medium),
    Font(R.font.cairo, FontWeight.SemiBold),
    Font(R.font.cairo, FontWeight.Bold),
    Font(R.font.cairo, FontWeight.Black)
)

private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 42.sp),
    displayMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 32.sp),
    headlineLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 26.sp),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 21.sp),
    titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 19.sp),
    titleMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Normal, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = Cairo, fontWeight = FontWeight.Normal, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 16.sp),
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
    primary = Palette.Gold,
    onPrimary = Palette.BgDeep,
    secondary = Palette.Magenta,
    onSecondary = Color.White,
    tertiary = Palette.Sky,
    onTertiary = Palette.BgDeep,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHi,
    onSurfaceVariant = Palette.TextDim,
    error = Palette.Crimson,
    onError = Color.White
)

@Composable
fun ImposterTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AppColors, typography = AppTypography, shapes = AppShapes, content = content)
}
