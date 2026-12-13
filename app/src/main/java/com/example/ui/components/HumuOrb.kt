package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.OrbTealCore
import com.example.ui.theme.OrbTealDeep
import kotlin.math.PI
import kotlin.math.sin

enum class OrbVisualState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

@Composable
fun HumuHeroMicButton(
    state: OrbVisualState,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "hero_mic_transition")
    val ringGlow by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hero_mic_glow"
    )

    val scale by animateFloatAsState(
        targetValue = when (state) {
            OrbVisualState.LISTENING -> 1.06f + rmsLevel * 0.12f
            OrbVisualState.SPEAKING -> 1.04f
            OrbVisualState.THINKING -> 1.02f
            OrbVisualState.IDLE -> 1.0f
        },
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 320f),
        label = "hero_mic_scale"
    )

    val ringColors = when (state) {
        OrbVisualState.LISTENING -> listOf(Color(0xFFFF6B9E), Color(0xFFFFA85C), Color(0xFF47E5FF))
        OrbVisualState.THINKING -> listOf(Color(0xFF47E5FF), Color(0xFF8B6BFF), Color(0xFFFF6B9E))
        OrbVisualState.SPEAKING -> listOf(Color(0xFF00DCA6), Color(0xFF47E5FF), Color(0xFF8B6BFF))
        OrbVisualState.IDLE -> listOf(Color(0xFFFF6BC8), Color(0xFF9C7BFF), Color(0xFF4CE3FF))
    }

    Box(
        modifier = modifier
            .size(106.dp)
            .scale(scale * ringGlow),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .size(94.dp)
                .clip(CircleShape)
                .border(
                    width = 4.dp,
                    brush = Brush.sweepGradient(ringColors),
                    shape = CircleShape
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true),
                    onClick = onClick
                )
                .testTag("tap_to_talk_orb"),
            shape = CircleShape,
            color = Color(0xFF171636),
            tonalElevation = 10.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when (state) {
                        OrbVisualState.LISTENING -> Icons.Rounded.Stop
                        OrbVisualState.THINKING, OrbVisualState.SPEAKING -> Icons.Rounded.GraphicEq
                        OrbVisualState.IDLE -> Icons.Rounded.Mic
                    },
                    contentDescription = "Tap to Talk",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }
        }
    }
}

@Composable
fun HumuWaveformBars(
    active: Boolean,
    rmsLevel: Float,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "waveform_phase"
    )

    Row(
        modifier = modifier.height(22.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val barCount = 23
        for (i in 0 until barCount) {
            val isPeakSlot = (i == 4 || i == 11 || i == 18)
            val wave = if (active) {
                (0.45f + 0.55f * ((sin(phase + i * 0.55f) + 1f) / 2f)) * (0.65f + rmsLevel * 0.6f)
            } else {
                if (isPeakSlot) 0.9f else 0.32f
            }
            val barColor = if (isPeakSlot || active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            }
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((6f + wave * 14f).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(barColor)
            )
        }
    }
}

@Composable
fun HumuPlanetOrb(
    state: OrbVisualState,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "planet_orb")

    val breathe by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "planet_breathe"
    )

    val swirl by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(5500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "planet_swirl"
    )

    val scale by animateFloatAsState(
        targetValue = when (state) {
            OrbVisualState.LISTENING -> 1.03f + rmsLevel * 0.14f
            OrbVisualState.SPEAKING -> 1.04f
            OrbVisualState.THINKING -> 1.01f
            OrbVisualState.IDLE -> 1.0f
        },
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 280f),
        label = "planet_scale"
    )

    val coreLight by animateColorAsState(
        targetValue = when (state) {
            OrbVisualState.LISTENING -> OrbTealCore
            OrbVisualState.SPEAKING -> Color(0xFF47F5B8)
            OrbVisualState.THINKING -> Color(0xFF7B88FF)
            OrbVisualState.IDLE -> Color(0xFF33C7CC)
        },
        label = "planet_core_color"
    )

    val deepRim by animateColorAsState(
        targetValue = when (state) {
            OrbVisualState.LISTENING -> OrbTealDeep
            OrbVisualState.SPEAKING -> Color(0xFF0A5A4F)
            OrbVisualState.THINKING -> Color(0xFF28206B)
            OrbVisualState.IDLE -> Color(0xFF0E495C)
        },
        label = "planet_rim_color"
    )

    Box(
        modifier = modifier
            .size(270.dp)
            .scale(scale * breathe)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false),
                onClick = onClick
            )
            .testTag("cosmic_planet_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val orbRadius = size.minDimension * 0.39f

            // Outer soft cosmic halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreLight.copy(alpha = 0.34f),
                        deepRim.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension * 0.50f
                ),
                radius = size.minDimension * 0.50f,
                center = center
            )

            // Main 3D planet body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreLight.copy(alpha = 0.96f),
                        coreLight.copy(alpha = 0.72f),
                        deepRim.copy(alpha = 0.92f),
                        Color(0xFF0A2438).copy(alpha = 0.95f)
                    ),
                    center = Offset(center.x - orbRadius * 0.15f, center.y - orbRadius * 0.12f),
                    radius = orbRadius * 1.25f
                ),
                radius = orbRadius,
                center = center
            )

            // Internal drifting nebula cloud layer
            val driftX = center.x + kotlin.math.cos(swirl) * (orbRadius * 0.16f)
            val driftY = center.y + sin(swirl) * (orbRadius * 0.12f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.30f),
                        coreLight.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(driftX, driftY),
                    radius = orbRadius * 0.65f
                ),
                radius = orbRadius * 0.65f,
                center = Offset(driftX, driftY)
            )

            // Top-left bright specular highlight (matching the 3D planet sheen)
            val specCenter = Offset(center.x - orbRadius * 0.36f, center.y - orbRadius * 0.32f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        Color.White.copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    center = specCenter,
                    radius = orbRadius * 0.38f
                ),
                radius = orbRadius * 0.38f,
                center = specCenter
            )
        }
    }
}
