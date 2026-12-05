package com.meghna.assistant

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class MeghnaVisualState {
    IDLE,
    LISTENING,
    SPEAKING
}

@Composable
fun MeghnaAnimatedBackground(
    visualState: MeghnaVisualState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "meghna_bg")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (visualState == MeghnaVisualState.SPEAKING) 3200 else 6500,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF070812),
                        Color(0xFF100B24),
                        Color(0xFF070A17)
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val ampFactor = when (visualState) {
                MeghnaVisualState.IDLE -> 0.03f
                MeghnaVisualState.LISTENING -> 0.055f
                MeghnaVisualState.SPEAKING -> 0.085f
            }

            val waveColors = listOf(
                Color(0xFF7C3AED).copy(alpha = 0.32f),
                Color(0xFF06B6D4).copy(alpha = 0.28f),
                Color(0xFFD946EF).copy(alpha = 0.22f)
            )

            waveColors.forEachIndexed { index, color ->
                val path = Path()
                val baseY = h * (0.35f + index * 0.16f)
                val amplitude = h * ampFactor * (1f + index * 0.2f)
                val freq = 0.0045f + index * 0.0012f
                val speedOffset = phase + index * 1.1f

                path.moveTo(0f, baseY)
                var x = 0f
                val step = 18f
                while (x <= w + step) {
                    val y = baseY +
                        sin(x * freq + speedOffset) * amplitude +
                        cos(x * (freq * 0.5f) - speedOffset * 0.7f) * (amplitude * 0.45f)
                    path.lineTo(x, y)
                    x += step
                }

                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = 6f + index * 2f, cap = StrokeCap.Round)
                )
            }
        }

        content()
    }
}

@Composable
fun MeghnaAnimatedOrbIcon(
    visualState: MeghnaVisualState,
    modifier: Modifier = Modifier,
    orbSize: Dp = 136.dp
) {
    val transition = rememberInfiniteTransition(label = "meghna_orb")

    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = when (visualState) {
            MeghnaVisualState.IDLE -> 1.03f
            MeghnaVisualState.LISTENING -> 1.10f
            MeghnaVisualState.SPEAKING -> 1.16f
        },
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (visualState) {
                    MeghnaVisualState.IDLE -> 2200
                    MeghnaVisualState.LISTENING -> 1100
                    MeghnaVisualState.SPEAKING -> 650
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    val ringAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (visualState == MeghnaVisualState.SPEAKING) 3500 else 8000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_rotation"
    )

    Box(
        modifier = modifier.size(orbSize * 1.3f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = (size.minDimension / 2f) * 0.62f * pulse

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF8B5CF6).copy(alpha = 0.45f),
                        Color(0xFF06B6D4).copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.55f
                ),
                radius = radius * 1.55f,
                center = center
            )

            rotate(degrees = ringAngle, pivot = center) {
                drawOval(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFF22D3EE),
                            Color(0xFFA855F7),
                            Color(0xFFEC4899),
                            Color(0xFF22D3EE)
                        )
                    ),
                    topLeft = Offset(center.x - radius * 1.25f, center.y - radius * 0.55f),
                    size = Size(radius * 2.5f, radius * 1.1f),
                    style = Stroke(width = 3.5f)
                )
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFF5D0FE),
                        Color(0xFF9333EA),
                        Color(0xFF0284C7),
                        Color(0xFF1E1B4B)
                    ),
                    center = Offset(center.x - radius * 0.28f, center.y - radius * 0.32f),
                    radius = radius * 1.15f
                ),
                radius = radius,
                center = center
            )

            drawCircle(
                color = Color.White.copy(alpha = 0.35f),
                radius = radius * 0.22f,
                center = Offset(center.x - radius * 0.34f, center.y - radius * 0.36f)
            )
        }
    }
}
