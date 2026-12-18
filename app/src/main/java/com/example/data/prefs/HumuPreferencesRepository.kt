package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.ApiModelUpdater
import com.example.security.AndroidKeystoreSecretProtector
import com.example.security.KeyProtector
import com.example.security.SecretSanitizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "humu_settings")

enum class ThemeMode(val labelBn: String, val labelEn: String) {
    SYSTEM("সিস্টেম", "System"),
    DARK("ডার্ক", "Dark"),
    LIGHT("লাইট", "Light")
}

enum class LanguageMode(val label: String, val speechLocale: String) {
    BENGALI("বাংলা (BD)", "bn-BD"),
    ENGLISH("English", "en-US"),
    BILINGUAL("Auto (বাংলা + English)", "bn-BD")
}

enum class BrainEngine(val title: String, val shortLabel: String, val subtitle: String) {
    AUTO_HYBRID(
        "Auto - always the newest",
        "Auto - always the newest",
        "Gemini full brain + Groq fast voice (Whisper STT)"
    ),
    HUMU_CLOUD(
        "HUMU Cloud (Gemini)",
        "HUMU Cloud (Gemini)",
        "Built-in Gemini AI — no API key needed"
    ),
    CUSTOM_GEMINI(
        "Custom Gemini Key",
        "Custom Gemini Key",
        "Uses your personal Gemini API key"
    ),
    GROQ_FAST(
        "Groq Override (Backup Brain)",
        "Groq Override",
        "Optional override: use Groq Llama instead of Gemini"
    ),
    OFFLINE_LOCAL(
        "Offline Brain",
        "Offline Brain",
        "100% offline voice commands & local chat"
    )
}

enum class PersonalityMode(val label: String, val promptHint: String) {
    FRIENDLY("Friendly", "Talk like a warm, caring, close friend in natural everyday Bangladeshi Bengali or English."),
    PROFESSIONAL("Professional", "Be crisp, polite, smart, and efficient like a top personal executive assistant."),
    CHEERFUL("Cheerful", "Be upbeat, bright, cheerful, warm, and energetic in every reply."),
    CALM("Calm", "Be gentle, soothing, peaceful, patient, and reassuring."),
    GF_MODE("GF Mode", "Be deeply warm, sweet, affectionate, attentive, and loving like a caring companion for Boss Rakib, keeping everything natural and respectful.");

    companion object {
        fun fromStored(raw: String?): PersonalityMode = when (raw) {
            "CARING" -> GF_MODE
            "BESTIE" -> FRIENDLY
            "PLAYFUL" -> CHEERFUL
            else -> entries.firstOrNull { it.name == raw } ?: GF_MODE
        }
    }
}

enum class ResponseStyle(val label: String, val promptHint: String) {
    CONCISE("Short & Fast", "Keep every reply to 1 short punchy sentence."),
    BALANCED("Balanced", "Keep replies natural and concise (1-3 sentences)."),
    DETAILED("Detailed", "Give thorough, expressive answers (3-5 sentences).")
}

enum class FemaleVoicePreset(
    val title: String,
    val subtitle: String,
    val pitch: Float,
    val rate: Float
) {
    HUMU_WARM("HUMU Natural (Warm)", "Sweet, caring & clear Bengali female", 1.14f, 0.95f),
    ZEPHYR_BRIGHT("Zephyr (Bright)", "Crisp, cheerful & energetic female", 1.20f, 1.00f),
    NADIA_SOFT("Nadia (Soft & Calm)", "Gentle, soothing & relaxed female", 1.08f, 0.92f),
    TANIA_SMART("Tania (Fast & Smart)", "Sharp, expressive & quick response", 1.16f, 1.08f)
}

enum class GeminiFemaleVoice(
    val voiceId: String,
    val title: String,
    val subtitle: String
) {
    ZEPHYR("Zephyr", "Zephyr - Bright", "Bright, cheerful & crystal-clear female (Recommended)"),
    AOEDE("Aoede", "Aoede - Breezy", "Warm, caring & natural conversational female"),
    KORE("Kore", "Kore - Firm", "Clear, smart & confident assistant female"),
    LEDA("Leda", "Leda - Youthful", "Sweet, soft & friendly female"),
    AUTONOE("Autonoe", "Autonoe - Warm", "Lively, expressive & affectionate female"),
    CALLIRRHOE("Callirrhoe", "Callirrhoe - Easy-going", "Smooth, relaxed & natural female"),
    DESPINA("Despina", "Despina - Smooth", "Gentle, polite & melodic female"),
    SULAFAT("Sulafat", "Sulafat - Affectionate", "Deeply warm & caring companion female"),
    VINDEMIATRIX("Vindemiatrix", "Vindemiatrix - Calm", "Soothing, peaceful & soft female"),
    OFF("", "Google Online Female", "Streams Google online neural female voice")
}

enum class GeminiVoiceModel(
    val modelId: String,
    val title: String,
    val subtitle: String
) {
    GEMINI_AUTO(
        "auto",
        "Auto - always the newest",
        "Automatically picks the newest working Gemini natural female voice (Recommended)"
    ),
    GEMINI_3_1_FLASH_TTS(
        "gemini-3.1-flash-tts-preview",
        "Gemini 3.1 Flash TTS",
        "Latest natural human-like studio female voice"
    ),
    GEMINI_2_5_FLASH_TTS(
        "gemini-2.5-flash-preview-tts",
        "Gemini 2.5 Flash TTS",
        "Fast & expressive Bengali/English female voice"
    ),
    GEMINI_2_5_PRO_TTS(
        "gemini-2.5-pro-preview-tts",
        "Gemini 2.5 Pro TTS",
        "Rich expressive studio female narration"
    ),
    GOOGLE_ONLINE(
        "google-online-female",
        "Google Online Female",
        "Instant streaming Google online neural female voice"
    )
}

data class HumuSettings(
    val bossName: String = "Rakib Mahmud",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val languageMode: LanguageMode = LanguageMode.BENGALI,
    val brainEngine: BrainEngine = BrainEngine.AUTO_HYBRID,
    val personalityMode: PersonalityMode = PersonalityMode.GF_MODE,
    val responseStyle: ResponseStyle = ResponseStyle.BALANCED,
    val customGeminiApiKey: String = "",
    val customGeminiModel: String = ApiModelUpdater.DEFAULT_GEMINI_MODEL,
    val groqApiKey: String = "",
    val groqModel: String = ApiModelUpdater.DEFAULT_GROQ_MODEL,
    val customOpenAiBaseUrl: String = "",
    val requestTimeoutSec: Int = 15,
    val temperature: Float = 0.55f,
    val maxOutputTokens: Int = 850,
    val chatRetentionLimit: Int = 120,
    val notificationAllowlist: Set<String> = emptySet(),
    val geminiVoiceName: String = GeminiFemaleVoice.ZEPHYR.voiceId,
    val geminiVoiceModel: String = GeminiVoiceModel.GEMINI_AUTO.modelId,
    val humanVoiceInChat: Boolean = true,
    val ttsPitch: Float = 1.18f,
    val ttsRate: Float = 0.95f,
    val voiceVolume: Float = 0.92f,
    val selectedVoiceName: String = "",
    val autoSpeakReplies: Boolean = true,
    val autoListenOnOpen: Boolean = false,
    val heyHumuEnabled: Boolean = false,
    val checkInRemindersEnabled: Boolean = true
)

class HumuPreferencesRepository(
    private val context: Context,
    private val secretProtector: KeyProtector = AndroidKeystoreSecretProtector()
) {

    private object Keys {
        val BOSS_NAME = stringPreferencesKey("boss_name")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE_MODE = stringPreferencesKey("language_mode")
        val BRAIN_ENGINE = stringPreferencesKey("brain_engine")
        val PERSONALITY = stringPreferencesKey("personality_mode")
        val RESPONSE_STYLE = stringPreferencesKey("response_style")
        val CUSTOM_GEMINI_KEY = stringPreferencesKey("custom_gemini_key")
        val CUSTOM_GEMINI_MODEL = stringPreferencesKey("custom_gemini_model")
        val GROQ_KEY = stringPreferencesKey("groq_key")
        val GROQ_MODEL = stringPreferencesKey("groq_model")
        val CUSTOM_BASE_URL = stringPreferencesKey("custom_openai_base_url")
        val REQUEST_TIMEOUT_SEC = intPreferencesKey("request_timeout_sec")
        val MODEL_TEMPERATURE = floatPreferencesKey("model_temperature")
        val MAX_OUTPUT_TOKENS = intPreferencesKey("max_output_tokens")
        val CHAT_RETENTION_LIMIT = intPreferencesKey("chat_retention_limit")
        val NOTIFICATION_ALLOWLIST = stringPreferencesKey("notification_allowlist")
        val GEMINI_VOICE_NAME = stringPreferencesKey("gemini_voice_name")
        val GEMINI_VOICE_MODEL = stringPreferencesKey("gemini_voice_model")
        val HUMAN_VOICE_IN_CHAT = booleanPreferencesKey("human_voice_in_chat")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val VOICE_VOLUME = floatPreferencesKey("voice_volume")
        val SELECTED_VOICE = stringPreferencesKey("selected_voice")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val AUTO_LISTEN = booleanPreferencesKey("auto_listen")
        val HEY_HUMU = booleanPreferencesKey("hey_humu_enabled")
        val CHECKIN_REMINDERS = booleanPreferencesKey("checkin_reminders")
        val SPEED_95_MIGRATED = booleanPreferencesKey("speed_95_migrated")
        val HYBRID_BRAIN_MIGRATED = booleanPreferencesKey("hybrid_brain_migrated")
        val FEMALE_VOICE_AUTO_MIGRATED = booleanPreferencesKey("female_voice_auto_migrated")
    }

    val settingsFlow: Flow<HumuSettings> = context.dataStore.data.map { prefs ->
        val storedEngine = prefs[Keys.BRAIN_ENGINE]?.let { runCatching { BrainEngine.valueOf(it) }.getOrNull() }
        val resolvedEngine = when {
            storedEngine == BrainEngine.OFFLINE_LOCAL -> BrainEngine.OFFLINE_LOCAL
            prefs[Keys.HYBRID_BRAIN_MIGRATED] != true -> BrainEngine.AUTO_HYBRID
            else -> storedEngine ?: BrainEngine.AUTO_HYBRID
        }
        val voiceAutoMigrated = prefs[Keys.FEMALE_VOICE_AUTO_MIGRATED] == true
        val resolvedGeminiVoice = prefs[Keys.GEMINI_VOICE_NAME]?.takeIf {
            voiceAutoMigrated || it.isNotBlank()
        } ?: GeminiFemaleVoice.ZEPHYR.voiceId
        val resolvedVoiceModel = if (!voiceAutoMigrated) {
            GeminiVoiceModel.GEMINI_AUTO.modelId
        } else {
            prefs[Keys.GEMINI_VOICE_MODEL]?.takeIf { it.isNotBlank() }
                ?: GeminiVoiceModel.GEMINI_AUTO.modelId
        }
        val resolvedHumanVoice = if (!voiceAutoMigrated) {
            true
        } else {
            prefs[Keys.HUMAN_VOICE_IN_CHAT] ?: true
        }

        val allowlist = prefs[Keys.NOTIFICATION_ALLOWLIST]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()

        HumuSettings(
            bossName = prefs[Keys.BOSS_NAME]?.takeIf { it.isNotBlank() } ?: "Rakib Mahmud",
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            languageMode = prefs[Keys.LANGUAGE_MODE]?.let { runCatching { LanguageMode.valueOf(it) }.getOrNull() }
                ?: LanguageMode.BENGALI,
            brainEngine = resolvedEngine,
            personalityMode = PersonalityMode.fromStored(prefs[Keys.PERSONALITY]),
            responseStyle = prefs[Keys.RESPONSE_STYLE]?.let { runCatching { ResponseStyle.valueOf(it) }.getOrNull() }
                ?: ResponseStyle.BALANCED,
            customGeminiApiKey = SecretSanitizer.sanitizeApiKey(secretProtector.unprotect(prefs[Keys.CUSTOM_GEMINI_KEY].orEmpty())),
            customGeminiModel = ApiModelUpdater.migrateGeminiModelIfDeprecated(prefs[Keys.CUSTOM_GEMINI_MODEL] ?: ""),
            groqApiKey = SecretSanitizer.sanitizeCommaSeparatedKeys(secretProtector.unprotect(prefs[Keys.GROQ_KEY].orEmpty())),
            groqModel = ApiModelUpdater.migrateGroqModelIfDeprecated(prefs[Keys.GROQ_MODEL] ?: ""),
            customOpenAiBaseUrl = prefs[Keys.CUSTOM_BASE_URL].orEmpty(),
            requestTimeoutSec = (prefs[Keys.REQUEST_TIMEOUT_SEC] ?: 15).coerceIn(5, 60),
            temperature = (prefs[Keys.MODEL_TEMPERATURE] ?: 0.55f).coerceIn(0.0f, 1.2f),
            maxOutputTokens = (prefs[Keys.MAX_OUTPUT_TOKENS] ?: 850).coerceIn(128, 4096),
            chatRetentionLimit = (prefs[Keys.CHAT_RETENTION_LIMIT] ?: 120).coerceIn(0, 1000),
            notificationAllowlist = allowlist,
            geminiVoiceName = resolvedGeminiVoice,
            geminiVoiceModel = resolvedVoiceModel,
            humanVoiceInChat = resolvedHumanVoice,
            ttsPitch = prefs[Keys.TTS_PITCH] ?: 1.18f,
            ttsRate = run {
                val stored = prefs[Keys.TTS_RATE]
                val migrated = prefs[Keys.SPEED_95_MIGRATED] == true
                when {
                    stored == null -> 0.95f
                    !migrated && kotlin.math.abs(stored - 1.08f) < 0.01f -> 0.95f
                    else -> stored
                }
            },
            voiceVolume = prefs[Keys.VOICE_VOLUME] ?: 0.92f,
            selectedVoiceName = prefs[Keys.SELECTED_VOICE] ?: "",
            autoSpeakReplies = prefs[Keys.AUTO_SPEAK] ?: true,
            autoListenOnOpen = prefs[Keys.AUTO_LISTEN] ?: false,
            heyHumuEnabled = prefs[Keys.HEY_HUMU] ?: false,
            checkInRemindersEnabled = prefs[Keys.CHECKIN_REMINDERS] ?: true
        )
    }

    suspend fun migratePlaintextSecretsIfNeeded() {
        context.dataStore.edit { prefs ->
            val rawGemini = prefs[Keys.CUSTOM_GEMINI_KEY].orEmpty()
            if (rawGemini.isNotBlank() && !AndroidKeystoreSecretProtector.isEncryptedPayload(rawGemini)) {
                prefs[Keys.CUSTOM_GEMINI_KEY] = secretProtector.protect(SecretSanitizer.sanitizeApiKey(rawGemini))
            }
            val rawGroq = prefs[Keys.GROQ_KEY].orEmpty()
            if (rawGroq.isNotBlank() && !AndroidKeystoreSecretProtector.isEncryptedPayload(rawGroq)) {
                prefs[Keys.GROQ_KEY] = secretProtector.protect(SecretSanitizer.sanitizeCommaSeparatedKeys(rawGroq))
            }
        }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateLanguageMode(mode: LanguageMode) {
        context.dataStore.edit { it[Keys.LANGUAGE_MODE] = mode.name }
    }

    suspend fun updateBrainEngine(engine: BrainEngine) {
        context.dataStore.edit {
            it[Keys.BRAIN_ENGINE] = engine.name
            it[Keys.HYBRID_BRAIN_MIGRATED] = true
        }
    }

    suspend fun updatePersonality(personality: PersonalityMode) {
        context.dataStore.edit { it[Keys.PERSONALITY] = personality.name }
    }

    suspend fun updateResponseStyle(style: ResponseStyle) {
        context.dataStore.edit { it[Keys.RESPONSE_STYLE] = style.name }
    }

    suspend fun updateCustomGeminiConfig(apiKey: String, model: String) {
        val cleanKey = SecretSanitizer.sanitizeApiKey(apiKey)
        context.dataStore.edit {
            it[Keys.CUSTOM_GEMINI_KEY] = if (cleanKey.isEmpty()) "" else secretProtector.protect(cleanKey)
            it[Keys.CUSTOM_GEMINI_MODEL] = ApiModelUpdater.migrateGeminiModelIfDeprecated(model)
        }
    }

    suspend fun updateGroqConfig(apiKey: String, model: String) {
        val cleanKey = SecretSanitizer.sanitizeCommaSeparatedKeys(apiKey)
        context.dataStore.edit {
            it[Keys.GROQ_KEY] = if (cleanKey.isEmpty()) "" else secretProtector.protect(cleanKey)
            it[Keys.GROQ_MODEL] = ApiModelUpdater.migrateGroqModelIfDeprecated(model)
        }
    }

    suspend fun clearAllApiKeys() {
        context.dataStore.edit {
            it.remove(Keys.CUSTOM_GEMINI_KEY)
            it.remove(Keys.GROQ_KEY)
        }
    }

    suspend fun updateNetworkAndModelParams(
        baseUrl: String,
        timeoutSec: Int,
        temperature: Float,
        maxOutputTokens: Int
    ) {
        val cleanUrl = if (baseUrl.isBlank()) "" else {
            SecretSanitizer.validateHttpsBaseUrl(baseUrl) ?: ""
        }
        context.dataStore.edit {
            it[Keys.CUSTOM_BASE_URL] = cleanUrl
            it[Keys.REQUEST_TIMEOUT_SEC] = timeoutSec.coerceIn(5, 60)
            it[Keys.MODEL_TEMPERATURE] = temperature.coerceIn(0.0f, 1.2f)
            it[Keys.MAX_OUTPUT_TOKENS] = maxOutputTokens.coerceIn(128, 4096)
        }
    }

    suspend fun updateRetentionLimit(limit: Int) {
        context.dataStore.edit {
            it[Keys.CHAT_RETENTION_LIMIT] = limit.coerceIn(0, 1000)
        }
    }

    suspend fun updateNotificationAllowlist(packages: Set<String>) {
        context.dataStore.edit {
            it[Keys.NOTIFICATION_ALLOWLIST] = packages
                .map { pkg -> pkg.trim() }
                .filter { pkg -> pkg.isNotEmpty() }
                .sorted()
                .joinToString(",")
        }
    }

    suspend fun updateGeminiVoiceName(voiceId: String) {
        context.dataStore.edit {
            it[Keys.GEMINI_VOICE_NAME] = voiceId.trim()
            it[Keys.FEMALE_VOICE_AUTO_MIGRATED] = true
        }
    }

    suspend fun updateGeminiVoiceModel(modelId: String) {
        context.dataStore.edit {
            it[Keys.GEMINI_VOICE_MODEL] = modelId.trim()
            it[Keys.FEMALE_VOICE_AUTO_MIGRATED] = true
        }
    }

    suspend fun updateHumanVoiceInChat(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.HUMAN_VOICE_IN_CHAT] = enabled
            it[Keys.FEMALE_VOICE_AUTO_MIGRATED] = true
            if (enabled && it[Keys.GEMINI_VOICE_NAME].isNullOrBlank()) {
                it[Keys.GEMINI_VOICE_NAME] = GeminiFemaleVoice.ZEPHYR.voiceId
            }
            if (enabled && it[Keys.GEMINI_VOICE_MODEL] == GeminiVoiceModel.GOOGLE_ONLINE.modelId) {
                it[Keys.GEMINI_VOICE_MODEL] = GeminiVoiceModel.GEMINI_AUTO.modelId
            }
        }
    }

    suspend fun updateHeyHumuEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HEY_HUMU] = enabled }
    }

    suspend fun updateVoiceSettings(
        pitch: Float,
        rate: Float,
        volume: Float,
        voiceName: String,
        autoSpeak: Boolean,
        autoListen: Boolean
    ) {
        context.dataStore.edit {
            it[Keys.TTS_PITCH] = pitch.coerceIn(0.75f, 1.5f)
            it[Keys.TTS_RATE] = rate.coerceIn(0.75f, 1.6f)
            it[Keys.SPEED_95_MIGRATED] = true
            it[Keys.VOICE_VOLUME] = volume.coerceIn(0.1f, 1.0f)
            it[Keys.SELECTED_VOICE] = voiceName
            it[Keys.AUTO_SPEAK] = autoSpeak
            it[Keys.AUTO_LISTEN] = autoListen
            it[Keys.FEMALE_VOICE_AUTO_MIGRATED] = true
        }
    }

    suspend fun updateAutoListenOnOpen(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_LISTEN] = enabled }
    }

    suspend fun updateBossProfile(bossName: String, checkInReminders: Boolean) {
        context.dataStore.edit {
            it[Keys.BOSS_NAME] = bossName.trim().ifBlank { "Rakib Mahmud" }
            it[Keys.CHECKIN_REMINDERS] = checkInReminders
        }
    }
}
