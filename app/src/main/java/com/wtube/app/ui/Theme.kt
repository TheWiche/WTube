package com.wtube.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.wtube.app.R

// Neutral on purpose: the thumbnails bring the colour.
val Bg = Color(0xFF0F0F11)
val Panel = Color(0xFF1A1A1D)
/** Translucent, so it sits on the plain background and on a tinted page alike. */
val Fill = Color(0x17FFFFFF)
val Line = Color(0x1AFFFFFF)
/** A stronger fill, for round buttons that sit on pictures and tinted pages. */
val Glass = Color(0x26FFFFFF)
val Ink = Color(0xFFF4F4F5)
val Muted = Color(0xFFA2A2AA)

/** The one colour, kept for what is about playback: progress, live, what plays next. */
val Signal = Color(0xFFFF5436)

private val Schibsted = FontFamily(
    Font(R.font.schibsted_regular, FontWeight.Normal),
    Font(R.font.schibsted_medium, FontWeight.Medium),
    Font(R.font.schibsted_semibold, FontWeight.SemiBold),
    Font(R.font.schibsted_bold, FontWeight.Bold),
    Font(R.font.schibsted_extrabold, FontWeight.ExtraBold)
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Float = 0f) = TextStyle(
    fontFamily = Schibsted,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = spacing.sp
)

private val Type = Typography(
    headlineMedium = style(28, 34, FontWeight.ExtraBold, -0.6f),
    headlineSmall = style(23, 28, FontWeight.ExtraBold, -0.5f),
    titleLarge = style(19, 25, FontWeight.Bold, -0.2f),
    titleMedium = style(17, 22, FontWeight.Bold, -0.2f),
    titleSmall = style(15, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 22),
    bodyMedium = style(14, 19),
    bodySmall = style(13, 18),
    labelLarge = style(14, 18, FontWeight.SemiBold),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 14, FontWeight.Medium)
)

@Composable
fun WTubeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Ink,
            onPrimary = Bg,
            secondary = Signal,
            secondaryContainer = Fill,
            background = Bg,
            onBackground = Ink,
            surface = Bg,
            onSurface = Ink,
            onSurfaceVariant = Muted,
            surfaceContainerLow = Panel,
            surfaceContainer = Panel,
            surfaceContainerHigh = Panel,
            surfaceContainerHighest = Color(0xFF29292E),
            outline = Color(0xFF55555C),
            outlineVariant = Line,
            error = Signal
        ),
        typography = Type,
        content = content
    )
}
