package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import com.example.data.prefs.BrainEngine
import com.example.data.prefs.FemaleVoicePreset
import com.example.data.prefs.GeminiFemaleVoice
import com.example.data.prefs.GeminiVoiceModel
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.data.prefs.PersonalityMode
import com.example.data.prefs.ResponseStyle
import com.example.data.prefs.ThemeMode
import com.example.service.HumuNotificationListenerService
import com.example.voice.VoiceOption

private enum class SettingsDestination {
    HUB,
    CONNECTIONS
}

@Composable
fun SettingsScreen(
    settings: HumuSettings,
    savedChatsCount: Int,
    savedMemoriesCount: Int,
    isAccessibilityConnected: Boolean,
    isNotificationAccessEnabled: Boolean,
    isSystemWriteEnabled: Boolean,
    hasPhonePermissions: Boolean,
    availableVoices: List<VoiceOption>,
    geminiModels: List<ApiModelOption>,
    groqModels: List<ApiModelOption>,
    isRefreshingModels: Boolean,
    testingProvider: String?,
    providerTestResults: Map<String, ApiKeyTestResult>,
    keyTestStatus: String?,
    activeVoiceStatus: String,
    isCheckingVoiceModels: Boolean,
    voiceModelCheckStatus: String?,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetLanguageMode: (LanguageMode) -> Unit,
    onSetBrainEngine: (BrainEngine) -> Unit,
    onSetPersonality: (PersonalityMode) -> Unit,
    onSetResponseStyle: (ResponseStyle) -> Unit,
    onSaveCustomGemini: (String, String) -> Unit,
    onSaveGroq: (String, String) -> Unit,
    onRefreshGeminiModels: (String) -> Unit,
    onRefreshGroqModels: (String) -> Unit,
    onSetGeminiVoice: (String) -> Unit,
    onSetGeminiVoiceModel: (String) -> Unit,
    onSetHumanVoiceInChat: (Boolean) -> Unit,
    onSetAutoListenOnOpen: (Boolean) -> Unit,
    onSetHeyHumuEnabled: (Boolean) -> Unit,
    onCheckLiveAndNaturalVoiceModels: () -> Unit,
    onPreviewGeminiVoice: (String) -> Unit,
    onApplyFemalePreset: (FemaleVoicePreset) -> Unit,
    onRefreshDeviceVoices: () -> Unit,
    onPreviewSpecificVoice: (String, Float, Float) -> Unit,
    onTestApiKey: (BrainEngine, String, String) -> Unit,
    onClearKeyStatus: () -> Unit,
    onUpdateVoice: (Float, Float, Float, String, Boolean, Boolean) -> Unit,
    onUpdateBossProfile: (String, Boolean) -> Unit,
    onClearChatHistory: () -> Unit,
    onClearMemories: () -> Unit,
    onRequestPhonePermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var destination by remember { mutableStateOf(SettingsDestination.HUB) }

    var showLookAndFeelDialog by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showPersonalityDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showFemaleVoicesDialog by remember { mutableStateOf(false) }
    var showVoiceModelDialog by remember { mutableStateOf(false) }
    var showSpeedVolumeDialog by remember { mutableStateOf(false) }
    var showBrainModelDialog by remember { mutableStateOf(false) }

    if (destination == SettingsDestination.CONNECTIONS) {
        ConnectionsSubScreen(
            settings = settings,
            geminiModels = geminiModels,
            groqModels = groqModels,
            isRefreshingModels = isRefreshingModels,
            testingProvider = testingProvider,
            providerTestResults = providerTestResults,
            keyTestStatus = keyTestStatus,
            onBack = { destination = SettingsDestination.HUB },
            onSetBrainEngine = onSetBrainEngine,
            onSaveCustomGemini = onSaveCustomGemini,
            onSaveGroq = onSaveGroq,
            onRefreshGeminiModels = onRefreshGeminiModels,
            onRefreshGroqModels = onRefreshGroqModels,
            onTestApiKey = onTestApiKey,
            onClearKeyStatus = onClearKeyStatus,
            modifier = modifier
        )
        return
    }

    val useBn = settings.languageMode != LanguageMode.ENGLISH
    val connectionsReady = settings.brainEngine == BrainEngine.AUTO_HYBRID ||
        settings.brainEngine == BrainEngine.HUMU_CLOUD ||
        settings.customGeminiApiKey.isNotBlank() ||
        settings.groqApiKey.isNotBlank()

    val usingStudioFemale = settings.geminiVoiceName.isNotBlank() &&
        settings.geminiVoiceModel != GeminiVoiceModel.GOOGLE_ONLINE.modelId
    val activeVoiceLabel = if (usingStudioFemale) {
        GeminiFemaleVoice.entries.firstOrNull { it.voiceId.equals(settings.geminiVoiceName, ignoreCase = true) }?.title
            ?: settings.geminiVoiceName
    } else {
        availableVoices.firstOrNull { it.name == settings.selectedVoiceName }?.displayLabel
            ?: "Google Online Female"
    }
    val activeLiveModelLabel = GeminiVoiceModel.entries
        .firstOrNull { it.modelId == settings.geminiVoiceModel }?.title
        ?: GeminiVoiceModel.GEMINI_AUTO.title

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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (useBn) "Settings" else "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "HUMU AI • Built for ${settings.bossName}, Bangladesh",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. AI SETTINGS
            item {
                SettingsSectionHeader(
                    title = "AI SETTINGS",
                    rightCaption = "Keys, personality & memory"
                )
            }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsRowItem(
                            icon = Icons.Rounded.Key,
                            title = "Connections",
                            subtitle = "Gemini & Groq hybrid brain keys",
                            badgeText = if (connectionsReady) "Ready" else "Setup",
                            badgeColor = if (connectionsReady) Color(0xFF0E4A42) else Color(0xFF4B3715),
                            badgeTextColor = if (connectionsReady) Color(0xFF39E5B6) else Color(0xFFFFC15A),
                            tag = "settings_connections_row",
                            onClick = { destination = SettingsDestination.CONNECTIONS }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Mood,
                            title = "Personality",
                            subtitle = settings.personalityMode.label,
                            tag = "settings_personality_row",
                            onClick = { showPersonalityDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Language,
                            title = "Language",
                            subtitle = settings.languageMode.label,
                            tag = "settings_language_row",
                            onClick = { showLanguageDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Tune,
                            title = "Response style",
                            subtitle = settings.responseStyle.label,
                            tag = "settings_style_row",
                            onClick = { showStyleDialog = true }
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

            // 2. HOW SHE SOUNDS (Female-only, Human-like voice in chat ON by default)
            item {
                SettingsSectionHeader(
                    title = "HOW SHE SOUNDS",
                    rightCaption = "Pure female voice"
                )
            }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsRowItem(
                            icon = Icons.Rounded.RecordVoiceOver,
                            title = "Voice",
                            subtitle = activeVoiceLabel,
                            tag = "voice_female_list_row",
                            onClick = {
                                onRefreshDeviceVoices()
                                showFemaleVoicesDialog = true
                            }
                        )
                        SettingsRowDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = "Human-like voice in chat",
                            subtitle = if (settings.humanVoiceInChat) {
                                "On - natural voice for replies"
                            } else {
                                "Off - Google female voice for replies"
                            },
                            checked = settings.humanVoiceInChat,
                            tag = "human_voice_switch",
                            onCheckedChange = onSetHumanVoiceInChat
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Live voice model",
                            subtitle = activeLiveModelLabel,
                            tag = "voice_model_row",
                            onClick = { showVoiceModelDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Speed,
                            title = "Speech speed",
                            subtitle = "${String.format("%.2fx", settings.ttsRate)} (${(settings.ttsRate * 100).toInt()}%)",
                            tag = "speech_speed_row",
                            onClick = { showSpeedVolumeDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = "Voice volume",
                            subtitle = "${(settings.voiceVolume * 100).toInt()}%",
                            tag = "voice_volume_row",
                            onClick = { showSpeedVolumeDialog = true }
                        )
                    }
                }
            }

            if (activeVoiceStatus.isNotBlank()) {
                item {
                    Text(
                        text = activeVoiceStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }

            // 3. LISTENING
            item {
                SettingsSectionHeader(title = "LISTENING")
            }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Hearing,
                            title = "Listen when the app opens",
                            subtitle = "Starts listening as soon as you open HUMU AI",
                            checked = settings.autoListenOnOpen,
                            tag = "auto_listen_switch",
                            onCheckedChange = onSetAutoListenOnOpen
                        )
                        SettingsRowDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Mic,
                            title = "Hey HUMU",
                            subtitle = "Wakes up when you say it, even when the app is closed",
                            checked = settings.heyHumuEnabled,
                            tag = "hey_humu_switch",
                            onCheckedChange = { wantOn ->
                                if (wantOn && !hasPhonePermissions) {
                                    onRequestPhonePermissions()
                                }
                                onSetHeyHumuEnabled(wantOn)
                            }
                        )
                    }
                }
            }

            // 4. PHONE CONTROL (Exact 4 items matching Arifa design)
            item {
                SettingsSectionHeader(title = "PHONE CONTROL")
            }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsRowItem(
                            icon = Icons.Rounded.TouchApp,
                            title = "Screen control",
                            subtitle = if (isAccessibilityConnected) {
                                "On"
                            } else {
                                "Off - tap to turn on in Accessibility"
                            },
                            tag = "phone_control_screen_row",
                            onClick = { HumuAccessibilityBridge.openAccessibilitySettings(context) }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Notifications,
                            title = "Notification access (Phone monitor)",
                            subtitle = if (isNotificationAccessEnabled) {
                                "On"
                            } else {
                                "Off - tap to allow monitoring when busy"
                            },
                            tag = "phone_control_notification_row",
                            onClick = { HumuNotificationListenerService.openSettings(context) }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Tune,
                            title = "System settings access",
                            subtitle = if (isSystemWriteEnabled) "On" else "Off - tap to allow",
                            tag = "phone_control_system_row",
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(intent) }
                            }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Person,
                            title = "Contacts & Phone access",
                            subtitle = if (hasPhonePermissions) "On" else "Off - tap to allow",
                            tag = "phone_control_contacts_row",
                            onClick = onRequestPhonePermissions
                        )
                    }
                }
            }

            // 5. APP SETTINGS
            item {
                SettingsSectionHeader(
                    title = "APP SETTINGS",
                    rightCaption = "Appearance and care"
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
                            icon = Icons.Rounded.Favorite,
                            title = "Boss check-ins",
                            subtitle = if (settings.checkInRemindersEnabled) "Active for ${settings.bossName}" else "Reminders paused",
                            tag = "settings_checkin_row",
                            onClick = { showMemoryDialog = true }
                        )
                    }
                }
            }

            // 6. ADVANCED
            item {
                SettingsSectionHeader(title = "ADVANCED")
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsGroupCard {
                        SettingsRowItem(
                            icon = Icons.Rounded.Tune,
                            title = "Brain model",
                            subtitle = settings.brainEngine.shortLabel,
                            tag = "advanced_brain_model_row",
                            onClick = { showBrainModelDialog = true }
                        )
                    }

                    OutlinedButton(
                        onClick = onCheckLiveAndNaturalVoiceModels,
                        enabled = !isCheckingVoiceModels,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("check_live_models_btn")
                    ) {
                        if (isCheckingVoiceModels) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Checking live & natural voice models...")
                        } else {
                            Text(
                                text = "Check live and natural voice models",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (!voiceModelCheckStatus.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = voiceModelCheckStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            }

            // 7. ABOUT
            item {
                SettingsSectionHeader(title = "ABOUT")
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

    if (showPersonalityDialog) {
        PersonalityPickerDialog(
            selected = settings.personalityMode,
            onSelect = onSetPersonality,
            onDismiss = { showPersonalityDialog = false }
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            selected = settings.languageMode,
            onSelect = onSetLanguageMode,
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showStyleDialog) {
        ResponseStylePickerDialog(
            selected = settings.responseStyle,
            onSelect = onSetResponseStyle,
            onDismiss = { showStyleDialog = false }
        )
    }

    if (showFemaleVoicesDialog) {
        FemaleVoicesPickerDialog(
            settings = settings,
            availableVoices = availableVoices,
            onRefreshDeviceVoices = onRefreshDeviceVoices,
            onSetGeminiVoice = onSetGeminiVoice,
            onSetGeminiVoiceModel = onSetGeminiVoiceModel,
            onPreviewGeminiVoice = onPreviewGeminiVoice,
            onApplyFemalePreset = onApplyFemalePreset,
            onUpdateVoice = onUpdateVoice,
            onPreviewSpecificVoice = onPreviewSpecificVoice,
            onDismiss = { showFemaleVoicesDialog = false }
        )
    }

    if (showVoiceModelDialog) {
        LiveVoiceModelDialog(
            settings = settings,
            onSetGeminiVoice = onSetGeminiVoice,
            onSetGeminiVoiceModel = onSetGeminiVoiceModel,
            onDismiss = { showVoiceModelDialog = false }
        )
    }

    if (showSpeedVolumeDialog) {
        VoiceTuningDialog(
            settings = settings,
            onApply = { pitch, rate, volume, autoSpeak ->
                onUpdateVoice(
                    pitch,
                    rate,
                    volume,
                    settings.selectedVoiceName,
                    autoSpeak,
                    settings.autoListenOnOpen
                )
            },
            onDismiss = { showSpeedVolumeDialog = false }
        )
    }

    if (showBrainModelDialog) {
        BrainModelDialog(
            selectedEngine = settings.brainEngine,
            onSelectEngine = onSetBrainEngine,
            onOpenConnections = { destination = SettingsDestination.CONNECTIONS },
            onDismiss = { showBrainModelDialog = false }
        )
    }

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

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("HUMU AI") },
            text = {
                Text(
                    "HUMU AI is a voice-first Bengali & English female personal AI assistant crafted for ${settings.bossName} (Bangladesh).\n\n" +
                        "All API keys (Gemini & Groq), chat logs, and check-ins are stored locally on your device. Accessibility access is used strictly when you command HUMU to scroll, tap, read, or navigate."
                )
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("OK") }
            }
        )
    }
}
