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
import com.example.ai.ApiModelUpdater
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
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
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
    private var geminiVoiceModel = GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId
    private var customGeminiApiKey = ""
    private var elevenLabsKey = ""
    private var elevenLabsVoiceId = ""
    private var elevenLabsModelId = ApiModelUpdater.DEFAULT_ELEVENLABS_MODEL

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
                    customGeminiKey = customGeminiApiKey,
                    elevenApiKey = elevenLabsKey,
                    elevenVoice = elevenLabsVoiceId,
                    elevenModel = elevenLabsModelId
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
        customGeminiKey: String = customGeminiApiKey,
        elevenApiKey: String = elevenLabsKey,
        elevenVoice: String = elevenLabsVoiceId,
        elevenModel: String = elevenLabsModelId
    ) {
        currentPitch = pitch
        currentRate = rate
        currentVolume = volume.coerceIn(0.1f, 1.0f)
        preferredVoiceName = voiceName
        currentLanguageMode = languageMode
        geminiVoiceName = geminiVoice.trim()
        geminiVoiceModel = geminiModel.trim().ifBlank { GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId }
        customGeminiApiKey = customGeminiKey.trim()
        elevenLabsKey = elevenApiKey.trim()
        elevenLabsVoiceId = elevenVoice.trim()
        elevenLabsModelId = ApiModelUpdater.normalizeElevenLabsModel(elevenModel)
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
            engine.setPitch(maxOf(pitch, 1.22f).coerceIn(1.0f, 1.5f))
            val res = engine.setLanguage(targetLocale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale("bn", "IN"))
            }
        }
    }

    private fun pickBestFemaleVoice(voices: List<Voice>, targetLocale: Locale): Voice? {
        val langVoices = voices.filter { it.locale.language.equals(targetLocale.language, ignoreCase = true) }
        val pool = if (langVoices.isNotEmpty()) langVoices else voices.filter { it.locale.language == "en" }
        if (pool.isEmpty()) return null

        // Never pick a confirmed male voice when any female/non-male voice exists
        val nonMale = pool.filterNot { isLikelyMaleVoice(it) }
        val searchPool = if (nonMale.isNotEmpty()) nonMale else pool

        // Strictly prioritize: confirmed female -> ONLINE neural network voice -> target country -> quality
        return searchPool.sortedWith(
            compareByDescending<Voice> { isLikelyFemaleVoice(it) }
                .thenByDescending { it.isNetworkConnectionRequired }
                .thenByDescending { it.locale.country.equals(targetLocale.country, ignoreCase = true) }
                .thenByDescending { it.quality }
        ).firstOrNull()
    }

    private fun effectiveFemalePitch(requestedPitch: Float, voice: Voice?): Float {
        val base = when {
            voice != null && isLikelyMaleVoice(voice) -> maxOf(requestedPitch, 1.35f)
            voice != null && isLikelyFemaleVoice(voice) -> requestedPitch.coerceAtLeast(1.05f)
            else -> maxOf(requestedPitch, 1.22f)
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
        }
        engine.setPitch(effectiveFemalePitch(pitch, resolved))
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
        }
        val token = utteranceToken.incrementAndGet()
        activeCompletionToken = token
        onSpeechFinishedCallback = null
        _activeSpokenText.value = sampleText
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
            val played = trySpeakWithGeminiFemaleVoice(clean, voiceName, token)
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

        // 1. ElevenLabs Female Voice (highest priority if configured)
        if (elevenLabsKey.isNotBlank() && elevenLabsVoiceId.isNotBlank()) {
            _isSpeaking.value = true
            cloudVoiceJob = scope.launch {
                val played = trySpeakWithElevenLabs(clean, elevenLabsKey, elevenLabsVoiceId, token)
                if (!played && activeCompletionToken == token) {
                    val geminiPlayed = if (
                        geminiVoiceName.isNotBlank() &&
                        geminiVoiceModel != GeminiVoiceModel.GOOGLE_ONLINE.modelId &&
                        isNetworkAvailable()
                    ) {
                        trySpeakWithGeminiFemaleVoice(clean, geminiVoiceName, token)
                    } else false
                    if (!geminiPlayed && activeCompletionToken == token) {
                        withContext(Dispatchers.Main) {
                            if (activeCompletionToken == token) {
                                speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
                            }
                        }
                    }
                }
            }
            return
        }

        // 2. Gemini Native Studio Female Voice (Zephyr / Aoede / Kore / Leda / ...) when online
        if (
            geminiVoiceName.isNotBlank() &&
            geminiVoiceModel != GeminiVoiceModel.GOOGLE_ONLINE.modelId &&
            isNetworkAvailable()
        ) {
            _isSpeaking.value = true
            cloudVoiceJob = scope.launch {
                val played = trySpeakWithGeminiFemaleVoice(clean, geminiVoiceName, token)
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

        // 3. Google Online Neural Female TTS (strictly filtered female, online voices preferred)
        speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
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

        val hasBengaliScript = clean.any { it in '\u0980'..'\u09FF' }
        val explicitFemale = if (preferredVoiceName.isNotBlank()) {
            cachedVoices.firstOrNull { it.name == preferredVoiceName && !isLikelyMaleVoice(it) }
        } else null

        val desiredVoice = explicitFemale ?: when {
            hasBengaliScript -> cachedBnVoice ?: cachedEnVoice
            languageMode == LanguageMode.ENGLISH -> cachedEnVoice ?: cachedBnVoice
            else -> cachedBnVoice ?: cachedEnVoice
        }

        if (desiredVoice != null && desiredVoice.name != activeVoiceKey) {
            engine.voice = desiredVoice
            activeVoiceKey = desiredVoice.name
        }

        _activeVoiceStatus.value = if (desiredVoice != null) {
            val net = if (desiredVoice.isNetworkConnectionRequired) "Online Neural" else "Google Female"
            "Speaking via $net (${desiredVoice.locale.toLanguageTag()})"
        } else {
            "Speaking via Google Female TTS"
        }

        engine.setPitch(effectiveFemalePitch(currentPitch, desiredVoice))
        engine.setSpeechRate(currentRate.coerceIn(0.75f, 1.6f))

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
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
        token: Long
    ): Boolean {
        val safeVoice = voiceName.ifBlank { GeminiFemaleVoice.ZEPHYR.voiceId }
        val preferred = geminiVoiceModel.takeIf { it != GeminiVoiceModel.GOOGLE_ONLINE.modelId }
            ?: GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId

        // Try user's Custom Gemini REST key first if provided
        if (customGeminiApiKey.isNotBlank()) {
            val restCandidates = listOf(preferred, "gemini-2.5-flash-preview-tts", "gemini-3.1-flash-tts-preview").distinct()
            val restAudio = trySynthesizeGeminiRestAudio(text, customGeminiApiKey, safeVoice, restCandidates)
            if (restAudio != null) {
                _activeVoiceStatus.value = "Gemini Studio Female • $safeVoice (${restAudio.third})"
                return playEncodedOrPcmAudio(restAudio.first, restAudio.second, token)
            }
        }
        // Built-in Firebase AI Logic TTS (try preferred model then fallback model)
        val firebaseCandidates = listOf(preferred, "gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts").distinct()
        for (modelId in firebaseCandidates) {
            val firebaseAudio = trySynthesizeFirebaseAiAudio(text, safeVoice, modelId)
            if (firebaseAudio != null) {
                _activeVoiceStatus.value = "Gemini Cloud Female • $safeVoice ($modelId)"
                return playEncodedOrPcmAudio(firebaseAudio.first, firebaseAudio.second, token)
            }
        }
        _activeVoiceStatus.value = "Fallback to Google Online Female TTS"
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
            val response = withTimeout(11_000L) {
                ttsModel.generateContent(text)
            }
            val audioPart = response.inlineDataParts.firstOrNull {
                it.inlineData.isNotEmpty() && it.mimeType.startsWith("audio", ignoreCase = true)
            } ?: response.inlineDataParts.firstOrNull { it.inlineData.isNotEmpty() }

            if (audioPart != null) {
                audioPart.inlineData to audioPart.mimeType
            } else {
                Log.w(TAG, "Firebase AI TTS ($modelId) returned no audio part for voice=$voiceName")
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firebase AI female TTS ($modelId) failed for $voiceName: ${e.message}")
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
                        Log.w(TAG, "Gemini REST TTS ($modelId) HTTP ${resp.code}")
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
                Log.w(TAG, "Gemini REST TTS ($modelId) exception: ${e.message}")
            }
        }
        return null
    }

    private fun trySpeakWithElevenLabs(text: String, apiKey: String, voiceId: String, token: Long): Boolean {
        return try {
            val payload = JSONObject().apply {
                put("text", text)
                put("model_id", elevenLabsModelId.ifBlank { ApiModelUpdater.DEFAULT_ELEVENLABS_MODEL })
                put("voice_settings", JSONObject().apply {
                    put("stability", 0.45)
                    put("similarity_boost", 0.78)
                })
            }.toString()

            val request = Request.Builder()
                .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?optimize_streaming_latency=3&output_format=mp3_22050_32")
                .header("xi-api-key", apiKey.trim())
                .header("Accept", "audio/mpeg")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false
                val bytes = response.body?.bytes() ?: return false
                _activeVoiceStatus.value = "ElevenLabs Female • ${elevenLabsModelId.ifBlank { ApiModelUpdater.DEFAULT_ELEVENLABS_MODEL }}"
                playEncodedOrPcmAudio(bytes, "audio/mpeg", token)
            }
        } catch (e: Exception) {
            Log.w(TAG, "ElevenLabs TTS failed, falling back", e)
            false
        }
    }

    private fun playEncodedOrPcmAudio(rawBytes: ByteArray, mimeType: String?, token: Long): Boolean {
        if (rawBytes.isEmpty()) return false
        if (activeCompletionToken != token) return true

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
                            runCatching {
                                playbackParams = playbackParams.setSpeed(currentRate.coerceIn(0.75f, 1.50f))
                            }
                            start()
                        }
                    }
                    setOnCompletionListener {
                        runCatching { tempFile.delete() }
                        notifySpeechDone(token)
                    }
                    setOnErrorListener { _, _, _ ->
                        runCatching { tempFile.delete() }
                        notifySpeechDone(token)
                        true
                    }
                    prepareAsync()
                }
            }.onFailure {
                runCatching { tempFile.delete() }
                notifySpeechDone(token)
            }
        }
        return true
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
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
        onError: ((Int, String) -> Unit)? = null,
        onResult: (String) -> Unit
    ) {
        onFinalResultCallback = onResult
        onErrorCallback = onError
        _voiceError.value = null
        mainHandler.post {
            stopSpeaking()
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
                    // Balanced crisp end-of-speech thresholds: catches full Bengali sentences without slow lag
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 850L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 550L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 450L)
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
