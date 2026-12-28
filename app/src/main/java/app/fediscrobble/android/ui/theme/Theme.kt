package app.fediscrobble.android.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fediscrobble.android.R
import app.fediscrobble.android.data.AppSettings
import app.fediscrobble.android.ui.components.isReducedMotionEnabled

@Immutable
data class FediColorPalette(
    val bg: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceInput: Color,
    val surfaceCode: Color,
    val line: Color,
    val controlBorder: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val accentHover: Color,
    val accentInk: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val warm: Color,
    val warmContainer: Color,
    val onWarmContainer: Color,
    val gold: Color,
    val goldContainer: Color,
    val onGoldContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val onDanger: Color,
    val isLight: Boolean,
)

val NocturnalPalette = FediColorPalette(
    bg = Color(0xFF0B0E13),
    surface = Color(0xFF121721),
    surfaceRaised = Color(0xFF181F2C),
    surfaceInput = Color(0xFF0D1118),
    surfaceCode = Color(0xFF090C11),
    line = Color(0xFF232D3F),
    controlBorder = Color(0xFF6B80A3),
    ink = Color(0xFFF4F7FB),
    muted = Color(0xFF9AA7BD),
    accent = Color(0xFF2EE5B5),
    accentHover = Color(0xFF57F0C7),
    accentInk = Color(0xFF051C16),
    accentContainer = Color(0xFF133831),
    onAccentContainer = Color(0xFF2EE5B5),
    warm = Color(0xFFFF8A5B),
    warmContainer = Color(0xFF33201B),
    onWarmContainer = Color(0xFFFF8A5B),
    gold = Color(0xFFF7C95C),
    goldContainer = Color(0xFF332C16),
    onGoldContainer = Color(0xFFF7C95C),
    danger = Color(0xFFFF7A8A),
    dangerContainer = Color(0xFF3A171D),
    onDangerContainer = Color(0xFFFF7A8A),
    onDanger = Color(0xFF2B070C),
    isLight = false,
)

val OledDarkPalette = NocturnalPalette.copy(
    bg = Color(0xFF000000),
    surface = Color(0xFF0B0E13),
    surfaceRaised = Color(0xFF121721),
    surfaceInput = Color(0xFF05070A),
    surfaceCode = Color(0xFF05070A),
)

val LightPalette = FediColorPalette(
    bg = Color(0xFFF4F1EA),
    surface = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFE9E5DC),
    surfaceInput = Color(0xFFFFFFFF),
    surfaceCode = Color(0xFFE9E5DC),
    line = Color(0xFFC9C2B6),
    controlBorder = Color(0xFF737B88),
    ink = Color(0xFF151A23),
    muted = Color(0xFF525D6D),
    accent = Color(0xFF00745C),
    accentHover = Color(0xFF005F4B),
    accentInk = Color(0xFFFFFFFF),
    accentContainer = Color(0xFFC8F4E5),
    onAccentContainer = Color(0xFF063D31),
    warm = Color(0xFFA33D17),
    warmContainer = Color(0xFFF8D8CA),
    onWarmContainer = Color(0xFF64250D),
    gold = Color(0xFF6B4B00),
    goldContainer = Color(0xFFF5E7B4),
    onGoldContainer = Color(0xFF4D3700),
    danger = Color(0xFFA91F36),
    dangerContainer = Color(0xFFF9D7DC),
    onDangerContainer = Color(0xFF771225),
    onDanger = Color(0xFFFFFFFF),
    isLight = true,
)

val LocalFediColors = staticCompositionLocalOf { NocturnalPalette }

object FediColors {
    val Bg: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.bg
    val Surface: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.surface
    val SurfaceRaised: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.surfaceRaised
    val SurfaceInput: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.surfaceInput
    val SurfaceCode: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.surfaceCode
    val Line: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.line
    val ControlBorder: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.controlBorder

    val Ink: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.ink
    val Muted: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.muted

    val Accent: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.accent
    val AccentHover: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.accentHover
    val AccentInk: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.accentInk
    val AccentContainer: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.accentContainer
    val Warm: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.warm
    val WarmContainer: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.warmContainer
    val Gold: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.gold
    val GoldContainer: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.goldContainer
    val Danger: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.danger
    val DangerContainer: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.dangerContainer
    val OnDanger: Color
        @Composable @ReadOnlyComposable get() = LocalFediColors.current.onDanger

    val PanelBorder: BorderStroke
        @Composable @ReadOnlyComposable get() = BorderStroke(1.dp, LocalFediColors.current.line)
    val WarmPanelBorder: BorderStroke
        @Composable @ReadOnlyComposable get() = BorderStroke(1.dp, LocalFediColors.current.accent.copy(alpha = 0.34f))
    val PanelShape = RoundedCornerShape(16.dp)
    val ControlShape = RoundedCornerShape(10.dp)

    val WarmPanelBrush: Brush
        @Composable @ReadOnlyComposable get() {
            val p = LocalFediColors.current
            return if (p.isLight) {
                Brush.linearGradient(
                    colors = listOf(
                        p.surface,
                        p.accentContainer.copy(alpha = 0.38f),
                        p.warmContainer.copy(alpha = 0.32f),
                    )
                )
            } else if (p.bg == Color.Black) {
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0E1D1F),
                        Color(0xFF14151B),
                        Color(0xFF1A1419),
                    )
                )
            } else {
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF15292A),
                        Color(0xFF1D1D24),
                        Color(0xFF221C22),
                    )
                )
            }
        }
}

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_medium, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val FediTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.6).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.15).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
)

fun resolveEffectiveIsLight(themeMode: String, systemDark: Boolean): Boolean = when (themeMode) {
    AppSettings.THEME_LIGHT -> true
    AppSettings.THEME_SYSTEM -> !systemDark
    else -> false
}

fun resolvePalette(
    themeMode: String,
    systemDark: Boolean,
    dynamicColorEnabled: Boolean,
    context: Context? = null,
): Pair<FediColorPalette, ColorScheme> {
    val useLight = resolveEffectiveIsLight(themeMode, systemDark)
    val basePalette = when {
        useLight -> LightPalette
        themeMode == AppSettings.THEME_DARK -> OledDarkPalette
        else -> NocturnalPalette
    }

    if (dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context != null) {
        val dyn = if (useLight) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)
        val palette = basePalette.copy(
            bg = if (!useLight && themeMode == AppSettings.THEME_DARK) Color.Black else dyn.background,
            surface = dyn.surface,
            surfaceRaised = dyn.surfaceVariant,
            surfaceInput = dyn.surfaceContainerLow,
            surfaceCode = dyn.surfaceContainer,
            line = dyn.outlineVariant,
            controlBorder = dyn.outline,
            ink = dyn.onBackground,
            muted = dyn.onSurfaceVariant,
            accent = dyn.primary,
            accentHover = dyn.primary,
            accentInk = dyn.onPrimary,
            accentContainer = dyn.primaryContainer,
            onAccentContainer = dyn.onPrimaryContainer,
        )
        return palette to dyn.copy(
            background = palette.bg,
            error = basePalette.danger,
            onError = basePalette.onDanger,
            errorContainer = basePalette.dangerContainer,
            onErrorContainer = basePalette.onDangerContainer,
        )
    }

    val colorScheme = if (useLight) {
        lightColorScheme(
            primary = basePalette.accent,
            onPrimary = basePalette.accentInk,
            primaryContainer = basePalette.accentContainer,
            onPrimaryContainer = basePalette.onAccentContainer,
            secondary = basePalette.warm,
            onSecondary = Color.White,
            secondaryContainer = basePalette.warmContainer,
            onSecondaryContainer = basePalette.onWarmContainer,
            tertiary = basePalette.gold,
            tertiaryContainer = basePalette.goldContainer,
            onTertiaryContainer = basePalette.onGoldContainer,
            background = basePalette.bg,
            onBackground = basePalette.ink,
            surface = basePalette.surface,
            onSurface = basePalette.ink,
            surfaceVariant = basePalette.surfaceRaised,
            onSurfaceVariant = basePalette.muted,
            outline = basePalette.controlBorder,
            outlineVariant = basePalette.line,
            error = basePalette.danger,
            onError = basePalette.onDanger,
            errorContainer = basePalette.dangerContainer,
            onErrorContainer = basePalette.onDangerContainer,
        )
    } else {
        darkColorScheme(
            primary = basePalette.accent,
            onPrimary = basePalette.accentInk,
            primaryContainer = basePalette.accentContainer,
            onPrimaryContainer = basePalette.onAccentContainer,
            secondary = basePalette.warm,
            onSecondary = Color(0xFF260E05),
            secondaryContainer = basePalette.warmContainer,
            onSecondaryContainer = basePalette.onWarmContainer,
            tertiary = basePalette.gold,
            tertiaryContainer = basePalette.goldContainer,
            onTertiaryContainer = basePalette.onGoldContainer,
            background = basePalette.bg,
            onBackground = basePalette.ink,
            surface = basePalette.surface,
            onSurface = basePalette.ink,
            surfaceVariant = basePalette.surfaceRaised,
            onSurfaceVariant = basePalette.muted,
            outline = basePalette.controlBorder,
            outlineVariant = basePalette.line,
            error = basePalette.danger,
            onError = basePalette.onDanger,
            errorContainer = basePalette.dangerContainer,
            onErrorContainer = basePalette.onDangerContainer,
        )
    }
    return basePalette to colorScheme
}

@Composable
fun FediScrobbleTheme(
    themeMode: String = AppSettings.THEME_NOCTURNAL,
    dynamicColorEnabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val (palette, colorScheme) = remember(themeMode, systemDark, dynamicColorEnabled) {
        resolvePalette(
            themeMode = themeMode,
            systemDark = systemDark,
            dynamicColorEnabled = dynamicColorEnabled,
            context = context,
        )
    }
    CompositionLocalProvider(
        LocalFediColors provides palette,
        LocalContentColor provides palette.ink,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FediTypography,
            content = content,
        )
    }
}

@Composable
fun AmbientVinylBackdrop(
    surfaceBlurEnabled: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val reduceMotion = remember { isReducedMotionEnabled(context) }
    val p = LocalFediColors.current
    val blurModifier = if (surfaceBlurEnabled && !reduceMotion && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(18.dp)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(p.bg),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(blurModifier)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(p.accent.copy(alpha = if (p.isLight) 0.08f else 0.11f), Color.Transparent),
                        center = Offset(120f, -60f),
                        radius = 900f,
                    )
                )
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(p.warm.copy(alpha = if (p.isLight) 0.06f else 0.09f), Color.Transparent),
                        center = Offset(980f, -40f),
                        radius = 820f,
                    )
                )
        )
        content()
    }
}
