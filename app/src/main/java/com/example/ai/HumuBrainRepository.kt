package com.example.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.db.ChatMessageEntity
import com.example.data.prefs.BrainEngine
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "HumuBrain"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class HumuBrainRepository(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val humuSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(description = "Natural warm human-like female voice response in Bengali, Banglish, or English matching the user."),
            "actionType" to Schema.string(description = "One of: none, open_app, open_website, scroll_down, scroll_up, scroll_left, scroll_right, tap_text, type_text, back, home, recents, notifications, quick_settings, screenshot, lock_screen, read_screen, torch_on, torch_off, volume_up, volume_down, volume_mute, volume_unmute, send_sms, send_whatsapp, dial, settings_panel, set_alarm, search_web, play_song, media_control"),
            "actionTarget" to Schema.string(description = "App name, website domain/URL, song/artist name, contact/recipient name, button text, text to type, settings panel, or search query."),
            "actionExtra" to Schema.string(description = "Message body text, 'submit' for type_text, alarm HH:mm, music app (spotify/youtube), or media action (play/pause/next/previous).")
        ),
        optionalProperties = listOf("actionTarget", "actionExtra")
    )

    private fun buildFirebaseConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = humuSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildSystemPrompt(
        settings: HumuSettings,
        screenContext: String,
        installedAppsSummary: String
    ): String {
        val langRule = when (settings.languageMode) {
            LanguageMode.BENGALI -> "Reply primarily in natural, warm, spoken Bangladeshi Bengali (বাংলা script) with friendly warmth."
            LanguageMode.ENGLISH -> "Reply in natural, warm, conversational English."
            LanguageMode.BILINGUAL -> "Reply naturally in Bengali (বাংলা) or English matching how the user spoke."
        }
        return """
            You are HUMU AI — a warm, smart, caring, human-like female personal AI assistant living on the Android phone of your Boss, ${settings.bossName} (from Bangladesh).
            Personality: ${settings.personalityMode.promptHint} Talk naturally like a real human ("বস", "রাকিব বস") — never robotic.
            Style: ${settings.responseStyle.promptHint}
            $langRule
            You can see the active screen, understand all installed apps on the phone, read messages/articles aloud, play/change songs, open or type websites, send messages, and control the phone directly via structured JSON actions!
            Supported actionType values:
            - "none" (normal conversation or answering a question about what is currently on the screen)
            - "open_app" (actionTarget = exact app name from Installed Apps list)
            - "open_website" (actionTarget = website URL or domain like facebook.com, prothomalo.com)
            - "scroll_down", "scroll_up", "scroll_left", "scroll_right"
            - "tap_text" (actionTarget = visible button/label text on screen to tap)
            - "type_text" (actionTarget = text or URL to type into active input box, actionExtra = "submit" if user wants to send/enter)
            - "back", "home", "recents", "notifications", "quick_settings", "screenshot", "lock_screen", "read_screen"
            - "torch_on", "torch_off"
            - "volume_up", "volume_down", "volume_mute", "volume_unmute"
            - "send_sms" or "send_whatsapp" (actionTarget = recipient name or number, actionExtra = message body)
            - "dial" (actionTarget = contact name or phone number)
            - "settings_panel" (actionTarget = wifi, bluetooth, volume, display, battery, accessibility, main)
            - "set_alarm" (actionExtra = HH:mm, actionTarget = label)
            - "search_web" (actionTarget = search query)
            - "play_song" (actionTarget = song/artist query, empty to resume music; actionExtra = spotify/youtube if specified)
            - "media_control" (actionExtra = play, pause, toggle, next, previous)
            Installed apps on Boss's phone: ${installedAppsSummary.ifBlank { "standard launcher apps" }}
            Current screen & visible UI elements: ${screenContext.ifBlank { "HUMU AI home" }}
            Always return valid JSON with keys: reply, actionType, actionTarget, actionExtra.
        """.trimIndent()
    }

    private fun createFirebaseModel(modelName: String, level: ThinkingLevel, systemPrompt: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildFirebaseConfig(level),
            systemInstruction = content { text(systemPrompt) }
        )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun askHumu(
        userMessage: String,
        history: List<ChatMessageEntity>,
        settings: HumuSettings,
        screenContext: String,
        installedAppsSummary: String = ""
    ): HumuBrainResult {
        // Fast local intercept for instant screen gestures even when online, unless purely conversational
        if (settings.brainEngine == BrainEngine.OFFLINE_LOCAL || !isNetworkAvailable()) {
            return OfflineCommandEngine.tryHandleLocally(
                input = userMessage,
                bossName = settings.bossName,
                languageMode = settings.languageMode,
                forceConversationalFallback = true
            )!!
        }

        val systemPrompt = buildSystemPrompt(settings, screenContext, installedAppsSummary)

        return when (settings.brainEngine) {
            BrainEngine.GROQ_FAST -> {
                if (settings.groqApiKey.isBlank()) {
                    throw IllegalStateException("Groq API key not set in Settings. Add your Groq key or switch to HUMU Cloud Gemini.")
                }
                callGroqApi(userMessage, history, settings, systemPrompt)
            }
            BrainEngine.CUSTOM_GEMINI -> {
                if (settings.customGeminiApiKey.isBlank()) {
                    throw IllegalStateException("Custom Gemini API key not set in Settings. Add your key or switch to HUMU Cloud Gemini.")
                }
                callCustomGeminiRest(userMessage, history, settings, systemPrompt)
            }
            BrainEngine.HUMU_CLOUD -> {
                callFirebaseAiLogic(userMessage, history, systemPrompt)
            }
            BrainEngine.OFFLINE_LOCAL -> {
                OfflineCommandEngine.tryHandleLocally(
                    input = userMessage,
                    bossName = settings.bossName,
                    languageMode = settings.languageMode,
                    forceConversationalFallback = true
                )!!
            }
        }
    }

    private suspend fun callFirebaseAiLogic(
        userMessage: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String
    ): HumuBrainResult {
        val primary by lazy {
            createFirebaseModel("gemini-4-hydrogen", ThinkingLevel.LOW, systemPrompt)
        }
        val fallback by lazy {
            createFirebaseModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, systemPrompt)
        }

        val chatHistory = history.takeLast(8).map { msg ->
            content(if (msg.isFromUser) "user" else "model") { text(msg.text) }
        }

        val jsonText = runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = chatHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }
        return parseStructuredJson(jsonText, "Gemini Cloud")
    }

    private suspend fun callCustomGeminiRest(
        userMessage: String,
        history: List<ChatMessageEntity>,
        settings: HumuSettings,
        systemPrompt: String
    ): HumuBrainResult = withContext(Dispatchers.IO) {
        val chosenModel = ApiModelUpdater.migrateGeminiModelIfDeprecated(settings.customGeminiModel)
        val candidates = listOf(chosenModel, ApiModelUpdater.DEFAULT_GEMINI_MODEL).distinct()

        val contentsArray = JSONArray()
        history.takeLast(8).forEach { msg ->
            contentsArray.put(
                JSONObject().apply {
                    put("role", if (msg.isFromUser) "user" else "model")
                    put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                }
            )
        }
        contentsArray.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
            }
        )

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("temperature", 0.7)
                put("maxOutputTokens", 1024)
            })
        }.toString()

        var lastError = "Custom Gemini API request failed"
        for ((index, modelId) in candidates.withIndex()) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=${settings.customGeminiApiKey.trim()}"
            val request = Request.Builder()
                .url(url)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val root = JSONObject(rawBody)
                    val text = root.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                    return@withContext parseStructuredJson(text, "Gemini ($modelId)")
                }
                lastError = runCatching {
                    JSONObject(rawBody).getJSONObject("error").getString("message")
                }.getOrElse { "Custom Gemini API HTTP ${response.code}" }

                val lowerErr = lastError.lowercase()
                val isModelMissing = response.code == 404 ||
                    "not found" in lowerErr ||
                    "not supported" in lowerErr ||
                    "deprecated" in lowerErr
                if (!isModelMissing || index == candidates.lastIndex) {
                    throw IllegalStateException(lastError)
                }
                Log.w(TAG, "Gemini model $modelId unavailable ($lastError); falling back to default")
            }
        }
        throw IllegalStateException(lastError)
    }

    private suspend fun callGroqApi(
        userMessage: String,
        history: List<ChatMessageEntity>,
        settings: HumuSettings,
        systemPrompt: String
    ): HumuBrainResult = withContext(Dispatchers.IO) {
        val keys = settings.groqApiKey
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (keys.isEmpty()) {
            throw IllegalStateException("Groq API key not set.")
        }

        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            history.takeLast(8).forEach { msg ->
                put(
                    JSONObject()
                        .put("role", if (msg.isFromUser) "user" else "assistant")
                        .put("content", msg.text)
                )
            }
            put(JSONObject().put("role", "user").put("content", userMessage))
        }

        val primaryModel = ApiModelUpdater.migrateGroqModelIfDeprecated(settings.groqModel)
        val modelCandidates = listOf(primaryModel, ApiModelUpdater.DEFAULT_GROQ_MODEL, "llama-3.1-8b-instant").distinct()

        var lastError = "Groq request failed"
        for (modelId in modelCandidates) {
            val payload = JSONObject().apply {
                put("model", modelId)
                put("messages", messages)
                put("temperature", 0.65)
                put("max_tokens", 700)
                put("response_format", JSONObject().put("type", "json_object"))
            }.toString()

            var modelDeprecated = false
            for (apiKey in keys) {
                val request = Request.Builder()
                    .url("https://api.groq.com/openai/v1/chat/completions")
                    .header("Authorization", "Bearer $apiKey")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        val root = JSONObject(rawBody)
                        val content = root.getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("message")
                            .getString("content")
                        return@withContext parseStructuredJson(content, "Groq ($modelId)")
                    }
                    lastError = runCatching {
                        JSONObject(rawBody).getJSONObject("error").getString("message")
                    }.getOrElse { "Groq API HTTP ${response.code}" }

                    val lowerErr = lastError.lowercase()
                    if (response.code == 404 || "decommissioned" in lowerErr || "does not exist" in lowerErr || "model_not_found" in lowerErr) {
                        Log.w(TAG, "Groq model $modelId unavailable ($lastError); trying fallback")
                        modelDeprecated = true
                        return@use
                    }
                    // Rotate to next key only on rate limit (429)
                    if (response.code != 429) {
                        throw IllegalStateException(lastError)
                    }
                }
                if (modelDeprecated) break
            }
            if (!modelDeprecated) {
                throw IllegalStateException(lastError)
            }
        }
        throw IllegalStateException(lastError)
    }

    suspend fun testCustomKey(engine: BrainEngine, apiKey: String, model: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (engine) {
                    BrainEngine.CUSTOM_GEMINI -> {
                        val modelId = ApiModelUpdater.migrateGeminiModelIfDeprecated(model)
                        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=${apiKey.trim()}"
                        val body = JSONObject().put(
                            "contents",
                            JSONArray().put(
                                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Say ok")))
                            )
                        ).toString()
                        val req = Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType())).build()
                        httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(140)}")
                            "Gemini API key verified ($modelId)!"
                        }
                    }
                    BrainEngine.GROQ_FAST -> {
                        val modelId = ApiModelUpdater.migrateGroqModelIfDeprecated(model)
                        val firstKey = apiKey.split(",").map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
                        val body = JSONObject().apply {
                            put("model", modelId)
                            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Say ok")))
                            put("max_tokens", 10)
                        }.toString()
                        val req = Request.Builder()
                            .url("https://api.groq.com/openai/v1/chat/completions")
                            .header("Authorization", "Bearer $firstKey")
                            .post(body.toRequestBody("application/json".toMediaType()))
                            .build()
                        httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(140)}")
                            "Groq API key verified ($modelId)!"
                        }
                    }
                    else -> "Engine ready"
                }
            }
        }

    private fun parseStructuredJson(rawJson: String, engineLabel: String): HumuBrainResult {
        val jsonObj = JSONObject(rawJson.trim())
        val reply = jsonObj.optString("reply").ifBlank { rawJson }
        val actionType = jsonObj.optString("actionType", "none").trim().lowercase()
        val actionTarget = jsonObj.optString("actionTarget", "").trim()
        val actionExtra = jsonObj.optString("actionExtra", "").trim()
        val action = if (actionType.isNotBlank() && actionType != "none") {
            HumuAction(type = actionType, target = actionTarget, extra = actionExtra)
        } else null
        return HumuBrainResult(reply = reply, action = action, engineLabel = engineLabel)
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
