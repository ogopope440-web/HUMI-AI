package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.ApiModelOption
import com.example.data.prefs.BrainEngine
import com.example.data.prefs.ElevenLabsVoice
import com.example.data.prefs.HumuSettings

private enum class ModelPickerTarget {
    GEMINI,
    GROQ,
    ELEVENLABS
}

@Composable
fun ConnectionsSubScreen(
    settings: HumuSettings,
    geminiModels: List<ApiModelOption>,
    groqModels: List<ApiModelOption>,
    elevenLabsModels: List<ApiModelOption>,
    isRefreshingModels: Boolean,
    keyTestStatus: String?,
    onBack: () -> Unit,
    onSetBrainEngine: (BrainEngine) -> Unit,
    onSaveCustomGemini: (String, String) -> Unit,
    onSaveGroq: (String, String) -> Unit,
    onSaveElevenLabs: (String, String, String) -> Unit,
    onRefreshGeminiModels: (String) -> Unit,
    onRefreshGroqModels: (String) -> Unit,
    onRefreshElevenLabsCatalog: (String) -> Unit,
    onTestApiKey: (BrainEngine, String, String) -> Unit,
    onClearKeyStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var geminiKey by remember(settings.customGeminiApiKey) { mutableStateOf(settings.customGeminiApiKey) }
    var geminiModel by remember(settings.customGeminiModel) { mutableStateOf(settings.customGeminiModel) }
    var groqKeys by remember(settings.groqApiKey) { mutableStateOf(settings.groqApiKey) }
    var groqModel by remember(settings.groqModel) { mutableStateOf(settings.groqModel) }
    var elevenKey by remember(settings.elevenLabsApiKey) { mutableStateOf(settings.elevenLabsApiKey) }
    var elevenModel by remember(settings.elevenLabsModel) { mutableStateOf(settings.elevenLabsModel) }

    var activePicker by remember { mutableStateOf<ModelPickerTarget?>(null) }

    LaunchedEffect(Unit) { onClearKeyStatus() }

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
                        modifier = Modifier.testTag("connections_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        text = "Connections",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Active AI Brain Selector
            item {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Active AI Brain",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        BrainEngine.entries.forEach { engine ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetBrainEngine(engine) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.brainEngine == engine,
                                    onClick = { onSetBrainEngine(engine) },
                                    modifier = Modifier.testTag("brain_${engine.name.lowercase()}")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(engine.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                    Text(engine.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            // Gemini Key + Model Updater Card
            item {
                val hasCustomGemini = settings.customGeminiApiKey.isNotBlank()
                ApiConnectionCard(
                    title = "Brain - Gemini key (optional)",
                    isReady = true,
                    statusText = if (hasCustomGemini) "Custom key ready" else "Built-in Gemini ready",
                    description = "HUMU AI has a built-in Gemini brain. Add your own key and tap Update Models anytime to sync Google's newest Gemini models.",
                    inputValue = geminiKey,
                    onInputChange = { geminiKey = it },
                    placeholder = "Paste your Gemini API key (AIza...)",
                    modelLabel = "Gemini Model (${geminiModels.size} available)",
                    modelValue = geminiModel,
                    onModelValueChange = { geminiModel = it },
                    onOpenModelPicker = { activePicker = ModelPickerTarget.GEMINI },
                    onRefreshModels = { onRefreshGeminiModels(geminiKey) },
                    isRefreshingModels = isRefreshingModels,
                    saveButtonLabel = "Save & Update Gemini",
                    saveTag = "save_gemini_key_btn",
                    inputTag = "gemini_api_key_input",
                    modelPickerTag = "gemini_model_picker_btn",
                    modelRefreshTag = "gemini_model_refresh_btn",
                    onSave = { onSaveCustomGemini(geminiKey, geminiModel) },
                    onTest = if (geminiKey.isNotBlank()) {
                        { onTestApiKey(BrainEngine.CUSTOM_GEMINI, geminiKey, geminiModel) }
                    } else null,
                    linkLabel = "Get a key at Google AI Studio",
                    onLinkClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
                        }
                    }
                )
            }

            // Groq Keys + Live Model Updater Card
            item {
                val groqCount = settings.groqApiKey.split(",").map { it.trim() }.count { it.isNotEmpty() }
                ApiConnectionCard(
                    title = "Chat - Groq keys",
                    isReady = groqCount > 0,
                    statusText = if (groqCount > 0) "$groqCount key${if (groqCount > 1) "s" else ""} ready" else "Add a key",
                    description = "Fast typed replies. Add several keys, separated by commas - they take turns if rate limited. Deprecated models auto-fallback.",
                    inputValue = groqKeys,
                    onInputChange = { groqKeys = it },
                    placeholder = "Paste your Groq API key(s) (gsk_...)",
                    modelLabel = "Groq Model (${groqModels.size} available)",
                    modelValue = groqModel,
                    onModelValueChange = { groqModel = it },
                    onOpenModelPicker = { activePicker = ModelPickerTarget.GROQ },
                    onRefreshModels = { onRefreshGroqModels(groqKeys) },
                    isRefreshingModels = isRefreshingModels,
                    saveButtonLabel = "Save & Update Groq",
                    saveTag = "save_groq_key_btn",
                    inputTag = "groq_api_key_input",
                    modelPickerTag = "groq_model_picker_btn",
                    modelRefreshTag = "groq_model_refresh_btn",
                    onSave = { onSaveGroq(groqKeys, groqModel) },
                    onTest = if (groqKeys.isNotBlank()) {
                        { onTestApiKey(BrainEngine.GROQ_FAST, groqKeys, groqModel) }
                    } else null,
                    linkLabel = "Get a free key at Groq",
                    onLinkClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")))
                        }
                    }
                )
            }

            // ElevenLabs Key + Live Model & Voice Updater Card
            item {
                val hasEleven = settings.elevenLabsApiKey.isNotBlank()
                ApiConnectionCard(
                    title = "Voice - ElevenLabs key (optional)",
                    isReady = hasEleven,
                    statusText = if (hasEleven) "Key ready" else "Add a key",
                    description = "Lets HUMU AI speak with ElevenLabs voices & latest speech models. Pick voices in Settings -> Voice & language.",
                    inputValue = elevenKey,
                    onInputChange = { elevenKey = it },
                    placeholder = "Paste your ElevenLabs API key",
                    modelLabel = "ElevenLabs Model (${elevenLabsModels.size} available)",
                    modelValue = elevenModel,
                    onModelValueChange = { elevenModel = it },
                    onOpenModelPicker = { activePicker = ModelPickerTarget.ELEVENLABS },
                    onRefreshModels = { onRefreshElevenLabsCatalog(elevenKey) },
                    isRefreshingModels = isRefreshingModels,
                    saveButtonLabel = "Save & Update ElevenLabs",
                    saveTag = "save_elevenlabs_key_btn",
                    inputTag = "elevenlabs_api_key_input",
                    modelPickerTag = "elevenlabs_model_picker_btn",
                    modelRefreshTag = "elevenlabs_model_refresh_btn",
                    onSave = {
                        val nextVoice = settings.elevenLabsVoiceId.ifBlank { ElevenLabsVoice.RACHEL.voiceId }
                        onSaveElevenLabs(elevenKey, if (elevenKey.isBlank()) "" else nextVoice, elevenModel)
                    },
                    onTest = null,
                    linkLabel = "Get a key at ElevenLabs",
                    onLinkClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://elevenlabs.io/")))
                        }
                    }
                )
            }

            if (!keyTestStatus.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = keyTestStatus,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }
    }

    activePicker?.let { target ->
        val (title, options, selectedId) = when (target) {
            ModelPickerTarget.GEMINI -> Triple("Select Gemini Model", geminiModels, geminiModel)
            ModelPickerTarget.GROQ -> Triple("Select Groq Model", groqModels, groqModel)
            ModelPickerTarget.ELEVENLABS -> Triple("Select ElevenLabs Model", elevenLabsModels, elevenModel)
        }
        ModelSelectionDialog(
            title = title,
            options = options,
            selectedModelId = selectedId,
            isRefreshing = isRefreshingModels,
            onRefresh = {
                when (target) {
                    ModelPickerTarget.GEMINI -> onRefreshGeminiModels(geminiKey)
                    ModelPickerTarget.GROQ -> onRefreshGroqModels(groqKeys)
                    ModelPickerTarget.ELEVENLABS -> onRefreshElevenLabsCatalog(elevenKey)
                }
            },
            onSelect = { chosenId ->
                when (target) {
                    ModelPickerTarget.GEMINI -> {
                        geminiModel = chosenId
                        if (geminiKey.isNotBlank()) onSaveCustomGemini(geminiKey, chosenId)
                    }
                    ModelPickerTarget.GROQ -> {
                        groqModel = chosenId
                        if (groqKeys.isNotBlank()) onSaveGroq(groqKeys, chosenId)
                    }
                    ModelPickerTarget.ELEVENLABS -> {
                        elevenModel = chosenId
                        if (elevenKey.isNotBlank()) {
                            val voiceId = settings.elevenLabsVoiceId.ifBlank { ElevenLabsVoice.RACHEL.voiceId }
                            onSaveElevenLabs(elevenKey, voiceId, chosenId)
                        }
                    }
                }
                activePicker = null
            },
            onDismiss = { activePicker = null }
        )
    }
}

@Composable
private fun ApiConnectionCard(
    title: String,
    isReady: Boolean,
    statusText: String,
    description: String,
    inputValue: String,
    onInputChange: (String) -> Unit,
    placeholder: String,
    modelLabel: String,
    modelValue: String,
    onModelValueChange: (String) -> Unit,
    onOpenModelPicker: () -> Unit,
    onRefreshModels: () -> Unit,
    isRefreshingModels: Boolean,
    saveButtonLabel: String,
    saveTag: String,
    inputTag: String,
    modelPickerTag: String,
    modelRefreshTag: String,
    onSave: () -> Unit,
    onTest: (() -> Unit)?,
    linkLabel: String,
    onLinkClick: () -> Unit
) {
    SettingsGroupCard {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                        contentDescription = statusText,
                        tint = if (isReady) Color(0xFF28E09B) else Color(0xFFF6A724),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isReady) Color(0xFF28E09B) else Color(0xFFF6A724)
                    )
                }
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = inputValue,
                onValueChange = onInputChange,
                placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(inputTag)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = modelValue,
                    onValueChange = onModelValueChange,
                    label = { Text(modelLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = onOpenModelPicker,
                            modifier = Modifier.testTag(modelPickerTag)
                        ) {
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Choose updated model")
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onRefreshModels,
                    enabled = !isRefreshingModels,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(modelRefreshTag)
                ) {
                    if (isRefreshingModels) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Update models from API",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSave,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag(saveTag)
                ) {
                    Text(saveButtonLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (onTest != null) {
                    OutlinedButton(
                        onClick = onTest,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Test")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .clickable(onClick = onLinkClick)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = linkLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun ModelSelectionDialog(
    title: String,
    options: List<ApiModelOption>,
    selectedModelId: String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onRefresh, enabled = !isRefreshing) {
                    if (isRefreshing) {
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
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(options, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(item.id) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = item.id == selectedModelId,
                            onClick = { onSelect(item.id) }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (item.isRecommended) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "Latest",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = item.id,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.subtitle.isNotBlank()) {
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
