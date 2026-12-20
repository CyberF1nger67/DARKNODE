package dev.vlad.pvecontrol.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB066),
    onPrimary = Color(0xFF3D1F00),
    primaryContainer = Color(0xFF572F00),
    onPrimaryContainer = Color(0xFFFFDCC0),
    secondary = Color(0xFFA8B7C9),
    onSecondary = Color(0xFF15202D),
    secondaryContainer = Color(0xFF2A3645),
    onSecondaryContainer = Color(0xFFD7E2F0),
    tertiary = Color(0xFF5FD3C7),
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF005049),
    onTertiaryContainer = Color(0xFFB8F5EE),
    background = Color(0xFF0C1117),
    onBackground = Color(0xFFE6EBF2),
    surface = Color(0xFF121820),
    onSurface = Color(0xFFE6EBF2),
    surfaceVariant = Color(0xFF26303C),
    onSurfaceVariant = Color(0xFFAAB6C4),
    surfaceDim = Color(0xFF090D12),
    surfaceBright = Color(0xFF1B2430),
    surfaceContainerLowest = Color(0xFF090D12),
    surfaceContainerLow = Color(0xFF0F151C),
    surfaceContainer = Color(0xFF151C25),
    surfaceContainerHigh = Color(0xFF1B2430),
    surfaceContainerHighest = Color(0xFF222C39),
    outline = Color(0xFF73808F),
    outlineVariant = Color(0xFF2E3947),
    inverseSurface = Color(0xFFE6EBF2),
    inverseOnSurface = Color(0xFF121820),
    inversePrimary = Color(0xFFB45309),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB45309),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFBE9D7),
    onPrimaryContainer = Color(0xFF4A2400),
    secondary = Color(0xFF334155),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7ECF2),
    onSecondaryContainer = Color(0xFF1F2937),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCCF5EF),
    onTertiaryContainer = Color(0xFF00332E),
    background = Color(0xFFF3F5F8),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE8EDF3),
    onSurfaceVariant = Color(0xFF4B5563),
    surfaceDim = Color(0xFFDDE2E8),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F9FB),
    surfaceContainer = Color(0xFFF1F4F7),
    surfaceContainerHigh = Color(0xFFEBEFF4),
    surfaceContainerHighest = Color(0xFFE3E8EE),
    outline = Color(0xFF7C8794),
    outlineVariant = Color(0xFFD3DAE3),
    inverseSurface = Color(0xFF1F2937),
    inverseOnSurface = Color(0xFFF3F5F8),
    inversePrimary = Color(0xFFFFB066),
    error = Color(0xFFB42318),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE4E2),
    onErrorContainer = Color(0xFF5C1611)
)

/** Dark summary panel, identical in both themes. */
@Composable
fun pvePanelColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFF0F151C) else Color(0xFF1B2430)

@Composable
fun pvePanelBorder(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFF2A3543) else Color(0xFF2C3A4A)

/** Accent palette: light and dark variants of the primary colors. */
data class AccentPalette(
    val id: String,
    val title: String,
    val swatch: Color,
    val lightPrimary: Color,
    val lightOnPrimary: Color,
    val lightPrimaryContainer: Color,
    val lightOnPrimaryContainer: Color,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkPrimaryContainer: Color,
    val darkOnPrimaryContainer: Color,
    val darkInversePrimary: Color
)

val AccentPalettes = listOf(
    AccentPalette(
        id = "amber",
        title = "Янтарный",
        swatch = Color(0xFFB45309),
        lightPrimary = Color(0xFFB45309),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFFBE9D7),
        lightOnPrimaryContainer = Color(0xFF4A2400),
        darkPrimary = Color(0xFFFFB066),
        darkOnPrimary = Color(0xFF3D1F00),
        darkPrimaryContainer = Color(0xFF572F00),
        darkOnPrimaryContainer = Color(0xFFFFDCC0),
        darkInversePrimary = Color(0xFFB45309)
    ),
    AccentPalette(
        id = "blue",
        title = "Синий",
        swatch = Color(0xFF2563EB),
        lightPrimary = Color(0xFF2563EB),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFDBEAFE),
        lightOnPrimaryContainer = Color(0xFF172554),
        darkPrimary = Color(0xFF90B4FF),
        darkOnPrimary = Color(0xFF0A2A66),
        darkPrimaryContainer = Color(0xFF1E3A8A),
        darkOnPrimaryContainer = Color(0xFFD6E4FF),
        darkInversePrimary = Color(0xFF2563EB)
    ),
    AccentPalette(
        id = "green",
        title = "Зелёный",
        swatch = Color(0xFF15803D),
        lightPrimary = Color(0xFF15803D),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFDCFCE7),
        lightOnPrimaryContainer = Color(0xFF052E16),
        darkPrimary = Color(0xFF6EE7A0),
        darkOnPrimary = Color(0xFF052E16),
        darkPrimaryContainer = Color(0xFF14532D),
        darkOnPrimaryContainer = Color(0xFFC6F6D5),
        darkInversePrimary = Color(0xFF15803D)
    ),
    AccentPalette(
        id = "violet",
        title = "Фиолетовый",
        swatch = Color(0xFF7C3AED),
        lightPrimary = Color(0xFF7C3AED),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFEDE9FE),
        lightOnPrimaryContainer = Color(0xFF2E1065),
        darkPrimary = Color(0xFFC4B5FD),
        darkOnPrimary = Color(0xFF2E1065),
        darkPrimaryContainer = Color(0xFF4C1D95),
        darkOnPrimaryContainer = Color(0xFFEDE9FE),
        darkInversePrimary = Color(0xFF7C3AED)
    ),
    AccentPalette(
        id = "red",
        title = "Красный",
        swatch = Color(0xFFDC2626),
        lightPrimary = Color(0xFFDC2626),
        lightOnPrimary = Color(0xFFFFFFFF),
        lightPrimaryContainer = Color(0xFFFEE2E2),
        lightOnPrimaryContainer = Color(0xFF450A0A),
        darkPrimary = Color(0xFFFFB4AB),
        darkOnPrimary = Color(0xFF690005),
        darkPrimaryContainer = Color(0xFF7F1D1D),
        darkOnPrimaryContainer = Color(0xFFFFDAD6),
        darkInversePrimary = Color(0xFFDC2626)
    )
)

fun accentPalette(id: String): AccentPalette =
    AccentPalettes.firstOrNull { it.id == id } ?: AccentPalettes.first()

private val AppTypography = Typography().let { t ->
    t.copy(
        headlineSmall = t.headlineSmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp
        ),
        titleLarge = t.titleLarge.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.1).sp
        ),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(lineHeight = 22.sp),
        bodyMedium = t.bodyMedium.copy(lineHeight = 20.sp),
        bodySmall = t.bodySmall.copy(lineHeight = 17.sp),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.Medium),
        labelMedium = t.labelMedium.copy(fontWeight = FontWeight.Medium),
        labelSmall = t.labelSmall.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp)
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

@Composable
fun DarknodeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accent: String = "amber",
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val palette = accentPalette(accent)
    val scheme = if (darkTheme) {
        DarkColors.copy(
            primary = palette.darkPrimary,
            onPrimary = palette.darkOnPrimary,
            primaryContainer = palette.darkPrimaryContainer,
            onPrimaryContainer = palette.darkOnPrimaryContainer,
            inversePrimary = palette.darkInversePrimary
        )
    } else {
        LightColors.copy(
            primary = palette.lightPrimary,
            onPrimary = palette.lightOnPrimary,
            primaryContainer = palette.lightPrimaryContainer,
            onPrimaryContainer = palette.lightOnPrimaryContainer,
            inversePrimary = palette.darkPrimary
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
