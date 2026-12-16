package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.accessibility.HumuAccessibilityBridge
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.data.prefs.ThemeMode
import com.example.ui.components.HumuHeroMicButton
import com.example.ui.components.HumuWaveformBars
import com.example.ui.components.OrbVisualState
import com.example.ui.viewmodel.AiTurnState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    settings: HumuSettings,
    isLiveCallActive: Boolean,
    isListening: Boolean,
    isSpeaking: Boolean,
    activeSpokenText: String,
    partialTranscript: String,
    rmsLevel: Float,
    aiTurnState: AiTurnState,
    voiceError: String?,
    isAccessibilityConnected: Boolean,
    hasPhonePermissions: Boolean,
    isOnline: Boolean,
    onTapOrb: () -> Unit,
    onRequestPhonePermissions: () -> Unit,
    onSendCommand: (String) -> Unit,
    onBossCheckIn: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onCycleLanguage: () -> Unit,
    onOpenChatTab: () -> Unit,
    onOpenHistoryTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    isVoicePaused: Boolean = false,
    onPauseVoice: () -> Unit = {},
    onResumeVoice: () -> Unit = {},
    onStopVoice: () -> Unit = {},
    onRetryLast: () -> Unit = {}
) {
    val context = LocalContext.current
    val useBn = settings.languageMode != LanguageMode.ENGLISH
    var quickInput by remember { mutableStateOf("") }
    var showCheckInPanel by remember { mutableStateOf(false) }

    val orbState = when {
        isListening -> OrbVisualState.LISTENING
        aiTurnState is AiTurnState.Thinking -> OrbVisualState.THINKING
        isSpeaking -> OrbVisualState.SPEAKING
        else -> OrbVisualState.IDLE
    }

    val scrollState = rememberScrollState()
    val bgColor = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(bottom = 104.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Full-Bleed Hero Portrait + Floating Controls + Center Overlapping Mic Orb
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(456.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_humu_hero),
                    contentDescription = "HUMU AI Assistant Portrait",
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(418.dp)
                )

                // Crystal-clear portrait center with gentle top/bottom fade
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(422.dp)
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x66080716),
                                0.16f to Color.Transparent,
                                0.68f to Color.Transparent,
                                0.88f to bgColor.copy(alpha = 0.72f),
                                1.0f to bgColor
                            )
                        )
                )

                // Top-left Menu/Control button & Top-right Settings + Theme buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroTopIconButton(
                        icon = Icons.Rounded.History,
                        description = "Open History",
                        tag = "home_history_button",
                        onClick = onOpenHistoryTab
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroTopIconButton(
                            icon = if (settings.themeMode == ThemeMode.LIGHT) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                            description = "Toggle Theme",
                            tag = "home_theme_toggle",
                            onClick = onToggleTheme
                        )
                        HeroTopIconButton(
                            icon = Icons.Rounded.Settings,
                            description = "Open Settings",
                            tag = "home_settings_button",
                            onClick = onOpenSettingsTab
                        )
                    }
                }

                // Centered Hero Identity in top sky space above portrait
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val titleShadow = Shadow(
                        color = Color(0xCC060512),
                        offset = Offset(0f, 3f),
                        blurRadius = 10f
                    )
                    Text(
                        text = "HUMU AI",
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 2.sp,
                            shadow = titleShadow
                        )
                    )
                    Text(
                        text = "YOUR AI ASSISTANT",
                        style = TextStyle(
                            color = Color(0xFFEAEAFD),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 3.5.sp,
                            shadow = titleShadow
                        )
                    )
                    Text(
                        text = "Boss: ${settings.bossName}",
                        style = TextStyle(
                            color = Color(0xFFC8D2F2),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            shadow = titleShadow
                        )
                    )
                }

                // Overlapping Center Tap-to-Talk Mic Orb
                HumuHeroMicButton(
                    state = orbState,
                    rmsLevel = rmsLevel,
                    onClick = onTapOrb,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = (-4).dp)
                )
            }

            // "Tap to Talk" Label + Equalizer Waveform + Latest Reply
            val statusTitle = when {
                isListening -> if (useBn) "শুনছি বস..." else "Listening..."
                aiTurnState is AiTurnState.Thinking -> if (useBn) "ভাবছি..." else "Thinking..."
                isSpeaking -> if (useBn) "হুমু বলছে..." else "HUMU Speaking"
                isLiveCallActive -> if (useBn) "সরাসরি কথা চলছে..." else "Live Call Active"
                else -> "Tap to Talk"
            }

            Text(
                text = statusTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(8.dp))

            HumuWaveformBars(
                active = isListening || isSpeaking || aiTurnState is AiTurnState.Thinking,
                rmsLevel = rmsLevel
            )

            Spacer(modifier = Modifier.height(6.dp))

            val liveSpeechText = when {
                isListening && partialTranscript.isNotBlank() -> "\"$partialTranscript\""
                isSpeaking && activeSpokenText.isNotBlank() -> activeSpokenText
                else -> ""
            }

            AnimatedVisibility(
                visible = liveSpeechText.isNotBlank(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Text(
                    text = liveSpeechText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.90f),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp)
                )
            }

            if (isSpeaking || isVoicePaused) {
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = { if (isVoicePaused) onResumeVoice() else onPauseVoice() },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isVoicePaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(if (isVoicePaused) (if (useBn) "চালু" else "Resume") else (if (useBn) "পজ" else "Pause")) },
                        modifier = Modifier.testTag("home_tts_pause_btn")
                    )
                    AssistChip(
                        onClick = onStopVoice,
                        leadingIcon = {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(if (useBn) "থামান" else "Stop") },
                        modifier = Modifier.testTag("home_tts_stop_btn")
                    )
                }
            }

            if (!voiceError.isNullOrBlank() || aiTurnState is AiTurnState.Error) {
                val err = voiceError ?: (aiTurnState as? AiTurnState.Error)?.message.orEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (aiTurnState is AiTurnState.Error) {
                        TextButton(
                            onClick = onRetryLast,
                            modifier = Modifier.testTag("home_retry_btn")
                        ) {
                            Text(if (useBn) "আবার" else "Retry")
                        }
                    }
                    TextButton(onClick = onDismissError) { Text("OK") }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Pill Input Bar ("Ask me anything...")
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(44.dp)
                    ) {
                        IconButton(
                            onClick = { showCheckInPanel = !showCheckInPanel },
                            modifier = Modifier.testTag("home_checkin_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = "Boss Check-In",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (quickInput.isEmpty()) {
                            Text(
                                text = if (useBn) "যেকোনো কিছু বলুন বা লিখুন..." else "Ask me anything...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = quickInput,
                            onValueChange = { quickInput = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_quick_input")
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(46.dp)
                    ) {
                        IconButton(
                            onClick = {
                                if (quickInput.isNotBlank()) {
                                    onSendCommand(quickInput)
                                    quickInput = ""
                                } else {
                                    onTapOrb()
                                }
                            },
                            modifier = Modifier.testTag("home_send_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Expandable Boss Rakib Mahmud Check-in Mood Strip
            AnimatedVisibility(
                visible = showCheckInPanel,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (useBn) "রাকিব বস, আজকে কেমন লাগছে?" else "How are you feeling today, ${settings.bossName}?",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "Great" to if (useBn) "ভালো আছি" else "Great",
                                "Busy" to if (useBn) "কাজে ব্যস্ত" else "Busy",
                                "Tired" to if (useBn) "ক্লান্ত" else "Tired",
                                "Low" to if (useBn) "মন খারাপ" else "Low"
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onBossCheckIn(key)
                                        showCheckInPanel = false
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4-Column Quick Action Feature Cards Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeFeatureCard(
                    icon = Icons.AutoMirrored.Rounded.Chat,
                    title = if (useBn) "চ্যাট" else "Chat",
                    subtitle = if (useBn) "যেকোনো প্রশ্ন" else "Ask anything",
                    tag = "card_chat",
                    onClick = onOpenChatTab,
                    modifier = Modifier.weight(1f)
                )
                HomeFeatureCard(
                    icon = Icons.Rounded.Translate,
                    title = if (useBn) "ভাষা" else "Translate",
                    subtitle = settings.languageMode.label.substringBefore(" "),
                    tag = "home_language_toggle",
                    onClick = onCycleLanguage,
                    modifier = Modifier.weight(1f)
                )
                HomeFeatureCard(
                    icon = Icons.Rounded.GraphicEq,
                    title = if (useBn) "ভয়েস" else "Voice",
                    subtitle = if (useBn) "সব কাজ মুখেই" else "Control by voice",
                    tag = "card_voice",
                    onClick = onTapOrb,
                    modifier = Modifier.weight(1f)
                )
                HomeFeatureCard(
                    icon = Icons.Rounded.History,
                    title = if (useBn) "হিস্টোরি" else "History",
                    subtitle = if (useBn) "আগের কথা ও কাজ" else "Chats & actions",
                    tag = "card_history",
                    onClick = onOpenHistoryTab,
                    modifier = Modifier.weight(1f)
                )
            }

            // Compact Accessibility / Phone Permissions / Offline / Live Call Status Row
            if (isLiveCallActive || !isAccessibilityConnected || !hasPhonePermissions || !isOnline) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isLiveCallActive) {
                        AssistChip(
                            onClick = onTapOrb,
                            leadingIcon = {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(if (useBn) "লাইভ কল চলছে • অরব খুলুন" else "Live Call Active • Open Orb")
                            },
                            modifier = Modifier.testTag("home_live_call_chip")
                        )
                    }
                    if (!hasPhonePermissions) {
                        AssistChip(
                            onClick = onRequestPhonePermissions,
                            leadingIcon = {
                                Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(if (useBn) "মাইক ও কনট্যাক্ট অ্যাক্সেস দিন" else "Grant Phone Access")
                            },
                            modifier = Modifier.testTag("phone_permissions_chip")
                        )
                    }
                    if (!isAccessibilityConnected) {
                        AssistChip(
                            onClick = { HumuAccessibilityBridge.openAccessibilitySettings(context) },
                            leadingIcon = {
                                Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(if (useBn) "ব্যাকগ্রাউন্ড ডট ও স্ক্রিন কন্ট্রোল চালু করুন" else "Enable Floating Dot & Screen Control")
                            },
                            modifier = Modifier.testTag("accessibility_status_chip")
                        )
                    }
                    if (!isOnline) {
                        AssistChip(
                            onClick = {},
                            leadingIcon = {
                                Icon(Icons.Rounded.WifiOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(if (useBn) "অফলাইন মোড" else "Offline Mode") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroTopIconButton(
    icon: ImageVector,
    description: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0x66161632),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier.size(46.dp)
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxSize()
                .testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun HomeFeatureCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(114.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
