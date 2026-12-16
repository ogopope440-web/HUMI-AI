package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.ai.PendingActionConfirmation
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
    isLiveCallActive: Boolean,
    isMicMuted: Boolean,
    isListening: Boolean,
    isSpeaking: Boolean,
    isAccessibilityConnected: Boolean,
    partialTranscript: String,
    latestReply: String,
    rmsLevel: Float,
    aiTurnState: AiTurnState,
    voiceError: String?,
    onTapOrb: () -> Unit,
    onMuteToggle: () -> Unit,
    onEndSession: () -> Unit,
    onMinimize: () -> Unit,
    onOpenAccessibility: () -> Unit,
    modifier: Modifier = Modifier,
    isVoicePaused: Boolean = false,
    pendingConfirmation: PendingActionConfirmation? = null,
    onPauseVoice: () -> Unit = {},
    onResumeVoice: () -> Unit = {},
    onStopVoice: () -> Unit = {},
    onConfirmAction: () -> Unit = {},
    onCancelAction: () -> Unit = {}
) {
    BackHandler { onMinimize() }

    val useBn = settings.languageMode != LanguageMode.ENGLISH
    val orbState = when {
        isMicMuted -> OrbVisualState.IDLE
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
            // Top Header (HUMU + Live Call Pill + Mic status + Minimize)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "HUMU",
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 2.sp
                    )
                    if (isLiveCallActive) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isMicMuted) Color(0xFF2B2444) else Color(0xFF0E3E37)
                        ) {
                            Text(
                                text = if (isMicMuted) {
                                    if (useBn) "মিউট • আবার বলুন" else "Muted"
                                } else {
                                    if (useBn) "সরাসরি কথা চলছে" else "Live Hands-Free"
                                },
                                color = if (isMicMuted) Color(0xFFFFC15A) else Color(0xFF47F5B8),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (!isMicMuted && (isListening || isLiveCallActive)) OrbEmeraldActive else Color(0xFF202247),
                        modifier = Modifier.size(38.dp)
                    ) {
                        IconButton(
                            onClick = onMuteToggle,
                            modifier = Modifier.testTag("orb_top_mic_btn")
                        ) {
                            Icon(
                                imageVector = if (isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = if (isMicMuted) "Unmute Mic" else "Mute Mic",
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
                    isMicMuted -> if (useBn) "মাইক মিউট আছে" else "Mic is muted"
                    isListening -> if (useBn) "HUMU শুনছে..." else "HUMU is listening..."
                    aiTurnState is AiTurnState.Thinking -> if (useBn) "HUMU ভাবছে..." else "HUMU is thinking..."
                    isSpeaking -> if (useBn) "HUMU বলছে..." else "HUMU is speaking..."
                    isLiveCallActive -> if (useBn) "বলুন বস, শুনছি..." else "Ready, go ahead..."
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
                    !voiceError.isNullOrBlank() -> voiceError
                    isMicMuted -> if (useBn) "কথা বলতে অরব বা মাইকে ট্যাপ করুন।" else "Tap the orb or mic to unmute."
                    isListening && partialTranscript.isNotBlank() -> "\"$partialTranscript\""
                    isSpeaking -> latestReply.ifBlank {
                        if (useBn) "থামাতে অরবে ট্যাপ করুন — কথা শেষেই আবার শুনবে।"
                        else "Tap planet to interrupt — auto-listens when done."
                    }
                    aiTurnState is AiTurnState.Thinking -> if (useBn) "দ্রুত উত্তর তৈরি করছি বস..." else "Responding fast for you, Boss..."
                    isLiveCallActive -> latestReply.ifBlank {
                        if (useBn) "বস ${settings.bossName}, সরাসরি বলুন—আর ট্যাপ করা লাগবে না।"
                        else "Just speak naturally—no need to tap again until you press End."
                    }
                    else -> latestReply.ifBlank {
                        if (useBn) "বস ${settings.bossName}, শুরু করতে অরবে ট্যাপ করুন।"
                        else "Tap the planet to start talking."
                    }
                }

                Text(
                    text = subText,
                    color = if (!voiceError.isNullOrBlank()) Color(0xFFFFB56B) else Color(0xFFB5B8D8),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )

                if (isSpeaking || isVoicePaused) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { if (isVoicePaused) onResumeVoice() else onPauseVoice() },
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF1E224A),
                            modifier = Modifier.testTag("orb_tts_pause_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isVoicePaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isVoicePaused) (if (useBn) "চালু করুন" else "Resume") else (if (useBn) "পজ" else "Pause"),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        Surface(
                            onClick = onStopVoice,
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF33203A),
                            modifier = Modifier.testTag("orb_tts_stop_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = null,
                                    tint = Color(0xFFFF8E8E),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (useBn) "থামান" else "Stop TTS",
                                    color = Color(0xFFFFB4B4),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                if (pendingConfirmation != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF1B1E44),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (useBn) pendingConfirmation.titleBn else pendingConfirmation.titleEn,
                                color = Color(0xFFFFD56B),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (useBn) pendingConfirmation.summaryBn else pendingConfirmation.summaryEn,
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onCancelAction,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("orb_cancel_action_btn")
                                ) {
                                    Text(if (useBn) "বাতিল" else "Cancel", color = Color.White)
                                }
                                Button(
                                    onClick = onConfirmAction,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("orb_confirm_action_btn")
                                ) {
                                    Text(if (useBn) "কনফার্ম" else "Confirm")
                                }
                            }
                        }
                    }
                }

                if (!isAccessibilityConnected) {
                    Surface(
                        onClick = onOpenAccessibility,
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1E224A)
                    ) {
                        Text(
                            text = if (useBn) {
                                "অন্য অ্যাপে গোল ডট ও স্ক্রিন কন্ট্রোল চালু করুন →"
                            } else {
                                "Enable Floating Dot & Screen Control →"
                            },
                            color = Color(0xFF47F5B8),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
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
                    icon = if (isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = if (isMicMuted) "Unmute" else "Mute",
                    containerColor = if (isMicMuted) Color(0xFF3E2B5C) else Color(0xFF1D1E44),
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
