package com.example.ui.screens

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.ApiModelOption
import com.example.ai.ElevenRemoteVoice
import com.example.data.prefs.ElevenLabsVoice
import com.example.data.prefs.FemaleVoicePreset
import com.example.data.prefs.GeminiFemaleVoice
import com.example.data.prefs.GeminiVoiceModel
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.data.prefs.PersonalityMode
import com.example.data.prefs.ResponseStyle
import com.example.voice.VoiceOption
import kotlin.math.abs

@Composable
fun VoiceAndLanguageSubScreen(
    settings: HumuSettings,
    availableVoices: List<VoiceOption>,
    elevenLabsModels: List<ApiModelOption>,
    elevenRemoteVoices: List<ElevenRemoteVoice>,
    isRefreshingModels: Boolean,
    activeVoiceStatus: String,
    onBack: () -> Unit,
    onSetPersonality: (PersonalityMode) -> Unit,
    onSetLanguage: (LanguageMode) -> Unit,
    onSetResponseStyle: (ResponseStyle) -> Unit,
    onSetElevenLabsVoice: (String) -> Unit,
    onSetElevenLabsModel: (String) -> Unit,
    onSetGeminiVoice: (String) -> Unit,
    onSetGeminiVoiceModel: (String) -> Unit,
    onPreviewGeminiVoice: (String) -> Unit,
    onApplyFemalePreset: (FemaleVoicePreset) -> Unit,
    onRefreshDeviceVoices: () -> Unit,
    onRefreshElevenLabsCatalog: (String) -> Unit,
    onPreviewSpecificVoice: (String, Float, Float) -> Unit,
    onUpdateVoice: (Float, Float, Float, String, Boolean, Boolean) -> Unit,
    onUpdateBossName: (String, Boolean) -> Unit,
    onPreviewVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        onRefreshDeviceVoices()
    }

    var showPersonalityDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showBossDialog by remember { mutableStateOf(false) }
    var showFemaleVoicesDialog by remember { mutableStateOf(false) }
    var showVoiceModelDialog by remember { mutableStateOf(false) }
    var showElevenVoiceDialog by remember { mutableStateOf(false) }
    var showSpeedVolumeDialog by remember { mutableStateOf(false) }

    val activePreset = FemaleVoicePreset.entries.firstOrNull {
        abs(it.pitch - settings.ttsPitch) < 0.03f && abs(it.rate - settings.ttsRate) < 0.04f
    }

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
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("voice_back_btn")
                    ) {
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

            item {
                SettingsSectionHeader(title = "HOW SHE SOUNDS")
            }

            item {
                val usingElevenLabs = settings.elevenLabsApiKey.isNotBlank() && settings.elevenLabsVoiceId.isNotBlank()
                val usingGeminiVoice = !usingElevenLabs &&
                    settings.geminiVoiceName.isNotBlank() &&
                    settings.geminiVoiceModel != GeminiVoiceModel.GOOGLE_ONLINE.modelId
                val activeGeminiVoice = GeminiFemaleVoice.entries
                    .firstOrNull { it.voiceId.equals(settings.geminiVoiceName, ignoreCase = true) }
                val activeGeminiModelObj = GeminiVoiceModel.entries
                    .firstOrNull { it.modelId == settings.geminiVoiceModel }
                val activeDeviceVoiceLabel = when {
                    usingElevenLabs -> "ElevenLabs • ${elevenRemoteVoices.firstOrNull { it.voiceId == settings.elevenLabsVoiceId }?.name ?: ElevenLabsVoice.entries.firstOrNull { it.voiceId == settings.elevenLabsVoiceId }?.displayName ?: "Female"}"
                    usingGeminiVoice -> activeGeminiVoice?.title ?: settings.geminiVoiceName
                    else -> availableVoices.firstOrNull { it.name == settings.selectedVoiceName }?.displayLabel
                        ?: (activePreset?.title ?: "Google Online Female (${settings.languageMode.label})")
                }
                val activeVoiceModelLabel = when {
                    usingElevenLabs -> "ElevenLabs • ${settings.elevenLabsModel}"
                    usingGeminiVoice -> activeGeminiModelObj?.title ?: settings.geminiVoiceModel
                    else -> "Google Online Female (${availableVoices.size} voices)"
                }
                val activeElevenLabel = elevenRemoteVoices
                    .firstOrNull { it.voiceId == settings.elevenLabsVoiceId }
                    ?.let { "${it.name} (${settings.elevenLabsModel})" }
                    ?: ElevenLabsVoice.entries
                        .firstOrNull { it.voiceId == settings.elevenLabsVoiceId }
                        ?.displayName
                    ?: ElevenLabsVoice.OFF.displayName

                SettingsGroupCard {
                    Column {
                        SettingsRowItem(
                            icon = Icons.Rounded.RecordVoiceOver,
                            title = "Voice",
                            subtitle = activeDeviceVoiceLabel,
                            tag = "voice_female_list_row",
                            onClick = {
                                onRefreshDeviceVoices()
                                showFemaleVoicesDialog = true
                            }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.AutoAwesome,
                            title = "Voice model",
                            subtitle = activeVoiceModelLabel,
                            tag = "voice_model_row",
                            onClick = { showVoiceModelDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.RecordVoiceOver,
                            title = "ElevenLabs voice",
                            subtitle = if (settings.elevenLabsApiKey.isBlank()) "Tap to browse (${ElevenLabsVoice.entries.size - 1} female voices)" else activeElevenLabel,
                            tag = "voice_elevenlabs_row",
                            onClick = { showElevenVoiceDialog = true }
                        )
                        SettingsRowDivider()
                        SettingsRowItem(
                            icon = Icons.Rounded.Speed,
                            title = "Speech speed",
                            subtitle = "${(settings.ttsRate * 100).toInt()}% (${String.format("%.2f", settings.ttsRate)}x)",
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
                            .testTag("preview_voice_btn")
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

            item {
                SettingsSectionHeader(title = "LISTENING")
            }

            item {
                SettingsGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SettingsIconBadge(icon = Icons.Rounded.RecordVoiceOver)
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Listen when the app opens",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Starts listening as soon as you open HUMU AI",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Switch(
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
                            },
                            modifier = Modifier.testTag("auto_listen_switch")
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
            dismissButton = {
                TextButton(onClick = { showBossDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showPersonalityDialog) {
        AlertDialog(
            onDismissRequest = { showPersonalityDialog = false },
            title = { Text("Personality") },
            text = {
                Column {
                    PersonalityMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetPersonality(mode)
                                    showPersonalityDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = settings.personalityMode == mode, onClick = {
                                onSetPersonality(mode)
                                showPersonalityDialog = false
                            })
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPersonalityDialog = false }) { Text("Close") }
            }
        )
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text("Language") },
            text = {
                Column {
                    LanguageMode.entries.forEach { lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetLanguage(lang)
                                    showLanguageDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = settings.languageMode == lang, onClick = {
                                onSetLanguage(lang)
                                showLanguageDialog = false
                            })
                            Text(lang.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) { Text("Close") }
            }
        )
    }

    if (showStyleDialog) {
        AlertDialog(
            onDismissRequest = { showStyleDialog = false },
            title = { Text("Response style") },
            text = {
                Column {
                    ResponseStyle.entries.forEach { style ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetResponseStyle(style)
                                    showStyleDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = settings.responseStyle == style, onClick = {
                                onSetResponseStyle(style)
                                showStyleDialog = false
                            })
                            Text(style.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStyleDialog = false }) { Text("Close") }
            }
        )
    }

    // Complete Female Voice Styles + Installed Device Female Voices List
    if (showFemaleVoicesDialog) {
        val femaleVoices = remember(availableVoices) {
            availableVoices.filter { it.isFemaleLikely }
        }
        val otherVoices = remember(availableVoices) {
            availableVoices.filter { !it.isFemaleLikely }
        }

        AlertDialog(
            onDismissRequest = { showFemaleVoicesDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Female Voices", modifier = Modifier.weight(1f))
                    IconButton(onClick = onRefreshDeviceVoices) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh voices")
                    }
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 390.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item {
                        Text(
                            text = "GEMINI STUDIO FEMALE VOICES (ONLINE)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    items(GeminiFemaleVoice.entries.filter { it != GeminiFemaleVoice.OFF }, key = { "gemini_${it.name}" }) { gv ->
                        val isSelected = settings.geminiVoiceName.equals(gv.voiceId, ignoreCase = true) &&
                            settings.geminiVoiceModel != GeminiVoiceModel.GOOGLE_ONLINE.modelId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetElevenLabsVoice("")
                                    if (settings.geminiVoiceModel == GeminiVoiceModel.GOOGLE_ONLINE.modelId) {
                                        onSetGeminiVoiceModel(GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId)
                                    }
                                    onSetGeminiVoice(gv.voiceId)
                                    onPreviewGeminiVoice(gv.voiceId)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    onSetElevenLabsVoice("")
                                    if (settings.geminiVoiceModel == GeminiVoiceModel.GOOGLE_ONLINE.modelId) {
                                        onSetGeminiVoiceModel(GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId)
                                    }
                                    onSetGeminiVoice(gv.voiceId)
                                    onPreviewGeminiVoice(gv.voiceId)
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(gv.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    gv.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onPreviewGeminiVoice(gv.voiceId) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview ${gv.title}")
                            }
                        }
                    }

                    item {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text(
                            text = "FEMALE VOICE TONE & SPEED",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    items(FemaleVoicePreset.entries, key = { it.name }) { preset ->
                        val isSelected = activePreset == preset
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onApplyFemalePreset(preset) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { onApplyFemalePreset(preset) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(preset.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    preset.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onPreviewSpecificVoice(settings.selectedVoiceName, preset.pitch, preset.rate) }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview ${preset.title}")
                            }
                        }
                    }

                    item {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text(
                            text = "GOOGLE ONLINE FEMALE VOICES (${availableVoices.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    item {
                        val isGoogleAutoSelected = (settings.geminiVoiceName.isBlank() ||
                            settings.geminiVoiceModel == GeminiVoiceModel.GOOGLE_ONLINE.modelId) &&
                            settings.selectedVoiceName.isBlank()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetElevenLabsVoice("")
                                    onSetGeminiVoice("")
                                    onSetGeminiVoiceModel(GeminiVoiceModel.GOOGLE_ONLINE.modelId)
                                    onUpdateVoice(
                                        settings.ttsPitch,
                                        settings.ttsRate,
                                        settings.voiceVolume,
                                        "",
                                        settings.autoSpeakReplies,
                                        settings.autoListenOnOpen
                                    )
                                    onPreviewSpecificVoice("", settings.ttsPitch, settings.ttsRate)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isGoogleAutoSelected,
                                onClick = {
                                    onSetElevenLabsVoice("")
                                    onSetGeminiVoice("")
                                    onSetGeminiVoiceModel(GeminiVoiceModel.GOOGLE_ONLINE.modelId)
                                    onUpdateVoice(
                                        settings.ttsPitch,
                                        settings.ttsRate,
                                        settings.voiceVolume,
                                        "",
                                        settings.autoSpeakReplies,
                                        settings.autoListenOnOpen
                                    )
                                    onPreviewSpecificVoice("", settings.ttsPitch, settings.ttsRate)
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto Best Google Online Female", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Automatically picks online Bengali/English Google neural female voice",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    items(femaleVoices + otherVoices, key = { it.name }) { voice ->
                        val isThisGoogleSelected = (settings.geminiVoiceName.isBlank() ||
                            settings.geminiVoiceModel == GeminiVoiceModel.GOOGLE_ONLINE.modelId) &&
                            settings.selectedVoiceName == voice.name
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetElevenLabsVoice("")
                                    onSetGeminiVoice("")
                                    onSetGeminiVoiceModel(GeminiVoiceModel.GOOGLE_ONLINE.modelId)
                                    onUpdateVoice(
                                        settings.ttsPitch,
                                        settings.ttsRate,
                                        settings.voiceVolume,
                                        voice.name,
                                        settings.autoSpeakReplies,
                                        settings.autoListenOnOpen
                                    )
                                    onPreviewSpecificVoice(voice.name, settings.ttsPitch, settings.ttsRate)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isThisGoogleSelected,
                                onClick = {
                                    onSetElevenLabsVoice("")
                                    onSetGeminiVoice("")
                                    onSetGeminiVoiceModel(GeminiVoiceModel.GOOGLE_ONLINE.modelId)
                                    onUpdateVoice(
                                        settings.ttsPitch,
                                        settings.ttsRate,
                                        settings.voiceVolume,
                                        voice.name,
                                        settings.autoSpeakReplies,
                                        settings.autoListenOnOpen
                                    )
                                    onPreviewSpecificVoice(voice.name, settings.ttsPitch, settings.ttsRate)
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = voice.displayLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = voice.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onPreviewSpecificVoice(voice.name, settings.ttsPitch, settings.ttsRate) }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview ${voice.displayLabel}")
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download More Google Voices")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFemaleVoicesDialog = false }) { Text("Done") }
            }
        )
    }

    // Voice Model Selector (Gemini TTS Models + Google Online Female + ElevenLabs Models)
    if (showVoiceModelDialog) {
        val usingElevenLabs = settings.elevenLabsApiKey.isNotBlank() && settings.elevenLabsVoiceId.isNotBlank()
        AlertDialog(
            onDismissRequest = { showVoiceModelDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Voice Model", modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { onRefreshElevenLabsCatalog(settings.elevenLabsApiKey) },
                        enabled = !isRefreshingModels
                    ) {
                        if (isRefreshingModels) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Update")
                        }
                    }
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 390.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item {
                        Text(
                            text = "GEMINI & GOOGLE NATURAL FEMALE MODELS",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    items(GeminiVoiceModel.entries, key = { it.modelId }) { vm ->
                        val isSelected = !usingElevenLabs && settings.geminiVoiceModel == vm.modelId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetElevenLabsVoice("")
                                    onSetGeminiVoiceModel(vm.modelId)
                                    if (vm != GeminiVoiceModel.GOOGLE_ONLINE && settings.geminiVoiceName.isBlank()) {
                                        onSetGeminiVoice(GeminiFemaleVoice.ZEPHYR.voiceId)
                                    }
                                    showVoiceModelDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    onSetElevenLabsVoice("")
                                    onSetGeminiVoiceModel(vm.modelId)
                                    if (vm != GeminiVoiceModel.GOOGLE_ONLINE && settings.geminiVoiceName.isBlank()) {
                                        onSetGeminiVoice(GeminiFemaleVoice.ZEPHYR.voiceId)
                                    }
                                    showVoiceModelDialog = false
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(vm.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                    if (vm == GeminiVoiceModel.GEMINI_3_1_FLASH_TTS) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                "Best",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    vm.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    item {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Text(
                            text = "ELEVENLABS VOICE MODELS",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    items(elevenLabsModels, key = { it.id }) { model ->
                        val selected = usingElevenLabs && settings.elevenLabsModel == model.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetElevenLabsModel(model.id)
                                    if (settings.elevenLabsVoiceId.isBlank()) {
                                        onSetElevenLabsVoice(ElevenLabsVoice.RACHEL.voiceId)
                                    }
                                    showVoiceModelDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    onSetElevenLabsModel(model.id)
                                    if (settings.elevenLabsVoiceId.isBlank()) {
                                        onSetElevenLabsVoice(ElevenLabsVoice.RACHEL.voiceId)
                                    }
                                    showVoiceModelDialog = false
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(model.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                    if (model.isRecommended) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                "Latest",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(model.id, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                if (model.subtitle.isNotBlank()) {
                                    Text(model.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVoiceModelDialog = false }) { Text("Close") }
            }
        )
    }

    if (showElevenVoiceDialog) {
        val mergedVoices = remember(elevenRemoteVoices) {
            val builtIn = ElevenLabsVoice.entries.map { it.voiceId to it.displayName }
            val extra = elevenRemoteVoices
                .filter { rv -> builtIn.none { it.first == rv.voiceId } }
                .map { rv -> rv.voiceId to "${rv.name}${if (rv.accent.isNotBlank()) " • ${rv.accent}" else ""}" }
            builtIn + extra
        }
        AlertDialog(
            onDismissRequest = { showElevenVoiceDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ElevenLabs Female Voices", modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = { onRefreshElevenLabsCatalog(settings.elevenLabsApiKey) },
                        enabled = !isRefreshingModels
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh ElevenLabs voices")
                    }
                }
            },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                    items(mergedVoices, key = { "${it.first}_${it.second}" }) { (id, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetElevenLabsVoice(id)
                                    showElevenVoiceDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.elevenLabsVoiceId == id,
                                onClick = {
                                    onSetElevenLabsVoice(id)
                                    showElevenVoiceDialog = false
                                }
                            )
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showElevenVoiceDialog = false }) { Text("Close") }
            }
        )
    }

    if (showSpeedVolumeDialog) {
        var pitch by remember { mutableFloatStateOf(settings.ttsPitch) }
        var rate by remember { mutableFloatStateOf(settings.ttsRate) }
        var volume by remember { mutableFloatStateOf(settings.voiceVolume) }
        var autoSpeak by remember { mutableStateOf(settings.autoSpeakReplies) }

        AlertDialog(
            onDismissRequest = { showSpeedVolumeDialog = false },
            title = { Text("Voice Tuning") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-speak replies")
                        Switch(checked = autoSpeak, onCheckedChange = { autoSpeak = it })
                    }
                    Text("Female Pitch: ${String.format("%.2f", pitch)}")
                    Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.85f..1.40f)
                    Text("Speech Speed: ${(rate * 100).toInt()}% (${String.format("%.2f", rate)}x)")
                    Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.80f..1.50f)
                    Text("Voice Volume: ${(volume * 100).toInt()}%")
                    Slider(value = volume, onValueChange = { volume = it }, valueRange = 0.2f..1.0f)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateVoice(pitch, rate, volume, settings.selectedVoiceName, autoSpeak, settings.autoListenOnOpen)
                    showSpeedVolumeDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showSpeedVolumeDialog = false }) { Text("Cancel") }
            }
        )
    }
}
