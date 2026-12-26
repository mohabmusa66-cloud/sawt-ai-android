package com.sawtai.agent.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sin

enum class LaylaAvatarState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

/**
 * Animated mini girl avatar for Layla drawn with Compose Canvas:
 * - Soft breathing motion & periodic natural eye blinking
 * - Expressive animated mouth when speaking
 * - Audio-reactive glowing soundwave halo when listening
 * - Rotating sparkling star aura when thinking
 */
@Composable
fun LaylaAvatar(
    avatarState: LaylaAvatarState,
    audioLevel: Float = 0f,
    size: Dp = 76.dp,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "laylaAvatar")

    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )
    val blinkPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "blink"
    )
    val talkPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(420, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "talk"
    )
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )

    val eyeScaleY = when {
        blinkPhase in 0.92f..0.97f -> 0.14f
        avatarState == LaylaAvatarState.SPEAKING -> 0.92f
        else -> 1f
    }

    val ringColor = when (avatarState) {
        LaylaAvatarState.LISTENING -> Color(0xFF10B981)
        LaylaAvatarState.SPEAKING -> Color(0xFFF472B6)
        LaylaAvatarState.THINKING -> Color(0xFFFBBF24)
        LaylaAvatarState.IDLE -> Color(0xFFA78BFA)
    }

    Canvas(
        modifier = modifier
            .size(size)
            .clickable(onClick = onClick)
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f + (breath - 0.5f) * h * 0.025f
        val baseR = w * 0.42f

        // Audio-reactive glowing aura
        val pulseBoost = when (avatarState) {
            LaylaAvatarState.LISTENING -> 0.06f + audioLevel.coerceIn(0f, 1f) * 0.16f
            LaylaAvatarState.SPEAKING -> 0.05f + ((sin(talkPhase) + 1f) * 0.04f)
            LaylaAvatarState.THINKING -> 0.06f
            LaylaAvatarState.IDLE -> 0.02f + breath * 0.03f
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ringColor.copy(alpha = 0.55f), Color.Transparent),
                center = Offset(cx, cy),
                radius = baseR * (1.26f + pulseBoost)
            ),
            radius = baseR * (1.26f + pulseBoost),
            center = Offset(cx, cy)
        )

        // Thinking rotating sparkle ring
        if (avatarState == LaylaAvatarState.THINKING) {
            rotate(spin, Offset(cx, cy)) {
                drawArc(
                    color = Color(0xFFFDE68A),
                    startAngle = 0f,
                    sweepAngle = 80f,
                    useCenter = false,
                    topLeft = Offset(cx - baseR * 1.12f, cy - baseR * 1.12f),
                    size = Size(baseR * 2.24f, baseR * 2.24f),
                    style = Stroke(width = w * 0.035f)
                )
            }
        }

        // Midnight circle backdrop
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF1F1147), Color(0xFF0E2A47))
            ),
            radius = baseR,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = ringColor.copy(alpha = 0.85f),
            radius = baseR,
            center = Offset(cx, cy),
            style = Stroke(width = w * 0.035f)
        )

        // Girl flowing dark-plum hair back layer
        val hairPath = Path().apply {
            moveTo(cx - baseR * 0.64f, cy - baseR * 0.05f)
            cubicTo(
                cx - baseR * 0.72f, cy - baseR * 0.78f,
                cx + baseR * 0.72f, cy - baseR * 0.78f,
                cx + baseR * 0.64f, cy - baseR * 0.05f
            )
            lineTo(cx + baseR * 0.70f, cy + baseR * 0.62f)
            cubicTo(
                cx + baseR * 0.35f, cy + baseR * 0.82f,
                cx - baseR * 0.35f, cy + baseR * 0.82f,
                cx - baseR * 0.70f, cy + baseR * 0.62f
            )
            close()
        }
        drawPath(hairPath, color = Color(0xFF3B1D5E))

        // Shoulders / cozy teal-rose top
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color(0xFFF472B6), Color(0xFF8B5CF6))),
            topLeft = Offset(cx - baseR * 0.50f, cy + baseR * 0.44f),
            size = Size(baseR * 1.00f, baseR * 0.45f),
            cornerRadius = CornerRadius(baseR * 0.35f, baseR * 0.35f)
        )

        // Face oval
        val faceW = baseR * 0.88f
        val faceH = baseR * 0.96f
        drawRoundRect(
            color = Color(0xFFF9D5BE),
            topLeft = Offset(cx - faceW / 2f, cy - faceH * 0.46f),
            size = Size(faceW, faceH),
            cornerRadius = CornerRadius(faceW * 0.48f, faceH * 0.48f)
        )

        // Soft warm bangs sweeping across forehead
        val bangs = Path().apply {
            moveTo(cx - faceW * 0.52f, cy - faceH * 0.06f)
            cubicTo(
                cx - faceW * 0.48f, cy - faceH * 0.62f,
                cx + faceW * 0.48f, cy - faceH * 0.62f,
                cx + faceW * 0.52f, cy - faceH * 0.04f
            )
            cubicTo(
                cx + faceW * 0.25f, cy - faceH * 0.34f,
                cx - faceW * 0.02f, cy - faceH * 0.18f,
                cx - faceW * 0.52f, cy - faceH * 0.06f
            )
            close()
        }
        drawPath(bangs, color = Color(0xFF4C2378))

        // Rosy cheeks
        drawCircle(Color(0x55F472B6), radius = faceW * 0.11f, center = Offset(cx - faceW * 0.27f, cy + faceH * 0.10f))
        drawCircle(Color(0x55F472B6), radius = faceW * 0.11f, center = Offset(cx + faceW * 0.27f, cy + faceH * 0.10f))

        // Expressive eyes (glance subtly when thinking)
        val glanceX = if (avatarState == LaylaAvatarState.THINKING) sin(spin * 0.0174f) * faceW * 0.04f else 0f
        val eyeW = faceW * 0.14f
        val eyeH = faceH * 0.15f * eyeScaleY
        val eyeY = cy - faceH * 0.02f
        val leftEyeX = cx - faceW * 0.20f + glanceX
        val rightEyeX = cx + faceW * 0.20f + glanceX

        drawOval(
            color = Color(0xFF1F1235),
            topLeft = Offset(leftEyeX - eyeW / 2f, eyeY - eyeH / 2f),
            size = Size(eyeW, eyeH.coerceAtLeast(2f))
        )
        drawOval(
            color = Color(0xFF1F1235),
            topLeft = Offset(rightEyeX - eyeW / 2f, eyeY - eyeH / 2f),
            size = Size(eyeW, eyeH.coerceAtLeast(2f))
        )
        // Eye sparkles
        if (eyeScaleY > 0.5f) {
            drawCircle(Color.White, radius = eyeW * 0.22f, center = Offset(leftEyeX - eyeW * 0.18f, eyeY - eyeH * 0.2f))
            drawCircle(Color.White, radius = eyeW * 0.22f, center = Offset(rightEyeX - eyeW * 0.18f, eyeY - eyeH * 0.2f))
        }

        // Animated mouth (smile when idle, soft 'O' when listening, talking bounce when speaking)
        val mouthY = cy + faceH * 0.23f
        when (avatarState) {
            LaylaAvatarState.SPEAKING -> {
                val openH = faceH * (0.06f + ((sin(talkPhase) + 1f) * 0.05f))
                drawOval(
                    color = Color(0xFFC2415D),
                    topLeft = Offset(cx - faceW * 0.11f, mouthY - openH / 2f),
                    size = Size(faceW * 0.22f, openH)
                )
            }
            LaylaAvatarState.LISTENING -> {
                drawCircle(
                    color = Color(0xFFC2415D),
                    radius = faceW * (0.06f + audioLevel.coerceIn(0f, 1f) * 0.03f),
                    center = Offset(cx, mouthY)
                )
            }
            else -> {
                val smile = Path().apply {
                    moveTo(cx - faceW * 0.13f, mouthY - faceH * 0.02f)
                    quadraticTo(cx, mouthY + faceH * 0.10f, cx + faceW * 0.13f, mouthY - faceH * 0.02f)
                }
                drawPath(smile, color = Color(0xFFC2415D), style = Stroke(width = w * 0.028f))
            }
        }

        // Tiny glowing hair star hairpin
        drawCircle(Color(0xFFFDE68A), radius = w * 0.042f, center = Offset(cx + faceW * 0.34f, cy - faceH * 0.30f))
    }
}
