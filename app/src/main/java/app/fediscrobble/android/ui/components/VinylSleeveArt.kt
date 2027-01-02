package app.fediscrobble.android.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlin.math.abs

private val LABEL_PALETTES = listOf(
    Color(0xFF2EE5B5) to Color(0xFF0E7C61),
    Color(0xFFFF8A5B) to Color(0xFFB8421B),
    Color(0xFFF7C95C) to Color(0xFFA87510),
    Color(0xFF6AA9FF) to Color(0xFF2656A8),
    Color(0xFFF274A6) to Color(0xFF9B2C5B),
)

internal fun isReducedMotionEnabled(context: Context): Boolean = try {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
} catch (_: Throwable) {
    false
}

@Composable
internal fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reduced by remember(context) { mutableStateOf(isReducedMotionEnabled(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reduced = isReducedMotionEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return reduced
}

@Composable
fun VinylSleeveArt(
    coverUrl: String?,
    seed: String,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    spinning: Boolean = false,
) {
    val shape = RoundedCornerShape(cornerRadius)
    var failedUrl by remember(coverUrl) { mutableStateOf<String?>(null) }
    val showCover = !coverUrl.isNullOrBlank() && failedUrl != coverUrl

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color(0xFF10151F))
            .border(1.dp, app.fediscrobble.android.ui.theme.FediColors.Line, shape)
    ) {
        if (showCover) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failedUrl = coverUrl },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val context = LocalContext.current
            val reduceMotion = remember { isReducedMotionEnabled(context) }
            val palette = remember(seed) {
                var hash = 0
                for (ch in seed) {
                    hash = hash * 31 + ch.code
                }
                LABEL_PALETTES[abs(hash) % LABEL_PALETTES.size]
            }
            val rotation = if (spinning && !reduceMotion) {
                val infinite = rememberInfiniteTransition(label = "vinyl_spin")
                val angle by infinite.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 9000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "vinyl_angle",
                )
                angle
            } else {
                0f
            }

            ProceduralVinylDisc(
                primaryLabel = palette.first,
                secondaryLabel = palette.second,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .rotate(rotation),
            )
        }
    }
}

@Composable
fun ProceduralVinylDisc(
    primaryLabel: Color = Color(0xFF2EE5B5),
    secondaryLabel: Color = Color(0xFF0E7C61),
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val diameter = size.minDimension
        val radius = diameter / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        drawCircle(color = Color(0xFF0B0E13), radius = radius * 0.96f, center = center)
        drawCircle(
            color = Color(0xFF273245),
            radius = radius * 0.96f,
            center = center,
            style = Stroke(width = (diameter * 0.03f).coerceAtLeast(1f)),
        )
        drawCircle(
            color = Color(0xFF1B2332),
            radius = radius * 0.76f,
            center = center,
            style = Stroke(width = (diameter * 0.02f).coerceAtLeast(1f)),
        )
        drawCircle(
            color = Color(0xFF1B2332),
            radius = radius * 0.58f,
            center = center,
            style = Stroke(width = (diameter * 0.02f).coerceAtLeast(1f)),
        )
        val arcRadius = radius * 0.62f
        drawArc(
            color = primaryLabel.copy(alpha = 0.4f),
            startAngle = 200f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2f, arcRadius * 2f),
            style = Stroke(width = (diameter * 0.035f).coerceAtLeast(1.5f), cap = StrokeCap.Round),
        )
        drawCircle(color = primaryLabel, radius = radius * 0.36f, center = center)
        drawCircle(color = secondaryLabel.copy(alpha = 0.35f), radius = radius * 0.24f, center = center)
        drawCircle(color = Color(0xFF0B0E13), radius = radius * 0.1f, center = center)
    }
}
