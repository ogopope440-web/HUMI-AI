package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.ApiKeyTestResult
import com.example.ai.ApiModelOption
import com.example.data.prefs.BrainEngine
import com.example.data.prefs.HumuSettings
import com.example.security.SecretSanitizer

private enum class ModelPickerTarget {
    GEMINI,
    GROQ
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionsSubScreen(
    settings: HumuSettings,
    geminiModels: List<ApiModelOption>,
    groqModels: List<ApiModelOption>,
    isRefreshingModels: Boolean,
    testingProvider: String?,
    providerTestResults: Map<String, ApiKeyTestResult>,
    keyTestStatus: String?,
    onBack: () -> Unit,
    onSetBrainEngine: (BrainEngine) -> Unit,
    onSaveCustomGemini: (String, String) -> Unit,
    onSaveGroq: (String, String) -> Unit,
    onRefreshGeminiModels: (String) -> Unit,
    onRefreshGroqModels: (String) -> Unit,
    onTestApiKey: (BrainEngine, String, String) -> Unit,
    onClearKeyStatus: () -> Unit,
    modifier: Modifier = Modifier,
    onClearAllKeys: () -> Unit = {},
    onUpdateNetworkParams: (String, Int, Float, Int) -> Unit = { _, _, _, _ -> },
    onSaveAndTestApiKey: (BrainEngine, String, String) -> Unit = { engine, key, model ->
        if (engine == BrainEngine.GROQ_FAST) onSaveGroq(key, model) else onSaveCustomGemini(key, model)
        onTestApiKey(engine, key, model)
    }
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var geminiKey by remember(settings.customGeminiApiKey) { mutableStateOf(settings.customGeminiApiKey) }
    var geminiModel by remember(settings.customGeminiModel) { mutableStateOf(settings.customGeminiModel) }
    var groqKeys by remember(settings.groqApiKey) { mutableStateOf(settings.groqApiKey) }
    var groqModel by remember(settings.groqModel) { mutableStateOf(settings.groqModel) }

    var baseUrlInput by remember(settings.customOpenAiBaseUrl) { mutableStateOf(settings.customOpenAiBaseUrl) }
    var timeoutSec by remember(settings.requestTimeoutSec) { mutableIntStateOf(settings.requestTimeoutSec) }
    var temperature by remember(settings.temperature) { mutableFloatStateOf(settings.temperature) }
    var maxTokens by remember(settings.maxOutputTokens) { mutableIntStateOf(settings.maxOutputTokens) }
    var baseUrlError by remember { mutableStateOf<String?>(null) }

    var showClearKeysConfirm by remember { mutableStateOf(false) }
    var activePicker by remember { mutableStateOf<ModelPickerTarget?>(null) }

    LaunchedEffect(Unit) { onClearKeyStatus() }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .testTag("connections_list"),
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

            // Card 1: Brain key (Gemini) matching screenshot layout
            item {
                val hasCustomGemini = settings.customGeminiApiKey.isNotBlank()
                ApiConnectionCard(
                    title = "Brain key",
                    isReady = true,
                    statusText = if (hasCustomGemini) "Encrypted" else "Built-in ready",
                    description = "Powers chat, live voice, phone control and assistant brain. Stored encrypted locally.",
                    inputValue = geminiKey,
                    onInputChange = { geminiKey = it },
                    placeholder = "Paste your key",
                    modelLabel = "Brain Model (${geminiModels.size})",
                    modelValue = geminiModel,
                    onModelValueChange = { geminiModel = it },
                    onOpenModelPicker = { activePicker = ModelPickerTarget.GEMINI },
                    onRefreshModels = { onRefreshGeminiModels(geminiKey) },
                    isRefreshingModels = isRefreshingModels,
                    isTesting = testingProvider == "GEMINI",
                    testResult = providerTestResults["GEMINI"],
                    saveButtonLabel = "Save brain key",
                    saveAndTestButtonLabel = "Save and test",
                    saveTag = "save_gemini_key_btn",
                    testTag = "test_gemini_key_btn",
                    inputTag = "gemini_api_key_input",
                    visibilityTag = "gemini_key_visibility_btn",
                    modelPickerTag = "gemini_model_picker_btn",
                    modelRefreshTag = "gemini_model_refresh_btn",
                    onSave = { onSaveCustomGemini(geminiKey, geminiModel) },
                    onSaveAndTest = { onSaveAndTestApiKey(BrainEngine.CUSTOM_GEMINI, geminiKey, geminiModel) },
                    linkLabel = "Get a free key",
                    onLinkClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
                        }
                    }
                )
            }

            // Card 2: Voice keys (Groq Whisper + Fast LPU Hybrid) matching screenshot layout
            item {
                val groqCount = settings.groqApiKey.split(",").map { it.trim() }.count { it.isNotEmpty() }
                ApiConnectionCard(
                    title = "Voice keys",
                    isReady = groqCount > 0,
                    statusText = if (groqCount > 0) "$groqCount key${if (groqCount > 1) "s" else ""} fast" else "Add key(s)",
                    description = "Understands your speech fast via Groq Whisper (STT). Gemini remains your full AI brain (comma-separated keys rotate automatically).",
                    inputValue = groqKeys,
                    onInputChange = { groqKeys = it },
                    placeholder = "Paste your key",
                    modelLabel = "Backup Brain Model (${groqModels.size})",
                    modelValue = groqModel,
                    onModelValueChange = { groqModel = it },
                    onOpenModelPicker = { activePicker = ModelPickerTarget.GROQ },
                    onRefreshModels = { onRefreshGroqModels(groqKeys) },
                    isRefreshingModels = isRefreshingModels,
                    isTesting = testingProvider == "GROQ",
                    testResult = providerTestResults["GROQ"],
                    saveButtonLabel = "Save voice keys",
                    saveAndTestButtonLabel = "Save and test",
                    saveTag = "save_groq_key_btn",
                    testTag = "test_groq_key_btn",
                    inputTag = "groq_api_key_input",
                    visibilityTag = "groq_key_visibility_btn",
                    modelPickerTag = "groq_model_picker_btn",
                    modelRefreshTag = "groq_model_refresh_btn",
                    onSave = { onSaveGroq(groqKeys, groqModel) },
                    onSaveAndTest = { onSaveAndTestApiKey(BrainEngine.GROQ_FAST, groqKeys, groqModel) },
                    linkLabel = "Get a free key",
                    onLinkClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")))
                        }
                    }
                )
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
                                    .heightIn(min = 48.dp)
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

            // Advanced Network & Model Parameters Card
            item {
                SettingsGroupCard(modifier = Modifier.testTag("connections_advanced_card")) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Network & Generation Parameters",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Configure custom OpenAI/Groq-compatible HTTPS base URL, request timeout, creativity temperature, and token limit.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = baseUrlInput,
                            onValueChange = {
                                baseUrlInput = it
                                baseUrlError = if (it.isNotBlank() && SecretSanitizer.validateHttpsBaseUrl(it) == null) {
                                    "Base URL must start with https://"
                                } else null
                            },
                            label = { Text("Custom OpenAI-Compatible Base URL (optional)") },
                            placeholder = { Text("https://api.groq.com/openai/v1") },
                            isError = baseUrlError != null,
                            supportingText = baseUrlError?.let { msg -> { Text(msg) } },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_base_url_input")
                        )

                        Text(
                            text = "Timeout: ${timeoutSec}s",
                            style = MaterialTheme.typography.labelLarge
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(10, 15, 30, 45).forEach { sec ->
                                FilterChip(
                                    selected = timeoutSec == sec,
                                    onClick = { timeoutSec = sec },
                                    label = { Text("${sec}s") }
                                )
                            }
                        }

                        Text(
                            text = "Temperature: ${String.format("%.2f", temperature)}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Slider(
                            value = temperature,
                            onValueChange = { temperature = it },
                            valueRange = 0.0f..1.2f
                        )

                        Text(
                            text = "Max Output Tokens: $maxTokens",
                            style = MaterialTheme.typography.labelLarge
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(512, 850, 1200, 2048).forEach { tok ->
                                FilterChip(
                                    selected = maxTokens == tok,
                                    onClick = { maxTokens = tok },
                                    label = { Text("$tok") }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (baseUrlInput.isNotBlank() && SecretSanitizer.validateHttpsBaseUrl(baseUrlInput) == null) {
                                    baseUrlError = "Base URL must start with https://"
                                } else {
                                    baseUrlError = null
                                    onUpdateNetworkParams(baseUrlInput, timeoutSec, temperature, maxTokens)
                                }
                            },
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_network_params_btn")
                        ) {
                            Text("Save Network & Model Params")
                        }
                    }
                }
            }

            // Clear All Keys Action
            if (settings.customGeminiApiKey.isNotBlank() || settings.groqApiKey.isNotBlank()) {
                item {
                    OutlinedButton(
                        onClick = { showClearKeysConfirm = true },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("clear_all_keys_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Clear All Saved API Keys", color = MaterialTheme.colorScheme.error)
                    }
                }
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

    if (showClearKeysConfirm) {
        AlertDialog(
            onDismissRequest = { showClearKeysConfirm = false },
            title = { Text("Clear Saved API Keys?") },
            text = { Text("Both Brain and Voice encrypted keys will be removed from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearKeysConfirm = false
                        geminiKey = ""
                        groqKeys = ""
                        onClearAllKeys()
                    },
                    modifier = Modifier.testTag("confirm_clear_keys_btn")
                ) {
                    Text("Clear Keys", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearKeysConfirm = false }) { Text("Cancel") }
            },
            modifier = Modifier.testTag("clear_keys_confirm_dialog")
        )
    }

    activePicker?.let { target ->
        val (title, options, selectedId) = when (target) {
            ModelPickerTarget.GEMINI -> Triple("Select Brain Model", geminiModels, geminiModel)
            ModelPickerTarget.GROQ -> Triple("Select Fast Voice Model", groqModels, groqModel)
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
    isTesting: Boolean,
    testResult: ApiKeyTestResult?,
    saveButtonLabel: String,
    saveAndTestButtonLabel: String,
    saveTag: String,
    testTag: String,
    inputTag: String,
    visibilityTag: String,
    modelPickerTag: String,
    modelRefreshTag: String,
    onSave: () -> Unit,
    onSaveAndTest: () -> Unit,
    linkLabel: String,
    onLinkClick: () -> Unit
) {
    var keyVisible by remember { mutableStateOf(false) }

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
                    style = MaterialTheme.typography.titleLarge,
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
                visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(
                        onClick = { keyVisible = !keyVisible },
                        modifier = Modifier.testTag(visibilityTag)
                    ) {
                        Icon(
                            imageVector = if (keyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (keyVisible) "Hide API Key" else "Show API Key"
                        )
                    }
                },
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(inputTag)
            )

            Button(
                onClick = onSave,
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(saveTag)
            ) {
                Text(saveButtonLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            OutlinedButton(
                onClick = onSaveAndTest,
                enabled = !isTesting,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag(testTag)
            ) {
                if (isTesting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Testing...")
                } else {
                    Text(saveAndTestButtonLabel, fontWeight = FontWeight.Medium)
                }
            }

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

            if (testResult != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (testResult.success) Color(0xFF0E3E37) else Color(0xFF42222B),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (testResult.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (testResult.success) Color(0xFF39E5B6) else Color(0xFFFF8080),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = testResult.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (testResult.success) Color(0xFF9DF7DE) else Color(0xFFFFC5C5)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onLinkClick)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = linkLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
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
