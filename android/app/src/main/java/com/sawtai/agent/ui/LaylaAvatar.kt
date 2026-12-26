package com.sawtai.agent.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sawtai.agent.R
import kotlin.math.sin

enum class LaylaAvatarState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

/**
 * Animated anime girl avatar for Layla ("ليلي" — crescent moon & night aesthetic):
 * - Uses bundled anime illustration (R.drawable.layla_anime_avatar)
 * - Soft breathing bob when idle
 * - Audio-reactive glowing emerald halo when listening
 * - Rotating golden star arc when thinking
 * - Expressive gentle bounce & pink glow when speaking
 */
@Composable
fun LaylaAvatar(
    avatarState: LaylaAvatarState,
    audioLevel: Float = 0f,
    size: Dp = 76.dp,
    showBadge: Boolean = true,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "laylaAnimeAvatar")

    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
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
            animation = tween(2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )

    val ringColor = when (avatarState) {
        LaylaAvatarState.LISTENING -> Color(0xFF10B981)
        LaylaAvatarState.SPEAKING -> Color(0xFFF472B6)
        LaylaAvatarState.THINKING -> Color(0xFFFBBF24)
        LaylaAvatarState.IDLE -> Color(0xFFA78BFA)
    }

    val badgeLabel = when (avatarState) {
        LaylaAvatarState.LISTENING -> "سامعاك"
        LaylaAvatarState.THINKING -> "بفكر"
        LaylaAvatarState.SPEAKING -> "بتكلم"
        LaylaAvatarState.IDLE -> null
    }

    val pulseBoost = when (avatarState) {
        LaylaAvatarState.LISTENING -> 0.04f + audioLevel.coerceIn(0f, 1f) * 0.14f
        LaylaAvatarState.SPEAKING -> 0.04f + ((sin(talkPhase) + 1f) * 0.03f)
        LaylaAvatarState.THINKING -> 0.04f
        LaylaAvatarState.IDLE -> breath * 0.025f
    }

    val imgScale = when (avatarState) {
        LaylaAvatarState.SPEAKING -> 1f + ((sin(talkPhase) + 1f) * 0.025f)
        LaylaAvatarState.LISTENING -> 1f + audioLevel.coerceIn(0f, 1f) * 0.05f
        else -> 1f + breath * 0.02f
    }
    val imgTilt = when (avatarState) {
        LaylaAvatarState.SPEAKING -> sin(talkPhase) * 2.2f
        else -> 0f
    }
    val bobY = (breath - 0.5f) * 4f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clickable(onClick = onClick)
    ) {
        // Outer glowing halo + thinking arc
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f + bobY
            val baseR = this.size.width * 0.43f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ringColor.copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = baseR * (1.22f + pulseBoost)
                ),
                radius = baseR * (1.22f + pulseBoost),
                center = Offset(cx, cy)
            )

            if (avatarState == LaylaAvatarState.THINKING) {
                rotate(spin, Offset(cx, cy)) {
                    drawArc(
                        color = Color(0xFFFDE68A),
                        startAngle = 0f,
                        sweepAngle = 85f,
                        useCenter = false,
                        topLeft = Offset(cx - baseR * 1.12f, cy - baseR * 1.12f),
                        size = Size(baseR * 2.24f, baseR * 2.24f),
                        style = Stroke(width = this.size.width * 0.042f, cap = StrokeCap.Round)
                    )
                }
            }
        }

        // Anime character portrait with smooth breathing, bounce, and neon border
        Image(
            painter = painterResource(id = R.drawable.layla_anime_avatar),
            contentDescription = "ليلي",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size * 0.84f)
                .graphicsLayer {
                    translationY = bobY
                    scaleX = imgScale
                    scaleY = imgScale
                    rotationZ = imgTilt
                }
                .shadow(8.dp, CircleShape)
                .clip(CircleShape)
                .border(2.5.dp, ringColor, CircleShape)
        )

        // Compact floating state badge
        if (showBadge && badgeLabel != null) {
            Text(
                text = badgeLabel,
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 2.dp)
                    .background(ringColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
    }
}
