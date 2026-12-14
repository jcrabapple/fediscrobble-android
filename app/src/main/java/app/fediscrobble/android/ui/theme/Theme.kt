package app.fediscrobble.android.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fediscrobble.android.R

object FediColors {
    val Bg = Color(0xFF0B0E13)
    val Surface = Color(0xFF121721)
    val SurfaceRaised = Color(0xFF181F2C)
    val SurfaceInput = Color(0xFF0D1118)
    val SurfaceCode = Color(0xFF090C11)
    val Line = Color(0xFF232D3F)
    val ControlBorder = Color(0xFF566988)

    val Ink = Color(0xFFF4F7FB)
    val Muted = Color(0xFF9AA7BD)

    val Accent = Color(0xFF2EE5B5)
    val AccentHover = Color(0xFF57F0C7)
    val AccentInk = Color(0xFF051C16)
    val Warm = Color(0xFFFF8A5B)
    val Gold = Color(0xFFF7C95C)
    val Danger = Color(0xFFFF7A8A)

    val PanelBorder = BorderStroke(1.dp, Line)
    val WarmPanelBorder = BorderStroke(1.dp, Accent.copy(alpha = 0.34f))
    val PanelShape = RoundedCornerShape(16.dp)
    val ControlShape = RoundedCornerShape(10.dp)

    val WarmPanelBrush: Brush
        get() = Brush.linearGradient(
            colors = listOf(
                Color(0xFF15292A),
                Color(0xFF1D1D24),
                Color(0xFF221C22),
            )
        )
}

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_medium, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val FediDarkColorScheme = darkColorScheme(
    primary = FediColors.Accent,
    onPrimary = FediColors.AccentInk,
    primaryContainer = Color(0xFF133831),
    onPrimaryContainer = FediColors.Accent,
    secondary = FediColors.Warm,
    onSecondary = Color(0xFF260E05),
    secondaryContainer = Color(0xFF33201B),
    onSecondaryContainer = FediColors.Warm,
    tertiary = FediColors.Gold,
    background = FediColors.Bg,
    onBackground = FediColors.Ink,
    surface = FediColors.Surface,
    onSurface = FediColors.Ink,
    surfaceVariant = FediColors.SurfaceRaised,
    onSurfaceVariant = FediColors.Muted,
    outline = FediColors.ControlBorder,
    outlineVariant = FediColors.Line,
    error = FediColors.Danger,
    onError = Color(0xFF2B070C),
)

private val FediTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.6).sp,
        color = FediColors.Ink,
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp,
        color = FediColors.Ink,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.15).sp,
        color = FediColors.Ink,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = FediColors.Ink,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = FediColors.Ink,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
        color = FediColors.Muted,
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

@Composable
fun FediScrobbleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FediDarkColorScheme,
        typography = FediTypography,
        content = content,
    )
}

@Composable
fun AmbientVinylBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(FediColors.Bg)
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(FediColors.Accent.copy(alpha = 0.11f), Color.Transparent),
                    center = Offset(120f, -60f),
                    radius = 900f,
                )
            )
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(FediColors.Warm.copy(alpha = 0.09f), Color.Transparent),
                    center = Offset(980f, -40f),
                    radius = 820f,
                )
            ),
        content = content,
    )
}
