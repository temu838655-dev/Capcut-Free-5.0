package dev.capcap.mobile.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.capcap.mobile.R

object StudioColors {
    val Background = Color(0xFF0D0E12)
    val Surface = Color(0xFF161922)
    val SurfaceHigh = Color(0xFF212634)
    val Accent = Color(0xFF3DF5C8)
    val Subtitle = Color(0xFFFFB454)
    val Violet = Color(0xFF9D8CFF)
    val Text = Color(0xFFF1F5F9)
    val Muted = Color(0xFF9AA4B8)
    val Danger = Color(0xFFFF6B7A)
}

private val Montserrat = FontFamily(
    Font(R.font.montserrat_regular, FontWeight.Normal),
    Font(R.font.montserrat_bold, FontWeight.Bold)
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Montserrat, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val StudioType = Typography(
    headlineSmall = style(22, 30, FontWeight.Bold),
    titleLarge = style(19, 26, FontWeight.Bold),
    titleMedium = style(16, 22, FontWeight.Bold),
    titleSmall = style(14, 20, FontWeight.Bold),
    bodyLarge = style(15, 22),
    bodyMedium = style(14, 20),
    bodySmall = style(12, 17),
    labelLarge = style(14, 20, FontWeight.Bold),
    labelMedium = style(12, 16, FontWeight.Bold),
    labelSmall = style(11, 15)
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = StudioColors.Accent,
            onPrimary = StudioColors.Background,
            primaryContainer = Color(0xFF15483F),
            onPrimaryContainer = StudioColors.Accent,
            secondary = StudioColors.Violet,
            secondaryContainer = Color(0xFF2E2A55),
            onSecondaryContainer = StudioColors.Text,
            tertiary = StudioColors.Subtitle,
            background = StudioColors.Background,
            onBackground = StudioColors.Text,
            surface = StudioColors.Background,
            onSurface = StudioColors.Text,
            surfaceVariant = StudioColors.SurfaceHigh,
            onSurfaceVariant = StudioColors.Muted,
            surfaceContainerLowest = StudioColors.Background,
            surfaceContainerLow = StudioColors.Surface,
            surfaceContainer = StudioColors.Surface,
            surfaceContainerHigh = StudioColors.SurfaceHigh,
            surfaceContainerHighest = StudioColors.SurfaceHigh,
            outline = Color(0xFF3A4155),
            error = StudioColors.Danger
        ),
        typography = StudioType,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}
