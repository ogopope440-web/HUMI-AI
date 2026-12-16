package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.prefs.FemaleVoicePreset
import com.example.data.prefs.GeminiFemaleVoice
import com.example.data.prefs.GeminiVoiceModel
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.data.prefs.PersonalityMode
import com.example.data.prefs.ResponseStyle
import com.example.voice.VoiceOption

@Composable
fun VoiceAndLanguageSubScreen(
    settings: HumuSettings,
    availableVoices: List<VoiceOption>,
    activeVoiceStatus: String,
    onBack: () -> Unit,
    onSetPersonality: (PersonalityMode) -> Unit,
    onSetLanguage: (LanguageMode) -> Unit,
    onSetResponseStyle: (ResponseStyle) -> Unit,
    onSetGeminiVoice: (String) -> Unit,
    onSetGeminiVoiceModel: (String) -> Unit,
    onSetHumanVoiceInChat: (Boolean) -> Unit,
    onSetHeyHumuEnabled: (Boolean) -> Unit,
    onPreviewGeminiVoice: (String) -> Unit,
    onApplyFemalePreset: (FemaleVoicePreset) -> Unit,
    onRefreshDeviceVoices: () -> Unit,
    onPreviewSpecificVoice: (String, Float, Float) -> Unit,
    onUpdateVoice: (Float, Float, Float, String, Boolean, Boolean) -> Unit,
    onUpdateBossName: (String, Boolean) -> Unit,
    onPreviewVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) { onRefreshDeviceVoices() }

    var showPersonalityDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showBossDialog by remember { mutableStateOf(false) }
    var showFemaleVoicesDialog by remember { mutableStateOf(false) }
    var showVoiceModelDialog by remember { mutableStateOf(false) }
    var showSpeedVolumeDialog by remember { mutableStateOf(false) }

    val usingGeminiVoice = settings.geminiVoiceName.isNotBlank() &&
        settings.geminiVoiceModel != GeminiVoiceModel.GOOGLE_ONLINE.modelId
    val activeDeviceVoiceLabel = if (usingGeminiVoice) {
        GeminiFemaleVoice.entries.firstOrNull { it.voiceId.equals(settings.geminiVoiceName, ignoreCase = true) }?.title
            ?: settings.geminiVoiceName
    } else {
        availableVoices.firstOrNull { it.name == settings.selectedVoiceName }?.displayLabel
            ?: "Google Online Female"
    }
    val activeVoiceModelLabel = GeminiVoiceModel.entries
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("voice_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        text = "Voice & language",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsRowItem(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Assistant name",
                            subtitle = "HUMU AI (Boss: ${settings.bossName})",
                            onClick = { showBossDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Mood,
                            title = "Personality",
                            subtitle = settings.personalityMode.label,
                            onClick = { showPersonalityDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Language,
                            title = "Language",
                            subtitle = settings.languageMode.label,
                            onClick = { showLanguageDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Tune,
                            title = "Response style",
                            subtitle = settings.responseStyle.label,
                            onClick = { showStyleDialog = true }
                        )
                    }
                }
            }

            item { SettingsSectionHeader(title = "HOW SHE SOUNDS") }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsRowItem(
                            icon = Icons.Rounded.RecordVoiceOver,
                            title = "Voice",
                            subtitle = activeDeviceVoiceLabel,
                            onClick = {
                                onRefreshDeviceVoices()
                                showFemaleVoicesDialog = true
                            }
                        )
                        SettingsRowDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.GraphicEq,
                            title = "Human-like voice in chat",
                            subtitle = if (settings.humanVoiceInChat) "On - natural voice for replies" else "Off - Google female voice",
                            checked = settings.humanVoiceInChat,
                            onCheckedChange = onSetHumanVoiceInChat
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Live voice model",
                            subtitle = activeVoiceModelLabel,
                            onClick = { showVoiceModelDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Speed,
                            title = "Speech speed",
                            subtitle = "${String.format("%.2fx", settings.ttsRate)} (${(settings.ttsRate * 100).toInt()}%)",
                            onClick = { showSpeedVolumeDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = "Voice volume",
                            subtitle = "${(settings.voiceVolume * 100).toInt()}%",
                            onClick = { showSpeedVolumeDialog = true }
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onPreviewVoice,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Test Clear Female Voice")
                    }
                    if (activeVoiceStatus.isNotBlank()) {
                        Text(
                            text = activeVoiceStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }

            item { SettingsSectionHeader(title = "LISTENING") }

            item {
                SettingsGroupCard {
                    Column {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Hearing,
                            title = "Listen when the app opens",
                            subtitle = "Starts listening as soon as you open HUMU AI",
                            checked = settings.autoListenOnOpen,
                            onCheckedChange = { enabled ->
                                onUpdateVoice(
                                    settings.ttsPitch,
                                    settings.ttsRate,
                                    settings.voiceVolume,
                                    settings.selectedVoiceName,
                                    settings.autoSpeakReplies,
                                    enabled
                                )
                            }
                        )
                        SettingsRowDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Mic,
                            title = "Hey HUMU",
                            subtitle = "Wakes up when you say it, even when the app is closed",
                            checked = settings.heyHumuEnabled,
                            onCheckedChange = onSetHeyHumuEnabled
                        )
                    }
                }
            }
        }
    }

    if (showBossDialog) {
        var bossInput by remember { mutableStateOf(settings.bossName) }
        AlertDialog(
            onDismissRequest = { showBossDialog = false },
            title = { Text("HUMU AI • Boss Profile") },
            text = {
                OutlinedTextField(
                    value = bossInput,
                    onValueChange = { bossInput = it },
                    label = { Text("Boss Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateBossName(bossInput, settings.checkInRemindersEnabled)
                    showBossDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showBossDialog = false }) { Text("Cancel") } }
        )
    }

    if (showPersonalityDialog) {
        PersonalityPickerDialog(settings.personalityMode, onSetPersonality) { showPersonalityDialog = false }
    }
    if (showLanguageDialog) {
        LanguagePickerDialog(settings.languageMode, onSetLanguage) { showLanguageDialog = false }
    }
    if (showStyleDialog) {
        ResponseStylePickerDialog(settings.responseStyle, onSetResponseStyle) { showStyleDialog = false }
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
        LiveVoiceModelDialog(settings, onSetGeminiVoice, onSetGeminiVoiceModel) { showVoiceModelDialog = false }
    }
    if (showSpeedVolumeDialog) {
        VoiceTuningDialog(
            settings = settings,
            onApply = { pitch, rate, volume, autoSpeak ->
                onUpdateVoice(pitch, rate, volume, settings.selectedVoiceName, autoSpeak, settings.autoListenOnOpen)
            },
            onDismiss = { showSpeedVolumeDialog = false }
        )
    }
}
