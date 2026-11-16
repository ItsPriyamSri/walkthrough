package app.walkthrough.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Field-tool palette, from the reference: cream + deep green + lime highlight.
private val Cream = Color(0xFFF5F3EC)
private val Surface = Color(0xFFFFFFFF)
private val GreenDeep = Color(0xFF3F6212)
private val GreenMid = Color(0xFF4D7C0F)
private val Lime = Color(0xFF84CC16)
private val Ink = Color(0xFF1F2937)
private val Muted = Color(0xFF6B7280)
private val Outline = Color(0xFFE4E1D5)

private val LightColors = lightColorScheme(
    primary = GreenDeep,
    onPrimary = Color(0xFFF5F3EC),
    primaryContainer = Color(0xFFE7F0D4),
    onPrimaryContainer = GreenDeep,
    secondary = GreenMid,
    onSecondary = Color(0xFFF5F3EC),
    secondaryContainer = Color(0xFFEDF3E0),
    onSecondaryContainer = GreenDeep,
    tertiary = Lime,
    onTertiary = Ink,
    background = Cream,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = Cream,
    onSurfaceVariant = Muted,
    outline = Outline,
    outlineVariant = Outline,
    error = Color(0xFFB91C1C),
)

@Composable
fun WalkthroughTheme(content: @Composable () -> Unit) {
    // Light-only field tool; no dark theme (outdoor glare readability).
    MaterialTheme(
        colorScheme = LightColors,
        typography = androidx.compose.material3.Typography(
            headlineMedium = androidx.compose.material3.Typography().headlineMedium.copy(color = Ink),
        ),
        content = content,
    )
}
