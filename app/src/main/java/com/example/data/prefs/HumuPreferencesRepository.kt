package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.ApiModelUpdater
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

enum class BrainEngine(val title: String, val subtitle: String) {
    HUMU_CLOUD("HUMU Cloud (Gemini)", "Built-in Gemini AI — no API key needed"),
    CUSTOM_GEMINI("Custom Gemini Key", "Uses your personal Gemini API key"),
    GROQ_FAST("Groq Ultra-Fast", "Uses your Groq API key(s) (Llama 3.3 / 3.1)"),
    OFFLINE_LOCAL("Offline Brain", "100% offline voice commands & local chat")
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
    HUMU_WARM("HUMU Natural (Warm)", "Sweet, caring & clear Bengali female", 1.14f, 1.05f),
    ZEPHYR_BRIGHT("Zephyr (Bright)", "Crisp, cheerful & energetic female", 1.22f, 1.12f),
    NADIA_SOFT("Nadia (Soft & Calm)", "Gentle, soothing & relaxed female", 1.06f, 0.96f),
    TANIA_SMART("Tania (Fast & Smart)", "Sharp, expressive & quick response", 1.17f, 1.18f)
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
    OFF("", "Off - Google Online Female", "Streams Google online neural female voice")
}

enum class GeminiVoiceModel(
    val modelId: String,
    val title: String,
    val subtitle: String
) {
    GEMINI_3_1_FLASH_TTS("gemini-3.1-flash-tts-preview", "Gemini 3.1 Flash TTS", "Latest natural human-like studio female (Recommended)"),
    GEMINI_2_5_FLASH_TTS("gemini-2.5-flash-preview-tts", "Gemini 2.5 Flash TTS", "Fast & expressive Bengali/English female"),
    GEMINI_2_5_PRO_TTS("gemini-2.5-pro-preview-tts", "Gemini 2.5 Pro TTS", "Rich expressive studio female narration"),
    GOOGLE_ONLINE("google-online-female", "Google Online Female", "Instant streaming Google online neural female voice")
}

enum class ElevenLabsVoice(val voiceId: String, val displayName: String) {
    OFF("", "Off • Using Gemini / Google Online Female"),
    RACHEL("21m00Tcm4TlvDq8ikWAM", "Rachel • Warm Calm Female"),
    SARAH("EXAVITQu4vr4xnSDxMaL", "Sarah • Soft Expressive Female"),
    ARIA("9BWtsMINqrJLrRacOk9x", "Aria • Clear Bright Female"),
    CHARLOTTE("XB0fDUnXU5powFXDhCwa", "Charlotte • Smooth Natural Female"),
    BELLA("pFZP5JQG7iQjIQuC4Bku", "Lily • Gentle Caring Female"),
    EMILY("LcfcDJNUP1GQjkzn1xUU", "Emily • Sweet Young Female"),
    ELLI("MF3mGyEYCl7XYWbV9V6O", "Elli • Energetic Expressive Female")
}

data class HumuSettings(
    val bossName: String = "Rakib Mahmud",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val languageMode: LanguageMode = LanguageMode.BENGALI,
    val brainEngine: BrainEngine = BrainEngine.HUMU_CLOUD,
    val personalityMode: PersonalityMode = PersonalityMode.GF_MODE,
    val responseStyle: ResponseStyle = ResponseStyle.BALANCED,
    val customGeminiApiKey: String = "",
    val customGeminiModel: String = ApiModelUpdater.DEFAULT_GEMINI_MODEL,
    val groqApiKey: String = "",
    val groqModel: String = ApiModelUpdater.DEFAULT_GROQ_MODEL,
    val elevenLabsApiKey: String = "",
    val elevenLabsVoiceId: String = "",
    val elevenLabsModel: String = ApiModelUpdater.DEFAULT_ELEVENLABS_MODEL,
    val geminiVoiceName: String = GeminiFemaleVoice.ZEPHYR.voiceId,
    val geminiVoiceModel: String = GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId,
    val ttsPitch: Float = 1.18f,
    val ttsRate: Float = 0.95f,
    val voiceVolume: Float = 0.92f,
    val selectedVoiceName: String = "",
    val autoSpeakReplies: Boolean = true,
    val autoListenOnOpen: Boolean = false,
    val checkInRemindersEnabled: Boolean = true
)

class HumuPreferencesRepository(private val context: Context) {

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
        val ELEVENLABS_KEY = stringPreferencesKey("elevenlabs_key")
        val ELEVENLABS_VOICE = stringPreferencesKey("elevenlabs_voice")
        val ELEVENLABS_MODEL = stringPreferencesKey("elevenlabs_model")
        val GEMINI_VOICE_NAME = stringPreferencesKey("gemini_voice_name")
        val GEMINI_VOICE_MODEL = stringPreferencesKey("gemini_voice_model")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val VOICE_VOLUME = floatPreferencesKey("voice_volume")
        val SELECTED_VOICE = stringPreferencesKey("selected_voice")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val AUTO_LISTEN = booleanPreferencesKey("auto_listen")
        val CHECKIN_REMINDERS = booleanPreferencesKey("checkin_reminders")
        val SPEED_95_MIGRATED = booleanPreferencesKey("speed_95_migrated")
    }

    val settingsFlow: Flow<HumuSettings> = context.dataStore.data.map { prefs ->
        HumuSettings(
            bossName = prefs[Keys.BOSS_NAME]?.takeIf { it.isNotBlank() } ?: "Rakib Mahmud",
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            languageMode = prefs[Keys.LANGUAGE_MODE]?.let { runCatching { LanguageMode.valueOf(it) }.getOrNull() }
                ?: LanguageMode.BENGALI,
            brainEngine = prefs[Keys.BRAIN_ENGINE]?.let { runCatching { BrainEngine.valueOf(it) }.getOrNull() }
                ?: BrainEngine.HUMU_CLOUD,
            personalityMode = PersonalityMode.fromStored(prefs[Keys.PERSONALITY]),
            responseStyle = prefs[Keys.RESPONSE_STYLE]?.let { runCatching { ResponseStyle.valueOf(it) }.getOrNull() }
                ?: ResponseStyle.BALANCED,
            customGeminiApiKey = prefs[Keys.CUSTOM_GEMINI_KEY] ?: "",
            customGeminiModel = ApiModelUpdater.migrateGeminiModelIfDeprecated(prefs[Keys.CUSTOM_GEMINI_MODEL] ?: ""),
            groqApiKey = prefs[Keys.GROQ_KEY] ?: "",
            groqModel = ApiModelUpdater.migrateGroqModelIfDeprecated(prefs[Keys.GROQ_MODEL] ?: ""),
            elevenLabsApiKey = prefs[Keys.ELEVENLABS_KEY] ?: "",
            elevenLabsVoiceId = prefs[Keys.ELEVENLABS_VOICE] ?: "",
            elevenLabsModel = ApiModelUpdater.normalizeElevenLabsModel(prefs[Keys.ELEVENLABS_MODEL] ?: ""),
            geminiVoiceName = prefs[Keys.GEMINI_VOICE_NAME] ?: GeminiFemaleVoice.ZEPHYR.voiceId,
            geminiVoiceModel = prefs[Keys.GEMINI_VOICE_MODEL] ?: GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId,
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
            checkInRemindersEnabled = prefs[Keys.CHECKIN_REMINDERS] ?: true
        )
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateLanguageMode(mode: LanguageMode) {
        context.dataStore.edit { it[Keys.LANGUAGE_MODE] = mode.name }
    }

    suspend fun updateBrainEngine(engine: BrainEngine) {
        context.dataStore.edit { it[Keys.BRAIN_ENGINE] = engine.name }
    }

    suspend fun updatePersonality(personality: PersonalityMode) {
        context.dataStore.edit { it[Keys.PERSONALITY] = personality.name }
    }

    suspend fun updateResponseStyle(style: ResponseStyle) {
        context.dataStore.edit { it[Keys.RESPONSE_STYLE] = style.name }
    }

    suspend fun updateCustomGeminiConfig(apiKey: String, model: String) {
        context.dataStore.edit {
            it[Keys.CUSTOM_GEMINI_KEY] = apiKey.trim()
            it[Keys.CUSTOM_GEMINI_MODEL] = ApiModelUpdater.migrateGeminiModelIfDeprecated(model)
        }
    }

    suspend fun updateGroqConfig(apiKey: String, model: String) {
        context.dataStore.edit {
            it[Keys.GROQ_KEY] = apiKey.trim()
            it[Keys.GROQ_MODEL] = ApiModelUpdater.migrateGroqModelIfDeprecated(model)
        }
    }

    suspend fun updateElevenLabsConfig(
        apiKey: String,
        voiceId: String,
        model: String = ApiModelUpdater.DEFAULT_ELEVENLABS_MODEL
    ) {
        context.dataStore.edit {
            it[Keys.ELEVENLABS_KEY] = apiKey.trim()
            it[Keys.ELEVENLABS_VOICE] = voiceId.trim()
            it[Keys.ELEVENLABS_MODEL] = ApiModelUpdater.normalizeElevenLabsModel(model)
        }
    }

    suspend fun updateElevenLabsVoiceOnly(voiceId: String) {
        context.dataStore.edit { it[Keys.ELEVENLABS_VOICE] = voiceId.trim() }
    }

    suspend fun updateElevenLabsModelOnly(modelId: String) {
        context.dataStore.edit {
            it[Keys.ELEVENLABS_MODEL] = ApiModelUpdater.normalizeElevenLabsModel(modelId)
        }
    }

    suspend fun updateGeminiVoiceName(voiceId: String) {
        context.dataStore.edit { it[Keys.GEMINI_VOICE_NAME] = voiceId.trim() }
    }

    suspend fun updateGeminiVoiceModel(modelId: String) {
        context.dataStore.edit { it[Keys.GEMINI_VOICE_MODEL] = modelId.trim() }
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
