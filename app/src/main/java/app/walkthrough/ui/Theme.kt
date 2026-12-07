package app.walkthrough.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import app.walkthrough.R

private val LightColors = lightColorScheme(
    primary = Color(0xFF3557D6), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDE3FF), onPrimaryContainer = Color(0xFF0B1B5E),
    inversePrimary = Color(0xFFB8C4FF),
    secondary = Color(0xFF7A5900), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD978), onSecondaryContainer = Color(0xFF261A00),
    tertiary = Color(0xFFA8325C), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD9E3), onTertiaryContainer = Color(0xFF3F0019),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF9F8FF), onBackground = Color(0xFF1A1B23),
    surface = Color(0xFFF9F8FF), onSurface = Color(0xFF1A1B23),
    surfaceVariant = Color(0xFFE2E1F0), onSurfaceVariant = Color(0xFF45465A),
    surfaceTint = Color(0xFF3557D6),
    surfaceBright = Color(0xFFF9F8FF), surfaceDim = Color(0xFFD9D8E4),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF3F2FC),
    surfaceContainer = Color(0xFFEDECF7), surfaceContainerHigh = Color(0xFFE7E6F2),
    surfaceContainerHighest = Color(0xFFE1E0EC),
    outline = Color(0xFF75768A), outlineVariant = Color(0xFFC5C5D8),
    inverseSurface = Color(0xFF2F3038), inverseOnSurface = Color(0xFFF1F0FA),
    scrim = Color(0xFF000000),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB8C4FF), onPrimary = Color(0xFF102A80),
    primaryContainer = Color(0xFF2D46B4), onPrimaryContainer = Color(0xFFDDE3FF),
    inversePrimary = Color(0xFF3557D6),
    secondary = Color(0xFFF2C14E), onSecondary = Color(0xFF402D00),
    secondaryContainer = Color(0xFF5C4300), onSecondaryContainer = Color(0xFFFFDF9E),
    tertiary = Color(0xFFFFB1C8), onTertiary = Color(0xFF65002F),
    tertiaryContainer = Color(0xFF872045), onTertiaryContainer = Color(0xFFFFD9E3),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF111219), onBackground = Color(0xFFE3E1EC),
    surface = Color(0xFF111219), onSurface = Color(0xFFE3E1EC),
    surfaceVariant = Color(0xFF45465A), onSurfaceVariant = Color(0xFFC6C5DA),
    surfaceTint = Color(0xFFB8C4FF),
    surfaceBright = Color(0xFF373841), surfaceDim = Color(0xFF111219),
    surfaceContainerLowest = Color(0xFF0C0D14), surfaceContainerLow = Color(0xFF1A1B23),
    surfaceContainer = Color(0xFF1E1F28), surfaceContainerHigh = Color(0xFF282932),
    surfaceContainerHighest = Color(0xFF33343D),
    outline = Color(0xFF8F90A5), outlineVariant = Color(0xFF45465A),
    inverseSurface = Color(0xFFE3E1EC), inverseOnSurface = Color(0xFF2F3038),
    scrim = Color(0xFF000000),
)

/** A room's identity: a MaterialShapes polygon plus a container color pair. */
@Immutable
data class RoomStyle(val shape: RoundedPolygon, val container: Color, val onContainer: Color, val accent: Color)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val roomShapes = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny,
    MaterialShapes.Gem, MaterialShapes.Flower, MaterialShapes.Arch,
)

private val lightRoomColors = listOf(
    Triple(Color(0xFFFFD9E3), Color(0xFF3F0019), Color(0xFFD43F76)), // raspberry
    Triple(Color(0xFFC8F2E6), Color(0xFF00382D), Color(0xFF0E9C80)), // jade
    Triple(Color(0xFFE6DEFF), Color(0xFF22005D), Color(0xFF7452E0)), // violet
    Triple(Color(0xFFD1E8FF), Color(0xFF001D35), Color(0xFF1F86D6)), // sky
    Triple(Color(0xFFFFDDB8), Color(0xFF2C1600), Color(0xFFDB7A12)), // tangerine
    Triple(Color(0xFFDDF1B8), Color(0xFF162100), Color(0xFF5E9A1F)), // lime
)
private val darkRoomColors = listOf(
    Triple(Color(0xFF872045), Color(0xFFFFD9E3), Color(0xFFFF8AB2)),
    Triple(Color(0xFF00513F), Color(0xFFC8F2E6), Color(0xFF52D9B8)),
    Triple(Color(0xFF4F33A8), Color(0xFFE6DEFF), Color(0xFFB4A0FF)),
    Triple(Color(0xFF004A77), Color(0xFFD1E8FF), Color(0xFF7CC0FF)),
    Triple(Color(0xFF6A3B00), Color(0xFFFFDDB8), Color(0xFFFFB25E)),
    Triple(Color(0xFF2E4A00), Color(0xFFDDF1B8), Color(0xFFA7D86A)),
)

@Composable
fun roomStyle(index: Int): RoomStyle {
    val i = Math.floorMod(index, roomShapes.size)
    val (container, on, accent) = (if (isSystemInDarkTheme()) darkRoomColors else lightRoomColors)[i]
    return RoomStyle(roomShapes[i], container, on, accent)
}

@OptIn(ExperimentalTextApi::class)
private fun flex(weight: Int, round: Float = 0f, width: Float = 100f) = Font(
    R.font.google_sans_flex,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.width(width),
        FontVariation.Setting("ROND", round),
    ),
)

/** Interface face: Google Sans Flex, square terminals. */
val Sans = FontFamily(flex(400), flex(500), flex(600), flex(700))

/** Display face: same family, heavier and fully rounded. Used for headlines and numbers. */
val Rounded = FontFamily(flex(600, 100f), flex(700, 100f), flex(800, 100f, 104f))

private fun t(family: FontFamily, size: Int, line: Int, weight: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = family, fontSize = size.sp, lineHeight = line.sp,
    fontWeight = FontWeight(weight), letterSpacing = tracking.sp,
)

private val ExpressiveType = Typography(
    displayLarge = t(Rounded, 57, 64, 800, -1.0),
    displayMedium = t(Rounded, 45, 52, 800, -0.6),
    displaySmall = t(Rounded, 36, 44, 700, -0.4),
    headlineLarge = t(Sans, 28, 36, 600, -0.3),
    headlineMedium = t(Sans, 24, 32, 600, -0.2),
    headlineSmall = t(Sans, 22, 28, 600),
    titleLarge = t(Sans, 20, 28, 600),
    titleMedium = t(Sans, 16, 24, 600, 0.1),
    titleSmall = t(Sans, 14, 20, 600, 0.1),
    bodyLarge = t(Sans, 16, 24, 400, 0.2),
    bodyMedium = t(Sans, 14, 20, 400, 0.2),
    bodySmall = t(Sans, 12, 16, 400, 0.3),
    labelLarge = t(Sans, 14, 20, 600, 0.1),
    labelMedium = t(Sans, 12, 16, 600, 0.4),
    labelSmall = t(Sans, 11, 16, 600, 0.5),
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WalkthroughTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        motionScheme = MotionScheme.expressive(),
        typography = ExpressiveType,
        shapes = ExpressiveShapes,
        content = content,
    )
}

/** Kept-colors helper so screens don't re-derive them. */
val ColorScheme.kept: Color get() = secondaryContainer
val ColorScheme.onKept: Color get() = onSecondaryContainer
