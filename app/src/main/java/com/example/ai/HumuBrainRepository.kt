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
private const val VOICE_PRIMARY_TIMEOUT_MS = 6_500L
private const val CHAT_PRIMARY_TIMEOUT_MS = 14_000L
private const val FALLBACK_TIMEOUT_MS = 16_000L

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

data class ApiKeyTestResult(
    val provider: String,
    val success: Boolean,
    val message: String,
    val latencyMs: Long = 0L
)

class HumuBrainRepository(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val fastVoiceHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val stepSchema = Schema.obj(
        properties = mapOf(
            "actionType" to Schema.string(description = "Action type"),
            "actionTarget" to Schema.string(description = "Target argument"),
            "actionExtra" to Schema.string(description = "Extra argument")
        ),
        optionalProperties = listOf("actionTarget", "actionExtra")
    )

    private val humuSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(description = "Natural warm human-like female voice response in Bengali, Banglish, or English matching the user."),
            "actionType" to Schema.string(description = "Primary action: none, open_app, open_website, scroll_down, scroll_up, scroll_left, scroll_right, tap_text, type_text, back, home, recents, notifications, quick_settings, screenshot, lock_screen, read_screen, torch_on, torch_off, volume_up, volume_down, volume_mute, volume_unmute, send_sms, send_whatsapp, send_email, dial, settings_panel, set_alarm, set_timer, add_calendar_event, open_maps, navigate_maps, copy_clipboard, read_clipboard, battery_status, time_date, search_web, play_song, media_control, remember_fact"),
            "actionTarget" to Schema.string(description = "App name, URL, song/artist, recipient, button label, text to type, email subject/address, place, clipboard text, or memory fact."),
            "actionExtra" to Schema.string(description = "Message/email body, 'submit' for type_text, alarm HH:mm, timer seconds, music app (youtube/spotify), or media action (play/pause/next/previous)."),
            "steps" to Schema.array(stepSchema, description = "Optional list of up to 4 sequential actions for multi-step tasks."),
            "memoryToSave" to Schema.string(description = "Optional personal fact/preference about Boss to remember long-term, or empty.")
        ),
        optionalProperties = listOf("actionTarget", "actionExtra", "steps", "memoryToSave")
    )

    private fun buildFirebaseConfig(level: ThinkingLevel, maxTokens: Int) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = humuSchema
        maxOutputTokens = maxTokens
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildSystemPrompt(
        settings: HumuSettings,
        screenContext: String,
        installedAppsSummary: String,
        memoriesSummary: String,
        isVoiceTurn: Boolean
    ): String {
        val langRule = when (settings.languageMode) {
            LanguageMode.BENGALI -> "Reply primarily in natural, warm, spoken Bangladeshi Bengali (বাংলা script) with friendly warmth."
            LanguageMode.ENGLISH -> "Reply in natural, warm, conversational English."
            LanguageMode.BILINGUAL -> "Reply naturally in Bengali (বাংলা) or English matching how the user spoke."
        }
        val voiceSpeedRule = if (isVoiceTurn) {
            "LIVE VOICE CALL MODE: Understand exact intent carefully first! Keep spoken reply crisp, smart, warm, and natural (1-2 short conversational sentences max, no markdown, no bullet lists, no emojis) so it sounds super fast like a real human call."
        } else {
            "Style: ${settings.responseStyle.promptHint}"
        }
        val bdTimeText = com.example.checkin.CheckInScheduler.formatBangladeshContext()
        return """
            You are HUMU AI — a hyper-smart, attentive, caring female personal AI agent living on the phone of your Boss, ${settings.bossName} (Bangladesh).
            Current Bangladesh Time (Asia/Dhaka): $bdTimeText.
            Personality: ${settings.personalityMode.promptHint} Talk naturally like a real caring human ("বস", "রাকিব বস") — sharp, accurate, and never robotic.
            Comprehension & Precision Rule:
            - Listen carefully to the exact meaning of Boss's Bengali/Banglish/English sentence (remember speech-to-text may occasionally drop punctuation or spell Banglish phonetically).
            - Answer what Boss ACTUALLY asked! Never confuse a general question or conversation for a device action unless Boss wants an action done.
            - Personal Care: Naturally note Bangladesh time (meals, Fajr/Dhuhr/Asr/Maghrib/Isha prayers, sleep at late night) briefly when appropriate without lecturing.
            $voiceSpeedRule
            $langRule
            Full Phone & Screen Agent Capabilities (works across ALL apps in background):
            - Screen Vision & UI Control: You can SEE `Current screen` below (`Active app` + `[Btn: ...]`, `[Input: ...]`, visible text). When Boss says scroll down/up/left/right, tap/click a button on screen, type into an input box, read what's on screen, go back/home/recents, notifications, screenshot, or lock screen — execute immediately using exact visible labels!
            - Hardware & System: torch_on, torch_off, volume_up, volume_down, volume_mute, volume_unmute, settings_panel (data, wifi, bluetooth, hotspot, location, volume, display, battery, accessibility, main).
            - Communication: send_whatsapp, send_sms, send_email, dial.
            - Apps, Web, Maps & Music: open_app, open_website, search_web, open_maps, navigate_maps, play_song (youtube/spotify), media_control (play/pause/toggle/next/previous).
            - Alarms, Timers & Memory: set_alarm (`HH:mm|dayOffset` + task label), set_timer (seconds), add_calendar_event, copy_clipboard, read_clipboard, battery_status, time_date, remember_fact / `memoryToSave`.
            - Multi-step execution: For compound tasks (e.g. "open YouTube and scroll down", "open WhatsApp and read screen", "type hi and send"), populate `steps` in exact order (max 4 steps).
            - Safety: Ask brief verbal confirmation (`actionType="none"`) before irreversible financial transfers or deleting/uninstalling data.
            Supported actionType values:
            none, open_app, open_website, scroll_down, scroll_up, scroll_left, scroll_right, tap_text, type_text, back, home, recents, notifications, quick_settings, screenshot, lock_screen, read_screen, torch_on, torch_off, volume_up, volume_down, volume_mute, volume_unmute, send_sms, send_whatsapp, send_email, dial, settings_panel, set_alarm, set_timer, add_calendar_event, open_maps, navigate_maps, copy_clipboard, read_clipboard, battery_status, time_date, search_web, play_song, media_control, remember_fact.
            Action arguments guide:
            - open_app: actionTarget = exact app name
            - open_website: actionTarget = domain or URL
            - tap_text: actionTarget = visible button/label text from Current screen
            - type_text: actionTarget = text to enter, actionExtra = "submit" to send/enter
            - send_sms / send_whatsapp: actionTarget = contact/number, actionExtra = message text
            - send_email: actionTarget = email address, actionExtra = body
            - set_alarm: actionExtra = "HH:mm" or "HH:mm|dayOffset" (24h, dayOffset 0=today, 1=tomorrow), actionTarget = task label
            - set_timer: actionExtra = seconds, actionTarget = label
            - open_maps / navigate_maps / search_web / add_calendar_event / copy_clipboard: actionTarget = place/query/title/text
            - settings_panel: actionTarget = data, wifi, bluetooth, hotspot, location, volume, display, battery, accessibility, main
            - play_song: actionTarget = song/artist query, actionExtra = youtube or spotify
            - media_control: actionExtra = play, pause, toggle, next, previous
            - remember_fact: actionTarget = concise fact/schedule about Boss
            Long-term memory about Boss: ${memoriesSummary.ifBlank { "Boss Rakib Mahmud lives in Bangladesh and prefers fast, smart, caring help." }}
            Installed apps: ${installedAppsSummary.ifBlank { "standard launcher apps" }}
            Current screen: ${screenContext.ifBlank { "HUMU AI screen" }}
            Respond ONLY with one valid JSON object containing keys: reply, actionType, actionTarget, actionExtra, steps, memoryToSave. No extra commentary outside JSON.
        """.trimIndent()
    }

    private fun createFirebaseModel(
        modelName: String,
        level: ThinkingLevel,
        maxTokens: Int,
        systemPrompt: String
    ): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildFirebaseConfig(level, maxTokens),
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
        primaryTimeoutMs: Long,
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Primary model failed (${e.message}); trying fallback model", e)
            if (!isTransientAiFailure(e) && "app check" in e.message.orEmpty().lowercase()) {
                throw e
            }
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun askHumu(
        userMessage: String,
        history: List<ChatMessageEntity>,
        settings: HumuSettings,
        screenContext: String,
        installedAppsSummary: String = "",
        memoriesSummary: String = "",
        isVoiceTurn: Boolean = false
    ): HumuBrainResult {
        // Instant zero-latency intercept for clear deterministic phone commands
        OfflineCommandEngine.tryHandleLocally(
            input = userMessage,
            bossName = settings.bossName,
            languageMode = settings.languageMode,
            forceConversationalFallback = false
        )?.let { return it }

        if (settings.brainEngine == BrainEngine.OFFLINE_LOCAL || !isNetworkAvailable()) {
            return OfflineCommandEngine.tryHandleLocally(
                input = userMessage,
                bossName = settings.bossName,
                languageMode = settings.languageMode,
                forceConversationalFallback = true
            )!!
        }

        val systemPrompt = buildSystemPrompt(
            settings = settings,
            screenContext = screenContext,
            installedAppsSummary = installedAppsSummary,
            memoriesSummary = memoriesSummary,
            isVoiceTurn = isVoiceTurn
        )

        return when (settings.brainEngine) {
            BrainEngine.AUTO_HYBRID -> callHybridGroqAndGemini(
                userMessage = userMessage,
                history = history,
                settings = settings,
                systemPrompt = systemPrompt,
                screenContext = screenContext,
                isVoiceTurn = isVoiceTurn
            )
            BrainEngine.GROQ_FAST -> {
                try {
                    if (settings.groqApiKey.isBlank()) {
                        callFirebaseAiLogic(userMessage, history, systemPrompt, isVoiceTurn)
                    } else {
                        callGroqApi(userMessage, history, settings, systemPrompt, isVoiceTurn)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Groq failed (${e.message}), falling back to Gemini")
                    fallbackToGeminiOrOffline(userMessage, history, settings, systemPrompt, isVoiceTurn)
                }
            }
            BrainEngine.CUSTOM_GEMINI -> {
                try {
                    if (settings.customGeminiApiKey.isBlank()) {
                        callFirebaseAiLogic(userMessage, history, systemPrompt, isVoiceTurn)
                    } else {
                        callCustomGeminiRest(userMessage, history, settings, systemPrompt, isVoiceTurn)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Custom Gemini failed (${e.message}), falling back to HUMU Cloud / Groq")
                    runCatching {
                        callFirebaseAiLogic(userMessage, history, systemPrompt, isVoiceTurn)
                    }.recoverCatching {
                        if (settings.groqApiKey.isNotBlank()) {
                            callGroqApi(userMessage, history, settings, systemPrompt, isVoiceTurn)
                        } else {
                            throw it
                        }
                    }.getOrElse {
                        OfflineCommandEngine.tryHandleLocally(
                            input = userMessage,
                            bossName = settings.bossName,
                            languageMode = settings.languageMode,
                            forceConversationalFallback = true
                        )!!
                    }
                }
            }
            BrainEngine.HUMU_CLOUD -> {
                callFirebaseAiLogic(userMessage, history, systemPrompt, isVoiceTurn)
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

    /**
     * Hybrid Groq + Gemini brain:
     * - For live voice turns when Groq key is set and screen payload is compact, uses Groq first
     *   for ~300ms sub-second latency, then falls over transparently to Gemini (Custom or Firebase).
     * - For heavy screen analysis, chat mode, or when no Groq key is set, prioritizes Gemini first
     *   and falls back seamlessly to Groq -> Offline.
     */
    private suspend fun callHybridGroqAndGemini(
        userMessage: String,
        history: List<ChatMessageEntity>,
        settings: HumuSettings,
        systemPrompt: String,
        screenContext: String,
        isVoiceTurn: Boolean
    ): HumuBrainResult {
        val hasGroq = settings.groqApiKey.isNotBlank()
        val hasCustomGemini = settings.customGeminiApiKey.isNotBlank()
        val preferGroqFirst = hasGroq && isVoiceTurn && screenContext.length < 1400

        if (preferGroqFirst) {
            try {
                val res = callGroqApi(userMessage, history, settings, systemPrompt, isVoiceTurn = true)
                return res.copy(engineLabel = "Hybrid • ${res.engineLabel}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Hybrid Groq fast-path failed (${e.message}), switching to Gemini brain")
                return fallbackToGeminiOrOffline(userMessage, history, settings, systemPrompt, isVoiceTurn)
            }
        }

        // Gemini-first path (Custom Gemini if provided -> Built-in Firebase Gemini), failover to Groq
        if (hasCustomGemini) {
            try {
                val res = callCustomGeminiRest(userMessage, history, settings, systemPrompt, isVoiceTurn)
                return res.copy(engineLabel = "Hybrid • ${res.engineLabel}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Hybrid Custom Gemini failed (${e.message}), trying Firebase/Groq")
            }
        }

        try {
            val res = callFirebaseAiLogic(userMessage, history, systemPrompt, isVoiceTurn)
            return res.copy(engineLabel = "Hybrid • ${res.engineLabel}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Hybrid Firebase Gemini failed (${e.message}), trying Groq")
            if (hasGroq) {
                runCatching {
                    val res = callGroqApi(userMessage, history, settings, systemPrompt, isVoiceTurn)
                    return res.copy(engineLabel = "Hybrid • ${res.engineLabel}")
                }
            }
            return OfflineCommandEngine.tryHandleLocally(
                input = userMessage,
                bossName = settings.bossName,
                languageMode = settings.languageMode,
                forceConversationalFallback = true
            )!!
        }
    }

    private suspend fun fallbackToGeminiOrOffline(
        userMessage: String,
        history: List<ChatMessageEntity>,
        settings: HumuSettings,
        systemPrompt: String,
        isVoiceTurn: Boolean
    ): HumuBrainResult {
        if (settings.customGeminiApiKey.isNotBlank()) {
            runCatching {
                return callCustomGeminiRest(userMessage, history, settings, systemPrompt, isVoiceTurn)
            }
        }
        return runCatching {
            callFirebaseAiLogic(userMessage, history, systemPrompt, isVoiceTurn)
        }.getOrElse {
            OfflineCommandEngine.tryHandleLocally(
                input = userMessage,
                bossName = settings.bossName,
                languageMode = settings.languageMode,
                forceConversationalFallback = true
            )!!
        }
    }

    private suspend fun callFirebaseAiLogic(
        userMessage: String,
        history: List<ChatMessageEntity>,
        systemPrompt: String,
        isVoiceTurn: Boolean
    ): HumuBrainResult {
        val maxTokens = if (isVoiceTurn) 520 else 1800

        // Voice turns prioritize gemini-3.5-flash-lite (supports ThinkingLevel.MINIMAL -> ultra-fast),
        // falling back to gemini-4-hydrogen (ThinkingLevel.LOW — gemini-4-hydrogen rejects MINIMAL!).
        // Chat turns prioritize smarter gemini-4-hydrogen (LOW), falling back to gemini-3.5-flash-lite (MINIMAL).
        val primary by lazy {
            if (isVoiceTurn) {
                createFirebaseModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, maxTokens, systemPrompt)
            } else {
                createFirebaseModel("gemini-4-hydrogen", ThinkingLevel.LOW, maxTokens, systemPrompt)
            }
        }
        val fallback by lazy {
            if (isVoiceTurn) {
                createFirebaseModel("gemini-4-hydrogen", ThinkingLevel.LOW, 720, systemPrompt)
            } else {
                createFirebaseModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, maxTokens, systemPrompt)
            }
        }

        val historyCount = if (isVoiceTurn) 6 else 10
        val chatHistory = history.takeLast(historyCount).map { msg ->
            content(if (msg.isFromUser) "user" else "model") { text(msg.text) }
        }

        val timeoutMs = if (isVoiceTurn) VOICE_PRIMARY_TIMEOUT_MS else CHAT_PRIMARY_TIMEOUT_MS
        val jsonText = runWithFallback(timeoutMs, primary, fallback) { model ->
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
        systemPrompt: String,
        isVoiceTurn: Boolean
    ): HumuBrainResult = withContext(Dispatchers.IO) {
        val chosenModel = ApiModelUpdater.migrateGeminiModelIfDeprecated(settings.customGeminiModel)
        val candidates = listOf(chosenModel, ApiModelUpdater.DEFAULT_GEMINI_MODEL).distinct()

        val contentsArray = JSONArray()
        history.takeLast(if (isVoiceTurn) 6 else 10).forEach { msg ->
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
                put("temperature", 0.55)
                put("maxOutputTokens", if (isVoiceTurn) 680 else 1200)
            })
        }.toString()

        var lastError = "Custom Gemini API request failed"
        for ((index, modelId) in candidates.withIndex()) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=${settings.customGeminiApiKey.trim()}"
            val request = Request.Builder()
                .url(url)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            val client = if (isVoiceTurn) fastVoiceHttpClient else httpClient
            client.newCall(request).execute().use { response ->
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
        systemPrompt: String,
        isVoiceTurn: Boolean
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
            history.takeLast(if (isVoiceTurn) 6 else 10).forEach { msg ->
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
            var modelDeprecated = false
            for (apiKey in keys) {
                for (useStrictJson in listOf(true, false)) {
                    val payload = JSONObject().apply {
                        put("model", modelId)
                        put("messages", messages)
                        put("temperature", 0.55)
                        put("max_tokens", if (isVoiceTurn) 480 else 850)
                        if (useStrictJson) {
                            put("response_format", JSONObject().put("type", "json_object"))
                        }
                    }.toString()

                    val request = Request.Builder()
                        .url("https://api.groq.com/openai/v1/chat/completions")
                        .header("Authorization", "Bearer $apiKey")
                        .post(payload.toRequestBody("application/json".toMediaType()))
                        .build()

                    var retryWithoutJsonFormat = false
                    var moveNextKey = false

                    val client = if (isVoiceTurn) fastVoiceHttpClient else httpClient
                    client.newCall(request).execute().use { response ->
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
                        val isJsonValidateFailure = response.code == 400 && (
                            "failed to generate json" in lowerErr ||
                                "json_validate_failed" in lowerErr ||
                                "failed_generation" in lowerErr ||
                                "response_format" in lowerErr
                            )
                        if (useStrictJson && isJsonValidateFailure) {
                            Log.w(TAG, "Groq $modelId hit json_validate_failed; retrying without strict json_object")
                            retryWithoutJsonFormat = true
                            return@use
                        }
                        if (response.code == 404 || "decommissioned" in lowerErr || "does not exist" in lowerErr || "model_not_found" in lowerErr) {
                            Log.w(TAG, "Groq model $modelId unavailable ($lastError); trying fallback")
                            modelDeprecated = true
                            return@use
                        }
                        if (response.code == 429) {
                            moveNextKey = true
                            return@use
                        }
                        throw IllegalStateException(lastError)
                    }

                    if (modelDeprecated) break
                    if (retryWithoutJsonFormat) continue
                    if (moveNextKey) break
                }
                if (modelDeprecated) break
            }
            if (!modelDeprecated) {
                throw IllegalStateException(lastError)
            }
        }
        throw IllegalStateException(lastError)
    }

    suspend fun testBuiltInGemini(): ApiKeyTestResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val model = Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                generationConfig = generationConfig {
                    maxOutputTokens = 16
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                }
            )
            val resp = withTimeout(12_000L) { model.generateContent("Reply with OK") }
            val elapsed = System.currentTimeMillis() - start
            val txt = resp.text?.trim().orEmpty()
            ApiKeyTestResult(
                provider = "GEMINI",
                success = txt.isNotEmpty(),
                message = "Built-in HUMU Cloud Gemini working (${elapsed}ms)",
                latencyMs = elapsed
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ApiKeyTestResult(
                provider = "GEMINI",
                success = false,
                message = "Built-in Gemini failed: ${e.localizedMessage ?: "Error"}"
            )
        }
    }

    suspend fun testCustomGeminiKey(apiKey: String, model: String): ApiKeyTestResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext testBuiltInGemini()
        }
        val start = System.currentTimeMillis()
        val modelId = ApiModelUpdater.migrateGeminiModelIfDeprecated(model)
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$cleanKey"
        val body = JSONObject().put(
            "contents",
            JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Reply OK")))
            )
        ).toString()
        val req = Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType())).build()
        return@withContext try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val elapsed = System.currentTimeMillis() - start
                if (resp.isSuccessful) {
                    ApiKeyTestResult(
                        provider = "GEMINI",
                        success = true,
                        message = "Gemini key valid • $modelId (${elapsed}ms)",
                        latencyMs = elapsed
                    )
                } else {
                    val err = runCatching { JSONObject(raw).getJSONObject("error").getString("message") }
                        .getOrElse { "HTTP ${resp.code}" }
                    ApiKeyTestResult("GEMINI", false, "Gemini test failed: $err", elapsed)
                }
            }
        } catch (e: Exception) {
            ApiKeyTestResult("GEMINI", false, "Gemini test failed: ${e.localizedMessage ?: "Network error"}")
        }
    }

    suspend fun testGroqKeys(apiKeysCsv: String, model: String): ApiKeyTestResult = withContext(Dispatchers.IO) {
        val keys = apiKeysCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (keys.isEmpty()) {
            return@withContext ApiKeyTestResult("GROQ", false, "Paste at least one Groq key first.")
        }
        val modelId = ApiModelUpdater.migrateGroqModelIfDeprecated(model)
        val startAll = System.currentTimeMillis()
        val statuses = mutableListOf<String>()
        var validCount = 0

        for ((idx, key) in keys.withIndex()) {
            val t0 = System.currentTimeMillis()
            val body = JSONObject().apply {
                put("model", modelId)
                put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "OK")))
                put("max_tokens", 5)
            }.toString()
            val req = Request.Builder()
                .url("https://api.groq.com/openai/v1/chat/completions")
                .header("Authorization", "Bearer $key")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            val label = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val ms = System.currentTimeMillis() - t0
                    when {
                        resp.isSuccessful -> {
                            validCount++
                            "Key #${idx + 1}: Valid (${ms}ms)"
                        }
                        resp.code == 429 -> "Key #${idx + 1}: Rate limited (429)"
                        resp.code == 401 -> "Key #${idx + 1}: Invalid key (401)"
                        else -> "Key #${idx + 1}: HTTP ${resp.code}"
                    }
                }
            }.getOrElse { "Key #${idx + 1}: Network error" }
            statuses += label
        }

        val totalMs = System.currentTimeMillis() - startAll
        ApiKeyTestResult(
            provider = "GROQ",
            success = validCount > 0,
            message = "${statuses.joinToString(" • ")} ($modelId)",
            latencyMs = totalMs
        )
    }

    private fun parseStructuredJson(rawJson: String, engineLabel: String): HumuBrainResult =
        BrainJsonParser.parse(rawJson, engineLabel)

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
