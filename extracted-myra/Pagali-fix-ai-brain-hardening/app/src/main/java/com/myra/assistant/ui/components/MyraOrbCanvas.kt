package com.myra.assistant.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.myra.assistant.model.OrbState
import com.myra.assistant.ui.theme.MyraCyan
import com.myra.assistant.ui.theme.MyraPurple
import com.myra.assistant.ui.theme.MyraPurpleSoft
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MyraOrbCanvas(
    orbState: OrbState,
    amplitude: Float,
    modifier: Modifier = Modifier,
    orbSize: Dp = 230.dp,
) {
    val infinite = rememberInfiniteTransition(label = "myra_orb")

    val pulseScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.13f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    val glowAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow",
    )

    val rotationAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rotation",
    )

    val thinkingAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "thinking",
    )

    val smoothAmplitude by animateFloatAsState(
        targetValue = (amplitude * 5f).coerceIn(0f, 1f),
        animationSpec = tween(90),
        label = "amp",
    )

    val (primary, secondary) = when (orbState) {
        OrbState.IDLE -> MyraCyan.copy(alpha = 0.88f) to Color(0xFF1D4ED8)
        OrbState.LISTENING -> MyraCyan to Color(0xFF3B82F6)
        OrbState.SPEAKING -> MyraPurpleSoft to MyraCyan
        OrbState.THINKING -> MyraCyan to Color(0xFF3B82F6)
    }

    Canvas(modifier = modifier.size(orbSize)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val center = Offset(cx, cy)
        val baseRadius = (minOf(size.width, size.height) * 0.295f) *
            (pulseScale + smoothAmplitude * 0.16f)
        val glowRadius = baseRadius * (2.05f + smoothAmplitude * 0.18f)

        // Soft ambient halo: broad and low-contrast, avoiding a neon "sticker" look.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primary.copy(alpha = glowAlpha * 0.22f),
                    secondary.copy(alpha = 0.10f),
                    Color.Transparent,
                ),
                center = center,
                radius = glowRadius,
            ),
            radius = glowRadius,
            center = center,
        )

        // Subtle depth shadow beneath the luminous glass sphere.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF020611).copy(alpha = 0.72f), Color.Transparent),
                center = Offset(cx + baseRadius * 0.12f, cy + baseRadius * 0.52f),
                radius = baseRadius * 1.35f,
            ),
            radius = baseRadius * 1.28f,
            center = Offset(cx + baseRadius * 0.10f, cy + baseRadius * 0.34f),
        )

        // Glass-like sphere with a cool, luminous core and deep blue outer edge.
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFF5FCFF).copy(alpha = 0.96f),
                    0.12f to Color(0xFFBDEEFF).copy(alpha = 0.98f),
                    0.38f to primary.copy(alpha = 0.98f),
                    0.72f to secondary.copy(alpha = 0.96f),
                    1.0f to Color(0xFF07152F),
                ),
                center = Offset(cx - baseRadius * 0.30f, cy - baseRadius * 0.34f),
                radius = baseRadius * 1.28f,
            ),
            radius = baseRadius,
            center = center,
        )

        // A restrained inner light bloom gives the sphere volume rather than a flat gradient.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.44f),
                    Color(0xFFB8F1FF).copy(alpha = 0.18f),
                    Color.Transparent,
                ),
                center = Offset(cx - baseRadius * 0.34f, cy - baseRadius * 0.40f),
                radius = baseRadius * 0.74f,
            ),
            radius = baseRadius * 0.74f,
            center = Offset(cx - baseRadius * 0.34f, cy - baseRadius * 0.40f),
        )

        // Fine glass rim and a quiet lower reflection.
        drawCircle(
            color = Color(0xFFDDF8FF).copy(alpha = 0.26f),
            radius = baseRadius * 0.985f,
            center = center,
            style = Stroke(width = 1.1f),
        )
        drawArc(
            color = Color.White.copy(alpha = 0.36f),
            startAngle = 24f,
            sweepAngle = 112f,
            useCenter = false,
            topLeft = Offset(cx - baseRadius * 0.80f, cy - baseRadius * 0.82f),
            size = Size(baseRadius * 1.60f, baseRadius * 1.64f),
            style = Stroke(width = baseRadius * 0.055f, cap = StrokeCap.Round),
        )
        drawArc(
            color = secondary.copy(alpha = 0.30f),
            startAngle = 18f,
            sweepAngle = 144f,
            useCenter = false,
            topLeft = Offset(cx - baseRadius * 0.88f, cy - baseRadius * 0.88f),
            size = Size(baseRadius * 1.76f, baseRadius * 1.76f),
            style = Stroke(width = 1.4f, cap = StrokeCap.Round),
        )

        // One delicate orbital trace, animated slowly; no busy dashed-ring cage.
        val orbitRadius = baseRadius * 1.24f
        rotate(
            degrees = rotationAngle * 0.22f,
            pivot = center,
        ) {
            drawArc(
                color = primary.copy(alpha = 0.42f),
                startAngle = 198f,
                sweepAngle = 104f,
                useCenter = false,
                topLeft = Offset(cx - orbitRadius, cy - orbitRadius),
                size = Size(orbitRadius * 2f, orbitRadius * 2f),
                style = Stroke(width = 1.8f, cap = StrokeCap.Round),
            )
        }

        // Listening and speaking get a few soft particles, not a distracting particle ring.
        if (orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING) {
            val particleRadius = baseRadius * 1.34f
            for (p in 0 until 5) {
                val angle = Math.toRadians((rotationAngle * 0.45f + p * 72f).toDouble())
                val px = cx + (particleRadius * cos(angle)).toFloat()
                val py = cy + (particleRadius * sin(angle)).toFloat()
                drawCircle(
                    color = (if (p % 2 == 0) Color(0xFFE9FBFF) else secondary)
                        .copy(alpha = 0.46f + smoothAmplitude * 0.28f),
                    radius = 1.6f + smoothAmplitude * 1.4f,
                    center = Offset(px, py),
                )
            }
        }

        // Thinking is indicated by two fine arcs around the glass core.
        if (orbState == OrbState.THINKING) {
            val thinkingRadius = baseRadius * 1.18f
            drawArc(
                color = MyraCyan.copy(alpha = 0.86f),
                startAngle = thinkingAngle,
                sweepAngle = 58f,
                useCenter = false,
                topLeft = Offset(cx - thinkingRadius, cy - thinkingRadius),
                size = Size(thinkingRadius * 2f, thinkingRadius * 2f),
                style = Stroke(width = 2.4f, cap = StrokeCap.Round),
            )
            drawArc(
                color = MyraPurpleSoft.copy(alpha = 0.72f),
                startAngle = thinkingAngle + 180f,
                sweepAngle = 42f,
                useCenter = false,
                topLeft = Offset(cx - thinkingRadius, cy - thinkingRadius),
                size = Size(thinkingRadius * 2f, thinkingRadius * 2f),
                style = Stroke(width = 2.0f, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
fun WaveformVisualizer(
    amplitude: Float,
    isActive: Boolean,
    accentColor: Color = MyraCyan,
    modifier: Modifier = Modifier,
) {
    val barCount = 20
    val bars = remember { mutableStateListOf<Float>().apply { repeat(barCount) { add(0.08f) } } }

    LaunchedEffect(amplitude, isActive) {
        val base = if (isActive) amplitude.coerceIn(0.06f, 1f) else 0.06f
        for (i in 0 until barCount) {
            val centerDist = kotlin.math.abs(i - (barCount - 1) / 2f) / (barCount / 2f)
            val envelope = (1f - centerDist * 0.65f).coerceAtLeast(0.25f)
            val jitter = if (isActive) (0.7f + ((i * 37 + (amplitude * 100).toInt()) % 5) * 0.1f) else 0.2f
            val target = (base * envelope * jitter).coerceIn(0.08f, 1f)
            bars[i] = bars[i] + (target - bars[i]) * 0.35f
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp),
    ) {
        val totalW = size.width
        val slotW = totalW / barCount
        val barW = (slotW * 0.52f).coerceAtLeast(3f)
        val maxH = size.height

        for (i in 0 until barCount) {
            val level = bars[i]
            val h = (maxH * level).coerceAtLeast(4f)
            val x = i * slotW + (slotW - barW) / 2f
            val y = (maxH - h) / 2f
            val alpha = (0.55f + level * 0.45f).coerceIn(0.55f, 1f)
            drawRoundRect(
                color = accentColor.copy(alpha = alpha),
                topLeft = Offset(x, y),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}
