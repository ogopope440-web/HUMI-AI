package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Base64
import android.util.Log
import com.example.data.prefs.GeminiFemaleVoice
import com.example.data.prefs.GeminiVoiceModel
import com.example.data.prefs.LanguageMode
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import com.google.firebase.ai.type.Voice as GeminiAiVoice

data class VoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOnlineNeural: Boolean,
    val isFemaleLikely: Boolean = true
)

class HumuVoiceManager(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val assistantAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var cloudVoiceJob: Job? = null
    private var ttsReady = false
    private var pendingSpeech: Triple<String, LanguageMode, Long>? = null

    private val utteranceToken = AtomicLong(0L)
    private var activeCompletionToken = -1L
    private var onSpeechFinishedCallback: (() -> Unit)? = null

    private var cachedVoices: List<Voice> = emptyList()
    private var cachedBnVoice: Voice? = null
    private var cachedEnVoice: Voice? = null
    private var activeVoiceKey: String = ""
    private var lastCloudTtsError: String? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _activeSpokenText = MutableStateFlow("")
    val activeSpokenText: StateFlow<String> = _activeSpokenText.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _activeVoiceStatus = MutableStateFlow("")
    val activeVoiceStatus: StateFlow<String> = _activeVoiceStatus.asStateFlow()

    private var onFinalResultCallback: ((String) -> Unit)? = null
    private var onErrorCallback: ((Int, String) -> Unit)? = null

    private var currentPitch = 1.18f
    private var currentRate = 0.95f
    private var currentVolume = 0.92f
    private var currentLanguageMode = LanguageMode.BENGALI
    private var preferredVoiceName = ""
    private var geminiVoiceName = GeminiFemaleVoice.ZEPHYR.voiceId
    private var geminiVoiceModel = GeminiVoiceModel.GEMINI_AUTO.modelId
    private var humanVoiceInChat = true
    private var customGeminiApiKey = ""

    init {
        initTts()
    }

    private fun initTts(preferGoogleEngine: Boolean = true) {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                runCatching { tts?.setAudioAttributes(assistantAudioAttributes) }
                refreshVoices()
                applyVoiceConfig(
                    pitch = currentPitch,
                    rate = currentRate,
                    volume = currentVolume,
                    voiceName = preferredVoiceName,
                    languageMode = currentLanguageMode,
                    geminiVoice = geminiVoiceName,
                    geminiModel = geminiVoiceModel,
                    humanVoiceInChat = humanVoiceInChat,
                    customGeminiKey = customGeminiApiKey
                )
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        notifySpeechDone(utteranceId?.toLongOrNull())
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        notifySpeechDone(utteranceId?.toLongOrNull())
                    }
                })
                val queued = pendingSpeech
                pendingSpeech = null
                if (queued != null && queued.third == activeCompletionToken) {
                    mainHandler.post {
                        if (queued.third == activeCompletionToken) {
                            speakWithGoogleOnlineFemaleTts(queued.first, queued.second, queued.third)
                        }
                    }
                }
            } else if (preferGoogleEngine) {
                Log.w(TAG, "Google TTS bind failed ($status), falling back to default device TTS")
                runCatching { tts?.shutdown() }
                tts = null
                initTts(preferGoogleEngine = false)
            } else {
                Log.e(TAG, "TTS initialization failed with status $status")
                val queued = pendingSpeech
                pendingSpeech = null
                if (queued != null) {
                    notifySpeechDone(queued.third)
                }
            }
        }
        tts = if (preferGoogleEngine) {
            TextToSpeech(context.applicationContext, listener, GOOGLE_TTS_PACKAGE)
        } else {
            TextToSpeech(context.applicationContext, listener)
        }
    }

    private fun notifySpeechDone(token: Long?) {
        mainHandler.post {
            if (token != null && token != activeCompletionToken) return@post
            _isSpeaking.value = false
            _activeSpokenText.value = ""
            val cb = onSpeechFinishedCallback
            onSpeechFinishedCallback = null
            cb?.invoke()
        }
    }

    fun refreshVoices() {
        val engine = tts ?: return
        val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrElse { emptyList() }
        cachedVoices = voices
        cachedBnVoice = pickBestFemaleVoice(voices, Locale("bn", "BD"))
        cachedEnVoice = pickBestFemaleVoice(voices, Locale("en", "US"))

        var bnIndex = 1
        var enIndex = 1
        val femaleOnlyList = voices
            .filter { v ->
                val lang = v.locale.language.lowercase()
                (lang == "bn" || lang == "en") && !isLikelyMaleVoice(v)
            }
            .sortedWith(
                compareByDescending<Voice> { it.locale.language.equals("bn", ignoreCase = true) }
                    .thenByDescending { isLikelyFemaleVoice(it) }
                    .thenByDescending { it.isNetworkConnectionRequired }
                    .thenBy { isVoiceNotInstalled(it) }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )
            .map { v ->
                val female = isLikelyFemaleVoice(v)
                val langCode = v.locale.language.lowercase()
                val idx = if (langCode == "bn") bnIndex++ else enIndex++
                val genderHint = if (female) "Female #$idx" else "Female Voice #$idx"
                val networkHint = if (v.isNetworkConnectionRequired) "Online Neural" else "Google Female"
                val country = v.locale.country.ifBlank { langCode.uppercase() }
                VoiceOption(
                    name = v.name,
                    displayLabel = "${v.locale.displayLanguage} ($country) • $genderHint • $networkHint",
                    localeTag = v.locale.toLanguageTag(),
                    isOnlineNeural = v.isNetworkConnectionRequired,
                    isFemaleLikely = true
                )
            }
        _availableVoices.value = femaleOnlyList
    }

    fun applyVoiceConfig(
        pitch: Float,
        rate: Float,
        volume: Float,
        voiceName: String,
        languageMode: LanguageMode,
        geminiVoice: String = geminiVoiceName,
        geminiModel: String = geminiVoiceModel,
        humanVoiceInChat: Boolean = this.humanVoiceInChat,
        customGeminiKey: String = customGeminiApiKey
    ) {
        currentPitch = pitch
        currentRate = rate
        currentVolume = volume.coerceIn(0.1f, 1.0f)
        preferredVoiceName = voiceName
        currentLanguageMode = languageMode
        geminiVoiceName = geminiVoice.trim()
        geminiVoiceModel = geminiModel.trim().ifBlank { GeminiVoiceModel.GEMINI_AUTO.modelId }
        this.humanVoiceInChat = humanVoiceInChat
        customGeminiApiKey = customGeminiKey.trim()
        activeVoiceKey = ""

        val engine = tts ?: return
        if (!ttsReady) return

        engine.setSpeechRate(rate.coerceIn(0.75f, 1.6f))

        val targetLocale = when (languageMode) {
            LanguageMode.ENGLISH -> Locale("en", "US")
            LanguageMode.BENGALI, LanguageMode.BILINGUAL -> Locale("bn", "BD")
        }

        val allVoices = cachedVoices.ifEmpty {
            runCatching { engine.voices?.toList().orEmpty() }.getOrElse { emptyList() }.also { cachedVoices = it }
        }
        val chosen = if (voiceName.isNotBlank()) {
            allVoices.firstOrNull { it.name == voiceName && !isLikelyMaleVoice(it) }
        } else {
            null
        } ?: if (targetLocale.language == "bn") {
            cachedBnVoice ?: pickBestFemaleVoice(allVoices, targetLocale)
        } else {
            cachedEnVoice ?: pickBestFemaleVoice(allVoices, targetLocale)
        }

        if (chosen != null) {
            engine.voice = chosen
            activeVoiceKey = chosen.name
            engine.setPitch(effectiveFemalePitch(pitch, chosen))
        } else {
            engine.setPitch(maxOf(pitch, 1.28f).coerceIn(1.0f, 1.5f))
            val res = engine.setLanguage(targetLocale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale("bn", "IN"))
            }
        }
    }

    private fun pickBestFemaleVoice(voices: List<Voice>, targetLocale: Locale): Voice? {
        val onlineNow = isNetworkAvailable()
        val langVoices = voices.filter { it.locale.language.equals(targetLocale.language, ignoreCase = true) }
        val usableVoices = langVoices.filter { v ->
            !isLikelyMaleVoice(v) &&
                (!isVoiceNotInstalled(v) || (onlineNow && v.isNetworkConnectionRequired))
        }
        if (usableVoices.isEmpty()) {
            // Do NOT fall back to a confirmed male voice!
            return null
        }

        // Prioritize: confirmed female -> non-generic voice name -> online neural when online -> target country -> quality
        return usableVoices.sortedWith(
            compareByDescending<Voice> { isLikelyFemaleVoice(it) }
                .thenByDescending { !it.name.endsWith("-language", ignoreCase = true) }
                .thenByDescending { onlineNow && it.isNetworkConnectionRequired }
                .thenByDescending { !it.isNetworkConnectionRequired }
                .thenByDescending { it.locale.country.equals(targetLocale.country, ignoreCase = true) }
                .thenByDescending { it.quality }
        ).firstOrNull()
    }

    private fun isVoiceNotInstalled(voice: Voice): Boolean {
        val features = runCatching { voice.features }.getOrNull() ?: return false
        return features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
    }

    private fun effectiveFemalePitch(requestedPitch: Float, voice: Voice?): Float {
        val base = when {
            voice != null && isLikelyMaleVoice(voice) -> maxOf(requestedPitch, 1.40f)
            voice != null && isLikelyFemaleVoice(voice) -> requestedPitch.coerceAtLeast(1.06f)
            voice == null -> maxOf(requestedPitch, 1.32f)
            else -> maxOf(requestedPitch, 1.24f)
        }
        return base.coerceIn(0.95f, 1.5f)
    }

    private fun voiceSignalText(voice: Voice): String {
        val features = runCatching { voice.features?.joinToString(" ").orEmpty() }.getOrElse { "" }
        return "${voice.name} $features".lowercase()
    }

    private fun isLikelyMaleVoice(voice: Voice): Boolean =
        VoiceAudioHelper.isLikelyMaleVoiceSignal(voiceSignalText(voice))

    private fun isLikelyFemaleVoice(voice: Voice): Boolean =
        VoiceAudioHelper.isLikelyFemaleVoiceSignal(voiceSignalText(voice))

    fun previewSpecificDeviceVoice(
        sampleText: String,
        voiceName: String,
        pitch: Float,
        rate: Float,
        languageMode: LanguageMode
    ) {
        stopSpeaking()
        val engine = tts ?: return
        if (!ttsReady) return
        if (cachedVoices.isEmpty() || cachedBnVoice == null) {
            refreshVoices()
        }
        engine.setSpeechRate(rate.coerceIn(0.75f, 1.6f))
        val allVoices = cachedVoices.ifEmpty {
            runCatching { engine.voices?.toList().orEmpty() }.getOrElse { emptyList() }
        }
        val chosen = if (voiceName.isNotBlank()) {
            allVoices.firstOrNull { it.name == voiceName && !isLikelyMaleVoice(it) }
        } else {
            null
        }
        val resolved = chosen ?: run {
            val locale = if (languageMode == LanguageMode.ENGLISH) Locale("en", "US") else Locale("bn", "BD")
            pickBestFemaleVoice(allVoices, locale)
        }
        if (resolved != null) {
            engine.voice = resolved
            activeVoiceKey = resolved.name
            _activeVoiceStatus.value = "Previewing Female Voice (${resolved.name})"
        } else {
            _activeVoiceStatus.value = "Using Google Female tuning (no dedicated local female voice installed)"
        }
        engine.setPitch(effectiveFemalePitch(pitch, resolved))
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
            if (resolved?.isNetworkConnectionRequired == true) {
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "true")
            }
        }
        val token = utteranceToken.incrementAndGet()
        activeCompletionToken = token
        onSpeechFinishedCallback = null
        _activeSpokenText.value = sampleText
        _isSpeaking.value = true
        engine.speak(sampleText, TextToSpeech.QUEUE_FLUSH, params, token.toString())
    }

    fun previewGeminiFemaleVoice(
        sampleText: String,
        voiceName: String,
        languageMode: LanguageMode = currentLanguageMode
    ) {
        val clean = sanitizeForSpeech(sampleText)
        if (clean.isEmpty()) return
        stopSpeaking()
        val token = utteranceToken.incrementAndGet()
        activeCompletionToken = token
        onSpeechFinishedCallback = null
        _activeSpokenText.value = clean
        _isSpeaking.value = true

        if (voiceName.isBlank()) {
            speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
            return
        }

        cloudVoiceJob = scope.launch {
            val played = trySpeakWithGeminiFemaleVoice(clean, voiceName, languageMode, token)
            if (!played && activeCompletionToken == token) {
                withContext(Dispatchers.Main) {
                    if (activeCompletionToken == token) {
                        speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
                    }
                }
            }
        }
    }

    fun speak(
        text: String,
        languageMode: LanguageMode = currentLanguageMode,
        onCompleted: (() -> Unit)? = null
    ) {
        val clean = sanitizeForSpeech(text)
        if (clean.isEmpty()) {
            onCompleted?.invoke()
            return
        }

        stopSpeaking()
        val token = utteranceToken.incrementAndGet()
        activeCompletionToken = token
        onSpeechFinishedCallback = onCompleted
        _activeSpokenText.value = clean

        // 1. Human-like Gemini Studio Female Voice (Zephyr / Aoede / Kore / Leda / ...) when enabled & online
        if (
            humanVoiceInChat &&
            geminiVoiceName.isNotBlank() &&
            geminiVoiceModel != GeminiVoiceModel.GOOGLE_ONLINE.modelId &&
            isNetworkAvailable()
        ) {
            _isSpeaking.value = true
            cloudVoiceJob = scope.launch {
                val played = trySpeakWithGeminiFemaleVoice(clean, geminiVoiceName, languageMode, token)
                if (!played && activeCompletionToken == token) {
                    withContext(Dispatchers.Main) {
                        if (activeCompletionToken == token) {
                            speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
                        }
                    }
                }
            }
            return
        }

        // 2. Google Online Neural Female TTS (strictly filtered female, online voices preferred)
        speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
    }

    suspend fun checkCloudFemaleVoiceHealth(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safeVoice = geminiVoiceName.ifBlank { GeminiFemaleVoice.ZEPHYR.voiceId }
        val candidates = resolveGeminiTtsCandidates()

        if (customGeminiApiKey.isNotBlank()) {
            val restAudio = trySynthesizeGeminiRestAudio(
                text = "হ্যালো বস",
                apiKey = customGeminiApiKey,
                voiceName = safeVoice,
                ttsModels = candidates
            )
            if (restAudio != null) {
                return@withContext true to "Gemini Studio Female ($safeVoice • ${restAudio.third}) live"
            }
        }

        for (modelId in candidates) {
            val firebaseAudio = trySynthesizeFirebaseAiAudio("হ্যালো বস", safeVoice, modelId)
            if (firebaseAudio != null) {
                return@withContext true to "HUMU Cloud Female ($safeVoice • $modelId) live"
            }
        }

        val reason = lastCloudTtsError?.let { " ($it)" }.orEmpty()
        false to "Cloud studio voice unavailable$reason — using Google Female TTS"
    }

    private fun resolveGeminiTtsCandidates(): List<String> {
        val preferred = geminiVoiceModel.trim()
        return when {
            preferred.isBlank() ||
                preferred == GeminiVoiceModel.GEMINI_AUTO.modelId ||
                preferred == GeminiVoiceModel.GOOGLE_ONLINE.modelId -> listOf(
                GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId,
                GeminiVoiceModel.GEMINI_2_5_FLASH_TTS.modelId,
                GeminiVoiceModel.GEMINI_2_5_PRO_TTS.modelId
            )
            else -> listOf(
                preferred,
                GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId,
                GeminiVoiceModel.GEMINI_2_5_FLASH_TTS.modelId
            ).distinct()
        }
    }

    private fun sanitizeForSpeech(raw: String): String =
        VoiceAudioHelper.sanitizeForNaturalSpeech(raw)

    private fun speakWithGoogleOnlineFemaleTts(clean: String, languageMode: LanguageMode, token: Long) {
        val engine = tts
        if (engine == null) {
            notifySpeechDone(token)
            return
        }
        if (!ttsReady) {
            pendingSpeech = Triple(clean, languageMode, token)
            _isSpeaking.value = true
            return
        }

        // Lazy refresh in case Google TTS finished loading its neural voice list after onInit
        if (cachedVoices.isEmpty() || cachedBnVoice == null || cachedEnVoice == null) {
            refreshVoices()
        }

        val hasBengaliScript = clean.any { it in '\u0980'..'\u09FF' }
        val explicitFemale = if (preferredVoiceName.isNotBlank()) {
            cachedVoices.firstOrNull { it.name == preferredVoiceName && !isLikelyMaleVoice(it) }
        } else null

        val desiredVoice = explicitFemale ?: when {
            hasBengaliScript -> cachedBnVoice
            languageMode == LanguageMode.ENGLISH -> cachedEnVoice ?: cachedBnVoice
            else -> cachedBnVoice ?: cachedEnVoice
        }

        if (desiredVoice != null) {
            if (desiredVoice.name != activeVoiceKey) {
                engine.voice = desiredVoice
                activeVoiceKey = desiredVoice.name
            }
            val net = if (desiredVoice.isNetworkConnectionRequired) "Online Neural" else "Google Female"
            val cloudHint = lastCloudTtsError?.let { " • Studio note: $it" }.orEmpty()
            _activeVoiceStatus.value = "Speaking via $net (${desiredVoice.locale.toLanguageTag()})$cloudHint"
        } else {
            val fallbackLocale = if (hasBengaliScript || languageMode != LanguageMode.ENGLISH) {
                Locale("bn", "BD")
            } else {
                Locale("en", "US")
            }
            val langRes = engine.setLanguage(fallbackLocale)
            if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale("bn", "IN"))
            }
            _activeVoiceStatus.value =
                "No female device Bengali voice found — add a Gemini key or install Google Female voice"
        }

        engine.setPitch(effectiveFemalePitch(currentPitch, desiredVoice))
        engine.setSpeechRate(currentRate.coerceIn(0.75f, 1.6f))

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
            if (desiredVoice?.isNetworkConnectionRequired == true) {
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "true")
            }
        }
        _isSpeaking.value = true
        val res = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, params, token.toString())
        if (res == TextToSpeech.ERROR) {
            notifySpeechDone(token)
        }
    }

    private suspend fun trySpeakWithGeminiFemaleVoice(
        text: String,
        voiceName: String,
        languageMode: LanguageMode,
        token: Long
    ): Boolean {
        val safeVoice = voiceName.ifBlank { GeminiFemaleVoice.ZEPHYR.voiceId }
        val candidates = resolveGeminiTtsCandidates()
        lastCloudTtsError = null

        // 1. Try user's Custom Gemini REST key first if provided (works in ALL APK installs, no AppCheck needed)
        if (customGeminiApiKey.isNotBlank()) {
            val restAudio = trySynthesizeGeminiRestAudio(text, customGeminiApiKey, safeVoice, candidates)
            if (restAudio != null) {
                _activeVoiceStatus.value = "Gemini Studio Female • $safeVoice (${restAudio.third})"
                return playEncodedOrPcmAudio(restAudio.first, restAudio.second, text, languageMode, token)
            }
        }

        // 2. Built-in Firebase AI Logic TTS
        for (modelId in candidates) {
            val firebaseAudio = trySynthesizeFirebaseAiAudio(text, safeVoice, modelId)
            if (firebaseAudio != null) {
                _activeVoiceStatus.value = "Gemini Cloud Female • $safeVoice ($modelId)"
                return playEncodedOrPcmAudio(firebaseAudio.first, firebaseAudio.second, text, languageMode, token)
            }
        }

        return false
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun trySynthesizeFirebaseAiAudio(
        text: String,
        voiceName: String,
        modelId: String
    ): Pair<ByteArray, String>? {
        return try {
            val ttsModel = Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(GeminiAiVoice(voiceName))
                }
            )
            val response = withTimeout(15_000L) {
                ttsModel.generateContent(text)
            }
            val audioPart = response.inlineDataParts.firstOrNull {
                it.inlineData.isNotEmpty() && it.mimeType.startsWith("audio", ignoreCase = true)
            } ?: response.inlineDataParts.firstOrNull { it.inlineData.isNotEmpty() }

            if (audioPart != null) {
                audioPart.inlineData to audioPart.mimeType
            } else {
                lastCloudTtsError = "Empty audio from $modelId"
                Log.w(TAG, "Firebase AI TTS ($modelId) returned no audio part for voice=$voiceName")
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val rawMsg = e.message.orEmpty()
            lastCloudTtsError = when {
                "403" in rawMsg || "app check" in rawMsg.lowercase() -> "Add Gemini API key for Studio voice"
                "timeout" in rawMsg.lowercase() -> "Slow network timeout"
                else -> rawMsg.take(48).ifBlank { "Cloud TTS error" }
            }
            Log.w(TAG, "Firebase AI female TTS ($modelId) failed for $voiceName: $rawMsg")
            null
        }
    }

    private fun trySynthesizeGeminiRestAudio(
        text: String,
        apiKey: String,
        voiceName: String,
        ttsModels: List<String>
    ): Triple<ByteArray, String, String>? {
        val bodyJson = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", text))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put(
                                "prebuiltVoiceConfig",
                                JSONObject().put("voiceName", voiceName)
                            )
                        )
                    )
                }
            )
        }.toString()

        for (modelId in ttsModels) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=${apiKey.trim()}"
                val req = Request.Builder()
                    .url(url)
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errBody = resp.body?.string().orEmpty()
                        val errMsg = runCatching {
                            JSONObject(errBody).getJSONObject("error").getString("message")
                        }.getOrElse { "HTTP ${resp.code}" }
                        lastCloudTtsError = errMsg.take(56)
                        Log.w(TAG, "Gemini REST TTS ($modelId) HTTP ${resp.code}: $errMsg")
                        return@use
                    }
                    val raw = resp.body?.string().orEmpty()
                    val root = JSONObject(raw)
                    val parts = root.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                    for (i in 0 until parts.length()) {
                        val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                        val b64 = inline.optString("data", "")
                        val mime = inline.optString("mimeType", "audio/L16;codec=pcm;rate=24000")
                        if (b64.isNotBlank()) {
                            return Triple(Base64.decode(b64, Base64.DEFAULT), mime, modelId)
                        }
                    }
                }
            } catch (e: Exception) {
                lastCloudTtsError = e.message?.take(48)
                Log.w(TAG, "Gemini REST TTS ($modelId) exception: ${e.message}")
            }
        }
        return null
    }

    private fun playEncodedOrPcmAudio(
        rawBytes: ByteArray,
        mimeType: String?,
        fallbackText: String,
        languageMode: LanguageMode,
        token: Long
    ): Boolean {
        if (rawBytes.isEmpty()) return false
        if (activeCompletionToken != token) return true

        cleanupOldTempAudioFiles()
        val (playableBytes, ext) = VoiceAudioHelper.ensurePlayableAudio(rawBytes, mimeType)
        val tempFile = File(context.cacheDir, "humu_tts_${System.currentTimeMillis()}.$ext")
        tempFile.writeBytes(playableBytes)

        mainHandler.post {
            if (activeCompletionToken != token) {
                runCatching { tempFile.delete() }
                return@post
            }
            runCatching {
                mediaPlayer?.release()
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(assistantAudioAttributes)
                    setDataSource(tempFile.absolutePath)
                    setVolume(currentVolume, currentVolume)
                    setOnPreparedListener {
                        if (activeCompletionToken == token) {
                            _isSpeaking.value = true
                            val started = runCatching {
                                start()
                                if (abs(currentRate - 1.0f) >= 0.02f) {
                                    runCatching {
                                        playbackParams = playbackParams.setSpeed(currentRate.coerceIn(0.75f, 1.50f))
                                    }
                                }
                                true
                            }.getOrDefault(false)
                            if (!started) {
                                runCatching { tempFile.delete() }
                                speakWithGoogleOnlineFemaleTts(fallbackText, languageMode, token)
                            }
                        }
                    }
                    setOnCompletionListener {
                        runCatching { tempFile.delete() }
                        notifySpeechDone(token)
                    }
                    setOnErrorListener { _, _, _ ->
                        runCatching { tempFile.delete() }
                        if (activeCompletionToken == token) {
                            speakWithGoogleOnlineFemaleTts(fallbackText, languageMode, token)
                        } else {
                            notifySpeechDone(token)
                        }
                        true
                    }
                    prepareAsync()
                }
            }.onFailure {
                runCatching { tempFile.delete() }
                if (activeCompletionToken == token) {
                    speakWithGoogleOnlineFemaleTts(fallbackText, languageMode, token)
                } else {
                    notifySpeechDone(token)
                }
            }
        }
        return true
    }

    private fun cleanupOldTempAudioFiles() {
        runCatching {
            val cutoff = System.currentTimeMillis() - 120_000L
            context.cacheDir.listFiles { _, name -> name.startsWith("humu_tts_") }
                ?.filter { it.lastModified() < cutoff }
                ?.forEach { it.delete() }
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun stopSpeaking() {
        activeCompletionToken = -1L
        onSpeechFinishedCallback = null
        pendingSpeech = null
        cloudVoiceJob?.cancel()
        tts?.stop()
        runCatching {
            if (mediaPlayer?.isPlaying == true) mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _isSpeaking.value = false
        _activeSpokenText.value = ""
    }

    fun startListening(
        languageMode: LanguageMode,
        preferOffline: Boolean,
        stopCurrentSpeech: Boolean = true,
        onError: ((Int, String) -> Unit)? = null,
        onResult: (String) -> Unit
    ) {
        onFinalResultCallback = onResult
        onErrorCallback = onError
        _voiceError.value = null
        mainHandler.post {
            if (stopCurrentSpeech) {
                stopSpeaking()
            }
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                val msg = "Speech recognition service unavailable on this device."
                _voiceError.value = msg
                onErrorCallback?.invoke(-1, msg)
                return@post
            }

            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            _isListening.value = true
                            _partialTranscript.value = ""
                        }

                        override fun onBeginningOfSpeech() {}

                        override fun onRmsChanged(rmsdB: Float) {
                            _rmsLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        }

                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            _isListening.value = false
                            _rmsLevel.value = 0f
                        }

                        override fun onError(error: Int) {
                            _isListening.value = false
                            _rmsLevel.value = 0f
                            val msg = when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH -> "Kotha bujhte pari ni, abar bolun Boss."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Kono kotha shona jay ni."
                                SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission lagbe."
                                else -> "Voice recognition error ($error)."
                            }
                            if (onErrorCallback != null) {
                                onErrorCallback?.invoke(error, msg)
                            } else {
                                _voiceError.value = msg
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            _isListening.value = false
                            _rmsLevel.value = 0f
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                            val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                            val best = selectBestRecognitionMatch(matches, scores, languageMode)
                            _partialTranscript.value = best
                            if (best.isNotEmpty()) {
                                onFinalResultCallback?.invoke(best)
                            } else {
                                onErrorCallback?.invoke(SpeechRecognizer.ERROR_NO_MATCH, "")
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                .orEmpty()
                            if (partial.isNotBlank()) {
                                _partialTranscript.value = partial
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageMode.speechLocale)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageMode.speechLocale)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 400L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 350L)
                    if (preferOffline) {
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                }
                speechRecognizer?.startListening(intent)
                _isListening.value = true
            } catch (e: Exception) {
                Log.e(TAG, "Speech start failed", e)
                _isListening.value = false
                val msg = "Could not start voice listener."
                _voiceError.value = msg
                onErrorCallback?.invoke(-2, msg)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            onErrorCallback = null
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            _isListening.value = false
            _rmsLevel.value = 0f
        }
    }

    fun clearError() {
        _voiceError.value = null
    }

    fun setVoiceError(message: String?) {
        _voiceError.value = message
    }

    private fun selectBestRecognitionMatch(
        matches: List<String>,
        scores: FloatArray?,
        languageMode: LanguageMode
    ): String {
        val cleaned = matches.mapIndexedNotNull { idx, raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) null else idx to trimmed
        }
        if (cleaned.isEmpty()) return ""
        if (languageMode == LanguageMode.BENGALI) {
            val topScore = scores?.getOrNull(cleaned.first().first) ?: 1.0f
            val bnCandidate = cleaned.firstOrNull { (idx, candidate) ->
                val hasBn = candidate.any { it in '\u0980'..'\u09FF' }
                val score = scores?.getOrNull(idx) ?: topScore
                hasBn && (score < 0f || score >= topScore - 0.15f)
            }
            if (bnCandidate != null) return bnCandidate.second
        }
        return cleaned.first().second
    }

    fun release() {
        utteranceToken.incrementAndGet()
        activeCompletionToken = -1L
        onSpeechFinishedCallback = null
        pendingSpeech = null
        _activeSpokenText.value = ""
        cloudVoiceJob?.cancel()
        scope.cancel()
        mainHandler.post {
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
        runCatching {
            mediaPlayer?.release()
            mediaPlayer = null
        }
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }

    companion object {
        private const val TAG = "HumuVoiceManager"
        private const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"
    }
}
