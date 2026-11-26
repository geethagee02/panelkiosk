package io.github.geethagee02.panelkiosk.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object PanelColors {
    val Background = Color(0xFF0B1016)
    val Surface = Color(0xFF131B24)
    val SurfaceHigh = Color(0xFF1B2530)
    val Text = Color(0xFFE6EDF3)
    val Muted = Color(0xFF8B98A5)
    val Ok = Color(0xFF3FB950)
    val Warn = Color(0xFFD29922)
    val Bad = Color(0xFFF85149)
    val Info = Color(0xFF58A6FF)
}

private val Mono = FontFamily.Monospace

private val PanelTypography = Typography(
    displaySmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 40.sp),
    headlineSmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleMedium = TextStyle(fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
    bodyLarge = TextStyle(fontFamily = Mono, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = Mono, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 18.sp),
    labelSmall = TextStyle(fontFamily = Mono, fontSize = 12.sp),
)

@Composable
fun PanelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = PanelColors.Ok,
            secondary = PanelColors.Info,
            error = PanelColors.Bad,
            background = PanelColors.Background,
            surface = PanelColors.Surface,
            onBackground = PanelColors.Text,
            onSurface = PanelColors.Text,
        ),
        typography = PanelTypography,
        content = content,
    )
}
