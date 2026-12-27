package com.wtube.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wtube.app.R

val Space = Color(0xFF05060F)
val Panel = Color(0xFF0D0F1F)
val Cyan = Color(0xFF22D3EE)
val Violet = Color(0xFFA855F7)
val Magenta = Color(0xFFF43F9E)
val Ink = Color(0xFFF2F4FF)
val Muted = Color(0xFF8B90AE)

val Accent = Brush.linearGradient(listOf(Cyan, Violet))
private val GlassEdge = Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x08FFFFFF), Color(0x14A855F7)))

/** A translucent surface with a lit edge, the building block of the interface. */
fun Modifier.glass(shape: Shape, fill: Color = Color(0x0DFFFFFF)): Modifier =
    clip(shape).background(fill).border(1.dp, GlassEdge, shape)

/** The deep background with two soft lights in opposite corners. */
fun Modifier.nebula(): Modifier = background(Space).drawBehind {
    drawRect(
        Brush.radialGradient(
            listOf(Color(0x2622D3EE), Color.Transparent),
            center = Offset(0f, 0f),
            radius = size.width * 1.1f
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color(0x22A855F7), Color.Transparent),
            center = Offset(size.width, size.height * 0.42f),
            radius = size.width
        )
    )
}

private val Grotesk = FontFamily(
    Font(R.font.grotesk_regular, FontWeight.Normal),
    Font(R.font.grotesk_medium, FontWeight.Medium),
    Font(R.font.grotesk_bold, FontWeight.Bold)
)

private fun typography(): Typography {
    val base = Typography()
    fun TextStyle.grotesk() = copy(fontFamily = Grotesk)
    return Typography(
        displayLarge = base.displayLarge.grotesk(),
        displayMedium = base.displayMedium.grotesk(),
        displaySmall = base.displaySmall.grotesk(),
        headlineLarge = base.headlineLarge.grotesk(),
        headlineMedium = base.headlineMedium.grotesk(),
        headlineSmall = base.headlineSmall.grotesk(),
        titleLarge = base.titleLarge.grotesk(),
        titleMedium = base.titleMedium.grotesk(),
        titleSmall = base.titleSmall.grotesk(),
        bodyLarge = base.bodyLarge.grotesk(),
        bodyMedium = base.bodyMedium.grotesk(),
        bodySmall = base.bodySmall.grotesk(),
        labelLarge = base.labelLarge.grotesk(),
        labelMedium = base.labelMedium.grotesk(),
        labelSmall = base.labelSmall.grotesk()
    )
}

@Composable
fun WTubeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan,
            secondary = Violet,
            tertiary = Magenta,
            background = Space,
            surface = Panel,
            surfaceContainer = Panel,
            surfaceContainerLow = Panel,
            surfaceContainerHigh = Color(0xFF15182C),
            onPrimary = Space,
            onBackground = Ink,
            onSurface = Ink,
            onSurfaceVariant = Muted,
            outline = Color(0x33FFFFFF)
        ),
        typography = typography(),
        content = content
    )
}
