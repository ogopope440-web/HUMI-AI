package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.accessibility.HumuAccessibilityBridge
import com.example.ai.ApiKeyTestResult
import com.example.ai.ApiModelOption
import com.example.ai.ElevenRemoteVoice
import com.example.data.prefs.BrainEngine
import com.example.data.prefs.FemaleVoicePreset
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.data.prefs.PersonalityMode
import com.example.data.prefs.ResponseStyle
import com.example.data.prefs.ThemeMode
import com.example.voice.VoiceOption

private enum class SettingsDestination {
    HUB,
    CONNECTIONS,
    VOICE_LANGUAGE
}

@Composable
fun SettingsScreen(
    settings: HumuSettings,
    savedChatsCount: Int,
    savedMemoriesCount: Int,
    isAccessibilityConnected: Boolean,
    availableVoices: List<VoiceOption>,
    geminiModels: List<ApiModelOption>,
    groqModels: List<ApiModelOption>,
    elevenLabsModels: List<ApiModelOption>,
    elevenRemoteVoices: List<ElevenRemoteVoice>,
    isRefreshingModels: Boolean,
    testingProvider: String?,
    providerTestResults: Map<String, ApiKeyTestResult>,
    keyTestStatus: String?,
    activeVoiceStatus: String,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetLanguageMode: (LanguageMode) -> Unit,
    onSetBrainEngine: (BrainEngine) -> Unit,
    onSetPersonality: (PersonalityMode) -> Unit,
    onSetResponseStyle: (ResponseStyle) -> Unit,
    onSaveCustomGemini: (String, String) -> Unit,
    onSaveGroq: (String, String) -> Unit,
    onSaveElevenLabs: (String, String, String) -> Unit,
    onRefreshGeminiModels: (String) -> Unit,
    onRefreshGroqModels: (String) -> Unit,
    onRefreshElevenLabsCatalog: (String) -> Unit,
    onSetElevenLabsVoice: (String) -> Unit,
    onSetElevenLabsModel: (String) -> Unit,
    onSetGeminiVoice: (String) -> Unit,
    onSetGeminiVoiceModel: (String) -> Unit,
    onPreviewGeminiVoice: (String) -> Unit,
    onApplyFemalePreset: (FemaleVoicePreset) -> Unit,
    onRefreshDeviceVoices: () -> Unit,
    onPreviewSpecificVoice: (String, Float, Float) -> Unit,
    onTestApiKey: (BrainEngine, String, String) -> Unit,
    onTestElevenLabsKey: (String) -> Unit,
    onClearKeyStatus: () -> Unit,
    onUpdateVoice: (Float, Float, Float, String, Boolean, Boolean) -> Unit,
    onPreviewVoice: () -> Unit,
    onUpdateBossProfile: (String, Boolean) -> Unit,
    onClearChatHistory: () -> Unit,
    onClearMemories: () -> Unit,
    onOpenControlsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var destination by remember { mutableStateOf(SettingsDestination.HUB) }

    var showLookAndFeelDialog by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    when (destination) {
        SettingsDestination.CONNECTIONS -> {
            ConnectionsSubScreen(
                settings = settings,
                geminiModels = geminiModels,
                groqModels = groqModels,
                elevenLabsModels = elevenLabsModels,
                isRefreshingModels = isRefreshingModels,
                testingProvider = testingProvider,
                providerTestResults = providerTestResults,
                keyTestStatus = keyTestStatus,
                onBack = { destination = SettingsDestination.HUB },
                onSetBrainEngine = onSetBrainEngine,
                onSaveCustomGemini = onSaveCustomGemini,
                onSaveGroq = onSaveGroq,
                onSaveElevenLabs = onSaveElevenLabs,
                onRefreshGeminiModels = onRefreshGeminiModels,
                onRefreshGroqModels = onRefreshGroqModels,
                onRefreshElevenLabsCatalog = onRefreshElevenLabsCatalog,
                onTestApiKey = onTestApiKey,
                onTestElevenLabsKey = onTestElevenLabsKey,
                onClearKeyStatus = onClearKeyStatus,
                modifier = modifier
            )
            return
        }
        SettingsDestination.VOICE_LANGUAGE -> {
            VoiceAndLanguageSubScreen(
                settings = settings,
                availableVoices = availableVoices,
                elevenLabsModels = elevenLabsModels,
                elevenRemoteVoices = elevenRemoteVoices,
                isRefreshingModels = isRefreshingModels,
                activeVoiceStatus = activeVoiceStatus,
                onBack = { destination = SettingsDestination.HUB },
                onSetPersonality = onSetPersonality,
                onSetLanguage = onSetLanguageMode,
                onSetResponseStyle = onSetResponseStyle,
                onSetElevenLabsVoice = onSetElevenLabsVoice,
                onSetElevenLabsModel = onSetElevenLabsModel,
                onSetGeminiVoice = onSetGeminiVoice,
                onSetGeminiVoiceModel = onSetGeminiVoiceModel,
                onPreviewGeminiVoice = onPreviewGeminiVoice,
                onApplyFemalePreset = onApplyFemalePreset,
                onRefreshDeviceVoices = onRefreshDeviceVoices,
                onRefreshElevenLabsCatalog = onRefreshElevenLabsCatalog,
                onPreviewSpecificVoice = onPreviewSpecificVoice,
                onUpdateVoice = onUpdateVoice,
                onUpdateBossName = onUpdateBossProfile,
                onPreviewVoice = onPreviewVoice,
                modifier = modifier
            )
            return
        }
        SettingsDestination.HUB -> Unit
    }

    val useBn = settings.languageMode != LanguageMode.ENGLISH
    val connectionsReady = settings.brainEngine == BrainEngine.HUMU_CLOUD ||
        settings.customGeminiApiKey.isNotBlank() ||
        settings.groqApiKey.isNotBlank()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = if (useBn) "HUMU AI সেটিংস" else "HUMU AI Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // Section 1: AI SETTINGS
            item {
                SettingsSectionHeader(
                    title = "AI SETTINGS",
                    rightCaption = "Configure your AI assistant"
                )
            }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsRowItem(
                            icon = Icons.Rounded.Key,
                            title = "Connections",
                            subtitle = "Gemini, Groq and ElevenLabs keys",
                            badgeText = if (connectionsReady) "Ready" else "Setup",
                            badgeColor = if (connectionsReady) Color(0xFF0E4A42) else Color(0xFF4B3715),
                            badgeTextColor = if (connectionsReady) Color(0xFF39E5B6) else Color(0xFFFFC15A),
                            tag = "settings_connections_row",
                            onClick = { destination = SettingsDestination.CONNECTIONS }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.RecordVoiceOver,
                            title = "Voice & language",
                            subtitle = "Female • ${settings.languageMode.label.substringBefore(" ")} • ${String.format("%.2f", settings.ttsRate)}x",
                            tag = "settings_voice_row",
                            onClick = { destination = SettingsDestination.VOICE_LANGUAGE }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.AutoMirrored.Rounded.Chat,
                            title = "Chats & memory",
                            subtitle = "$savedChatsCount chats • $savedMemoriesCount agent memories",
                            tag = "settings_memory_row",
                            onClick = { showMemoryDialog = true }
                        )
                    }
                }
            }

            // Section 2: APP SETTINGS
            item {
                SettingsSectionHeader(
                    title = "APP SETTINGS",
                    rightCaption = "Appearance and behavior"
                )
            }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsRowItem(
                            icon = Icons.Rounded.Palette,
                            title = "Look & feel",
                            subtitle = "${settings.themeMode.labelEn} • Classic cosmic orb",
                            tag = "settings_look_row",
                            onClick = { showLookAndFeelDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.AdminPanelSettings,
                            title = "Phone control",
                            subtitle = "Background voice control, screen reading & scroll",
                            badgeText = if (isAccessibilityConnected) "Active" else "Turn on",
                            badgeColor = if (isAccessibilityConnected) Color(0xFF0E4A42) else Color(0xFF4B3715),
                            badgeTextColor = if (isAccessibilityConnected) Color(0xFF39E5B6) else Color(0xFFFFC15A),
                            tag = "settings_phone_control_row",
                            onClick = {
                                HumuAccessibilityBridge.openAccessibilitySettings(context)
                            }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Favorite,
                            title = "Boss check-ins",
                            subtitle = if (settings.checkInRemindersEnabled) "Active for ${settings.bossName}" else "Reminders paused",
                            tag = "settings_checkin_row",
                            onClick = { showMemoryDialog = true }
                        )
                    }
                }
            }

            // Section 3: ABOUT
            item {
                SettingsSectionHeader(
                    title = "ABOUT",
                    rightCaption = "App information and support"
                )
            }

            item {
                SettingsGroupCard {
                    SettingsRowItem(
                        icon = Icons.Rounded.Info,
                        title = "Privacy & about",
                        subtitle = "HUMU AI • Built for ${settings.bossName}",
                        tag = "settings_about_row",
                        onClick = { showAboutDialog = true }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    // Look & Feel (Dark / Light / System) Dialog
    if (showLookAndFeelDialog) {
        AlertDialog(
            onDismissRequest = { showLookAndFeelDialog = false },
            title = { Text("Look & feel") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetThemeMode(mode)
                                    showLookAndFeelDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.themeMode == mode,
                                onClick = {
                                    onSetThemeMode(mode)
                                    showLookAndFeelDialog = false
                                },
                                modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                            )
                            Text("${mode.labelEn} (${mode.labelBn})", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLookAndFeelDialog = false }) { Text("Done") }
            }
        )
    }

    // Chats, Boss Profile & Memory Dialog
    if (showMemoryDialog) {
        var bossInput by remember { mutableStateOf(settings.bossName) }
        var reminders by remember { mutableStateOf(settings.checkInRemindersEnabled) }

        AlertDialog(
            onDismissRequest = { showMemoryDialog = false },
            title = { Text("Chats & Boss Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = bossInput,
                        onValueChange = { bossInput = it },
                        label = { Text("Boss Name") },
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Periodic Boss check-ins", modifier = Modifier.weight(1f))
                        Switch(checked = reminders, onCheckedChange = { reminders = it })
                    }
                    OutlinedButton(
                        onClick = {
                            onClearChatHistory()
                            showMemoryDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear Saved Chat History ($savedChatsCount)")
                    }
                    OutlinedButton(
                        onClick = {
                            onClearMemories()
                            showMemoryDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear Agent Memories ($savedMemoriesCount)")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateBossProfile(bossInput, reminders)
                    showMemoryDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showMemoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Privacy & About Dialog
    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("HUMU AI") },
            text = {
                Text(
                    "HUMU AI is a voice-first Bengali & English personal AI assistant crafted for ${settings.bossName} (Bangladesh).\n\n" +
                        "All API keys (Gemini, Groq, ElevenLabs), chat logs, and check-ins are stored locally on your device. Accessibility access is used strictly when you command HUMU to scroll, tap, read, or navigate."
                )
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("OK") }
            }
        )
    }
}
