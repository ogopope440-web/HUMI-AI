package com.example.ui.screens

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.prefs.BrainEngine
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
fun FemaleVoicesPickerDialog(
    settings: HumuSettings,
    availableVoices: List<VoiceOption>,
    onRefreshDeviceVoices: () -> Unit,
    onSetGeminiVoice: (String) -> Unit,
    onSetGeminiVoiceModel: (String) -> Unit,
    onPreviewGeminiVoice: (String) -> Unit,
    onApplyFemalePreset: (FemaleVoicePreset) -> Unit,
    onUpdateVoice: (Float, Float, Float, String, Boolean, Boolean) -> Unit,
    onPreviewSpecificVoice: (String, Float, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activePreset = FemaleVoicePreset.entries.firstOrNull {
        abs(it.pitch - settings.ttsPitch) < 0.03f && abs(it.rate - settings.ttsRate) < 0.04f
    }

    AlertDialog(
        onDismissRequest = onDismiss,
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
                modifier = Modifier.heightIn(max = 400.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item {
                    Text(
                        text = "HUMAN-LIKE FEMALE VOICES (STUDIO)",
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
                                if (settings.geminiVoiceModel == GeminiVoiceModel.GOOGLE_ONLINE.modelId) {
                                    onSetGeminiVoiceModel(GeminiVoiceModel.GEMINI_AUTO.modelId)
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
                                if (settings.geminiVoiceModel == GeminiVoiceModel.GOOGLE_ONLINE.modelId) {
                                    onSetGeminiVoiceModel(GeminiVoiceModel.GEMINI_AUTO.modelId)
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
                        text = "FEMALE TONE & SPEED PRESETS",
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
                        RadioButton(selected = isSelected, onClick = { onApplyFemalePreset(preset) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(preset.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                preset.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onPreviewSpecificVoice(settings.selectedVoiceName, preset.pitch, preset.rate) }) {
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
                            Text("Auto Best Google Female", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Automatically picks Google Bengali/English neural female voice",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                items(availableVoices, key = { it.name }) { voice ->
                    val isThisGoogleSelected = (settings.geminiVoiceName.isBlank() ||
                        settings.geminiVoiceModel == GeminiVoiceModel.GOOGLE_ONLINE.modelId) &&
                        settings.selectedVoiceName == voice.name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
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
                        IconButton(onClick = { onPreviewSpecificVoice(voice.name, settings.ttsPitch, settings.ttsRate) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview ${voice.displayLabel}")
                        }
                    }
                }

                item {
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download Google Female Voices")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
fun LiveVoiceModelDialog(
    settings: HumuSettings,
    onSetGeminiVoice: (String) -> Unit,
    onSetGeminiVoiceModel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Live voice model") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(GeminiVoiceModel.entries, key = { it.modelId }) { vm ->
                    val isSelected = settings.geminiVoiceModel == vm.modelId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSetGeminiVoiceModel(vm.modelId)
                                if (vm != GeminiVoiceModel.GOOGLE_ONLINE && settings.geminiVoiceName.isBlank()) {
                                    onSetGeminiVoice(GeminiFemaleVoice.ZEPHYR.voiceId)
                                }
                                onDismiss()
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = {
                                onSetGeminiVoiceModel(vm.modelId)
                                if (vm != GeminiVoiceModel.GOOGLE_ONLINE && settings.geminiVoiceName.isBlank()) {
                                    onSetGeminiVoice(GeminiFemaleVoice.ZEPHYR.voiceId)
                                }
                                onDismiss()
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(vm.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                if (vm == GeminiVoiceModel.GEMINI_AUTO) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            "Newest",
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
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun VoiceTuningDialog(
    settings: HumuSettings,
    onApply: (pitch: Float, rate: Float, volume: Float, autoSpeak: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var pitch by remember { mutableFloatStateOf(settings.ttsPitch) }
    var rate by remember { mutableFloatStateOf(settings.ttsRate) }
    var volume by remember { mutableFloatStateOf(settings.voiceVolume) }
    var autoSpeak by remember { mutableStateOf(settings.autoSpeakReplies) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Speech speed & volume") },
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
                Text("Speech speed: ${String.format("%.2fx", rate)} (${(rate * 100).toInt()}%)")
                Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.80f..1.50f)
                Text("Voice volume: ${(volume * 100).toInt()}%")
                Slider(value = volume, onValueChange = { volume = it }, valueRange = 0.2f..1.0f)
                Text("Female voice clarity pitch: ${String.format("%.2f", pitch)}")
                Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.95f..1.40f)
            }
        },
        confirmButton = {
            Button(onClick = {
                onApply(pitch, rate, volume, autoSpeak)
                onDismiss()
            }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun BrainModelDialog(
    selectedEngine: BrainEngine,
    onSelectEngine: (BrainEngine) -> Unit,
    onOpenConnections: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Brain model") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BrainEngine.entries.forEach { engine ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectEngine(engine)
                                onDismiss()
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedEngine == engine,
                            onClick = {
                                onSelectEngine(engine)
                                onDismiss()
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(engine.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                engine.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenConnections()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Text("Configure Gemini & Groq API Keys")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun PersonalityPickerDialog(
    selected: PersonalityMode,
    onSelect: (PersonalityMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Personality") },
        text = {
            Column {
                PersonalityMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(mode)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected == mode,
                            onClick = {
                                onSelect(mode)
                                onDismiss()
                            }
                        )
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun LanguagePickerDialog(
    selected: LanguageMode,
    onSelect: (LanguageMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Language") },
        text = {
            Column {
                LanguageMode.entries.forEach { lang ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(lang)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected == lang,
                            onClick = {
                                onSelect(lang)
                                onDismiss()
                            }
                        )
                        Text(lang.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun ResponseStylePickerDialog(
    selected: ResponseStyle,
    onSelect: (ResponseStyle) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Response style") },
        text = {
            Column {
                ResponseStyle.entries.forEach { style ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelect(style)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected == style,
                            onClick = {
                                onSelect(style)
                                onDismiss()
                            }
                        )
                        Text(style.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
