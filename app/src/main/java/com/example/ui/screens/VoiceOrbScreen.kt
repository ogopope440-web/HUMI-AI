package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.ui.components.HumuPlanetOrb
import com.example.ui.components.OrbVisualState
import com.example.ui.theme.OrbEmeraldActive
import com.example.ui.viewmodel.AiTurnState
import kotlin.random.Random

@Composable
fun VoiceOrbScreen(
    settings: HumuSettings,
    isListening: Boolean,
    isSpeaking: Boolean,
    partialTranscript: String,
    latestReply: String,
    rmsLevel: Float,
    aiTurnState: AiTurnState,
    onTapOrb: () -> Unit,
    onMuteToggle: () -> Unit,
    onEndSession: () -> Unit,
    onMinimize: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onMinimize() }

    val useBn = settings.languageMode != LanguageMode.ENGLISH
    val orbState = when {
        isListening -> OrbVisualState.LISTENING
        aiTurnState is AiTurnState.Thinking -> OrbVisualState.THINKING
        isSpeaking -> OrbVisualState.SPEAKING
        else -> OrbVisualState.IDLE
    }

    val stars = remember {
        val rng = Random(4409)
        List(58) {
            Triple(rng.nextFloat(), rng.nextFloat(), 0.8f + rng.nextFloat() * 1.8f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A0920),
                        Color(0xFF0E0D2B),
                        Color(0xFF070714)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        // Subtle starfield backdrop
        Canvas(modifier = Modifier.fillMaxSize()) {
            stars.forEachIndexed { idx, (fx, fy, rad) ->
                val alpha = if (idx % 4 == 0) 0.55f else 0.26f
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = rad.dp.toPx(),
                    center = Offset(fx * size.width, fy * size.height)
                )
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Header (HUMU + active mic indicator + minimize chevron)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HUMU",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.sp
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isListening) OrbEmeraldActive else Color(0xFF202247),
                        modifier = Modifier.size(38.dp)
                    ) {
                        IconButton(
                            onClick = onMuteToggle,
                            modifier = Modifier.testTag("orb_top_mic_btn")
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                contentDescription = "Toggle Mic",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF1D1E42),
                        modifier = Modifier.size(42.dp)
                    ) {
                        IconButton(
                            onClick = onMinimize,
                            modifier = Modifier.testTag("orb_top_minimize_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Minimize",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            // Center 3D Glowing Planet Orb + Live Status
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                HumuPlanetOrb(
                    state = orbState,
                    rmsLevel = rmsLevel,
                    onClick = onTapOrb
                )

                val headline = when {
                    isListening -> if (useBn) "HUMU শুনছে..." else "HUMU is listening..."
                    aiTurnState is AiTurnState.Thinking -> if (useBn) "HUMU ভাবছে..." else "HUMU is thinking..."
                    isSpeaking -> if (useBn) "HUMU বলছে..." else "HUMU is speaking..."
                    else -> if (useBn) "কথা বলতে ট্যাপ করুন" else "Tap the orb to talk"
                }

                Text(
                    text = headline,
                    color = Color.White,
                    fontSize = 28.sp,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )

                val subText = when {
                    isListening && partialTranscript.isNotBlank() -> "\"$partialTranscript\""
                    isSpeaking || aiTurnState is AiTurnState.Idle -> latestReply.ifBlank {
                        if (useBn) "বস ${settings.bossName}, থামাতে বা নতুন করে বলতে অরবে ট্যাপ করুন।"
                        else "Tap the planet to interrupt or speak."
                    }
                    else -> if (useBn) "বস, একটু অপেক্ষা করুন..." else "Thinking fast for you, Boss..."
                }

                Text(
                    text = subText,
                    color = Color(0xFFB5B8D8),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            // Bottom 3-Button Controls: Mute / End / Minimize
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrbBottomControlButton(
                    icon = if (isListening) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                    label = if (isListening) "Listening" else "Mute",
                    containerColor = Color(0xFF1D1E44),
                    sizeDp = 64,
                    tag = "orb_mute_button",
                    onClick = onMuteToggle
                )
                OrbBottomControlButton(
                    icon = Icons.Rounded.CallEnd,
                    label = "End",
                    containerColor = Color(0xFFF26E6E),
                    sizeDp = 74,
                    tag = "orb_end_button",
                    onClick = onEndSession
                )
                OrbBottomControlButton(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    label = "Minimize",
                    containerColor = Color(0xFF1D1E44),
                    sizeDp = 64,
                    tag = "orb_minimize_button",
                    onClick = onMinimize
                )
            }
        }
    }
}

@Composable
private fun OrbBottomControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    containerColor: Color,
    sizeDp: Int,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            modifier = Modifier.size(sizeDp.dp)
        ) {
            IconButton(
                onClick = onClick,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(tag)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Text(
            text = label,
            color = Color(0xFFD5D7EE),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
