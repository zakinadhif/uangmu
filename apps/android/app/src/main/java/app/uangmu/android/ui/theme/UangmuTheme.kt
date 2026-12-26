package app.uangmu.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.uangmu.android.domain.RunwayHealthState

object UangmuColors {
    val Background = Color(0xFFFFFFFF)
    val Surface = Color(0xFFF7F7F7)
    val SurfaceHigh = Color(0xFFF0F0F0)
    val Ink = Color(0xFF0A0A0A)
    val InkMuted = Color(0xFF525252)
    val InkSubtle = Color(0xFF737373)
    val Border = Color(0xFFE5E5E5)
    val BorderStrong = Color(0xFF171717)

    // Bright functional state accents
    val Healthy = Color(0xFF00B86B)
    val HealthyBg = Color(0xFFE8F9F0)
    val Smoothing = Color(0xFFFF7A00)
    val SmoothingBg = Color(0xFFFFF3E8)
    val EatingSavings = Color(0xFFFF2D55)
    val EatingSavingsBg = Color(0xFFFFEBF0)
    val Payday = Color(0xFF0066FF)
    val PaydayBg = Color(0xFFEBF2FF)
}

data class HealthAccent(val color: Color, val bg: Color, val label: String)

fun getHealthAccent(state: RunwayHealthState): HealthAccent = when (state) {
    RunwayHealthState.HEALTHY -> HealthAccent(UangmuColors.Healthy, UangmuColors.HealthyBg, "Sesuai ritme")
    RunwayHealthState.SMOOTHING -> HealthAccent(UangmuColors.Smoothing, UangmuColors.SmoothingBg, "Menyesuaikan ritme")
    RunwayHealthState.EATING_SAVINGS -> HealthAccent(UangmuColors.EatingSavings, UangmuColors.EatingSavingsBg, "Memakan tabungan")
    RunwayHealthState.PAYDAY -> HealthAccent(UangmuColors.Payday, UangmuColors.PaydayBg, "Siklus baru dimulai")
}

private val LightColors = lightColorScheme(
    primary = UangmuColors.Ink,
    onPrimary = Color.White,
    primaryContainer = UangmuColors.BorderStrong,
    onPrimaryContainer = Color.White,
    secondary = UangmuColors.InkMuted,
    onSecondary = Color.White,
    secondaryContainer = UangmuColors.SurfaceHigh,
    onSecondaryContainer = UangmuColors.Ink,
    background = UangmuColors.Background,
    onBackground = UangmuColors.Ink,
    surface = UangmuColors.Background,
    onSurface = UangmuColors.Ink,
    surfaceVariant = UangmuColors.Surface,
    onSurfaceVariant = UangmuColors.InkMuted,
    surfaceContainerLowest = UangmuColors.Background,
    surfaceContainerLow = UangmuColors.Background,
    surfaceContainer = UangmuColors.Surface,
    surfaceContainerHigh = UangmuColors.SurfaceHigh,
    surfaceContainerHighest = UangmuColors.Border,
    outline = UangmuColors.BorderStrong,
    outlineVariant = UangmuColors.Border,
    error = UangmuColors.EatingSavings,
    onError = Color.White,
    errorContainer = UangmuColors.EatingSavingsBg,
    onErrorContainer = UangmuColors.EatingSavings
)

@Composable
fun UangmuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
