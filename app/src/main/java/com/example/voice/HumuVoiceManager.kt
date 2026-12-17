package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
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
import com.example.security.SecretSanitizer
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
import okhttp3.ConnectionPool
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
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null

    private val httpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val assistantAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var speechRecognizer: SpeechRecognizer? = null
    private val fastWhisperRecognizer = FastWhisperRecognizer(scope)
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var cloudVoiceJob: Job? = null
    private var ttsReady = false
    private var pendingSpeech: Triple<String, LanguageMode, Long>? = null

    private val utteranceToken = AtomicLong(0L)
    @Volatile
    private var activeCompletionToken = -1L
    private var onSpeechFinishedCallback: (() -> Unit)? = null

    private var cachedVoices: List<Voice> = emptyList()
    private var cachedBnVoice: Voice? = null
    private var cachedEnVoice: Voice? = null
    private var activeVoiceKey: String = ""
    private var lastCloudTtsError: String? = null
    @Volatile
    private var lastWorkingCloudTtsModel: String? = null
    @Volatile
    private var cloudTtsCooldownUntilMs: Long = 0L

    // Pause / Resume / Replay tracking
    private var lastCompletedText: String = ""
    private var lastCompletedLang: LanguageMode = LanguageMode.BENGALI
    private var currentSpeechChunks: List<String> = emptyList()
    private var currentChunkIndex: Int = 0
    private var currentSpeechLanguage: LanguageMode = LanguageMode.BENGALI
    private var activeMediaTempFile: File? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _canReplay = MutableStateFlow(false)
    val canReplay: StateFlow<Boolean> = _canReplay.asStateFlow()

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
    private var groqVoiceKeysCsv = ""
    private var customOpenAiBaseUrl = ""

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                mainHandler.post { stopSpeaking() }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                mainHandler.post {
                    if (_isSpeaking.value && !_isPaused.value) {
                        pauseSpeaking()
                    }
                }
            }
        }
    }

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
                        _isPaused.value = false
                    }

                    override fun onDone(utteranceId: String?) {
                        if (_isPaused.value) return
                        val parts = utteranceId?.split(":")
                        val token = parts?.getOrNull(0)?.toLongOrNull() ?: return
                        val chunkIdx = parts.getOrNull(1)?.toIntOrNull() ?: 0
                        mainHandler.post {
                            if (token != activeCompletionToken || _isPaused.value) return@post
                            val nextIdx = chunkIdx + 1
                            if (nextIdx < currentSpeechChunks.size) {
                                currentChunkIndex = nextIdx
                                speakChunkWithTts(token, nextIdx)
                            } else {
                                notifySpeechDone(token)
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val token = utteranceId?.substringBefore(":")?.toLongOrNull()
                        notifySpeechDone(token)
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

    private fun acquireAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(assistantAudioAttributes)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
                .build()
                .also { audioFocusRequest = it }
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { req -> runCatching { am.abandonAudioFocusRequest(req) } }
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(audioFocusChangeListener) }
        }
    }

    private fun notifySpeechDone(token: Long?) {
        mainHandler.post {
            if (token != null && token != activeCompletionToken) return@post
            abandonAudioFocus()
            _isSpeaking.value = false
            _isPaused.value = false
            _activeSpokenText.value = ""
            currentSpeechChunks = emptyList()
            currentChunkIndex = 0
            activeMediaTempFile?.let { f -> runCatching { f.delete() } }
            activeMediaTempFile = null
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
        customGeminiKey: String = customGeminiApiKey,
        groqKeysCsv: String = groqVoiceKeysCsv,
        customBaseUrl: String = customOpenAiBaseUrl
    ) {
        currentPitch = pitch
        currentRate = rate
        currentVolume = volume.coerceIn(0.1f, 1.0f)
        preferredVoiceName = voiceName
        currentLanguageMode = languageMode
        geminiVoiceName = geminiVoice.trim()
        val normalizedModel = geminiModel.trim().ifBlank { GeminiVoiceModel.GEMINI_AUTO.modelId }
        val normalizedGeminiKey = SecretSanitizer.sanitizeApiKey(customGeminiKey)
        if (normalizedGeminiKey != customGeminiApiKey || normalizedModel != geminiVoiceModel) {
            cloudTtsCooldownUntilMs = 0L
            lastWorkingCloudTtsModel = null
        }
        geminiVoiceModel = normalizedModel
        this.humanVoiceInChat = humanVoiceInChat
        customGeminiApiKey = normalizedGeminiKey
        groqVoiceKeysCsv = SecretSanitizer.sanitizeCommaSeparatedKeys(groqKeysCsv)
        customOpenAiBaseUrl = customBaseUrl.trim()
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
        if (usableVoices.isEmpty()) return null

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
        stopListeningSync()
        val engine = tts ?: return
        if (!ttsReady) return
        if (cachedVoices.isEmpty() || cachedBnVoice == null) {
            refreshVoices()
        }
        acquireAudioFocus()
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
            _activeVoiceStatus.value = "Using Google Female tuning"
        }
        engine.setPitch(effectiveFemalePitch(pitch, resolved))
        val token = utteranceToken.incrementAndGet()
        activeCompletionToken = token
        onSpeechFinishedCallback = null
        lastCompletedText = sampleText
        lastCompletedLang = languageMode
        _canReplay.value = true
        _activeSpokenText.value = sampleText
        _isSpeaking.value = true
        _isPaused.value = false
        currentSpeechChunks = listOf(sampleText)
        currentChunkIndex = 0
        currentSpeechLanguage = languageMode
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
            if (resolved?.isNetworkConnectionRequired == true) {
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "true")
            }
        }
        engine.speak(sampleText, TextToSpeech.QUEUE_FLUSH, params, "$token:0")
    }

    fun previewGeminiFemaleVoice(
        sampleText: String,
        voiceName: String,
        languageMode: LanguageMode = currentLanguageMode
    ) {
        val clean = sanitizeForSpeech(sampleText)
        if (clean.isEmpty()) return
        stopSpeaking()
        stopListeningSync()
        acquireAudioFocus()
        val token = utteranceToken.incrementAndGet()
        activeCompletionToken = token
        onSpeechFinishedCallback = null
        lastCompletedText = clean
        lastCompletedLang = languageMode
        _canReplay.value = true
        _activeSpokenText.value = clean
        _isSpeaking.value = true
        _isPaused.value = false

        if (voiceName.isBlank()) {
            speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
            return
        }

        cloudTtsCooldownUntilMs = 0L
        cloudVoiceJob = scope.launch {
            val played = trySpeakWithGeminiFemaleVoice(
                text = clean,
                voiceName = voiceName,
                languageMode = languageMode,
                token = token,
                bypassCooldown = true
            )
            if (!played && activeCompletionToken == token) {
                withContext(Dispatchers.Main) {
                    if (activeCompletionToken == token) {
                        speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
                    }
                }
            }
        }
    }

    fun preconnectVoice() {
        if (groqVoiceKeysCsv.isNotBlank()) {
            fastWhisperRecognizer.preconnect(customOpenAiBaseUrl)
        }
    }

    fun speak(
        text: String,
        languageMode: LanguageMode = currentLanguageMode,
        forLiveCall: Boolean = false,
        onCompleted: (() -> Unit)? = null
    ) {
        val clean = sanitizeForSpeech(text)
        if (clean.isEmpty()) {
            onCompleted?.invoke()
            return
        }

        // Strict half-duplex guard: stop STT before TTS starts so speaker output never loops back
        stopListeningSync()
        stopSpeaking()
        acquireAudioFocus()

        val token = utteranceToken.incrementAndGet()
        activeCompletionToken = token
        onSpeechFinishedCallback = onCompleted
        lastCompletedText = clean
        lastCompletedLang = languageMode
        _canReplay.value = true
        _activeSpokenText.value = clean
        _isPaused.value = false

        // In active Live Call with Auto voice model, stream Google Online Female Neural TTS
        // immediately (< 120ms startup) instead of waiting 1.5-3s for non-streaming cloud audio synthesis.
        val preferStreamingFemaleForLive = forLiveCall &&
            (geminiVoiceModel.isBlank() || geminiVoiceModel == GeminiVoiceModel.GEMINI_AUTO.modelId)

        val now = System.currentTimeMillis()
        if (
            !preferStreamingFemaleForLive &&
            humanVoiceInChat &&
            geminiVoiceName.isNotBlank() &&
            geminiVoiceModel != GeminiVoiceModel.GOOGLE_ONLINE.modelId &&
            now >= cloudTtsCooldownUntilMs &&
            isNetworkAvailable()
        ) {
            _isSpeaking.value = true
            cloudVoiceJob = scope.launch {
                val played = trySpeakWithGeminiFemaleVoice(
                    text = clean,
                    voiceName = geminiVoiceName,
                    languageMode = languageMode,
                    token = token,
                    bypassCooldown = false
                )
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

        speakWithGoogleOnlineFemaleTts(clean, languageMode, token)
    }

    fun pauseSpeaking() {
        mainHandler.post {
            if (!_isSpeaking.value || _isPaused.value) return@post
            _isPaused.value = true
            val player = mediaPlayer
            if (player != null) {
                runCatching {
                    if (player.isPlaying) {
                        player.pause()
                    }
                }
            } else {
                tts?.stop()
            }
        }
    }

    fun resumeSpeaking() {
        mainHandler.post {
            if (!_isSpeaking.value || !_isPaused.value) return@post
            stopListeningSync()
            acquireAudioFocus()
            _isPaused.value = false
            val player = mediaPlayer
            if (player != null) {
                runCatching { player.start() }.onFailure { stopSpeaking() }
            } else if (currentSpeechChunks.isNotEmpty()) {
                val token = activeCompletionToken
                if (token >= 0L) {
                    speakChunkWithTts(token, currentChunkIndex.coerceIn(0, currentSpeechChunks.lastIndex))
                }
            }
        }
    }

    fun replayLastSpeech() {
        val text = lastCompletedText
        if (text.isBlank()) return
        speak(text, lastCompletedLang)
    }

    suspend fun checkCloudFemaleVoiceHealth(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        cloudTtsCooldownUntilMs = 0L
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
                lastWorkingCloudTtsModel = restAudio.third
                return@withContext true to "Gemini Studio Female ($safeVoice • ${restAudio.third}) live"
            }
        }

        for (modelId in candidates.take(2)) {
            val firebaseAudio = trySynthesizeFirebaseAiAudio("হ্যালো বস", safeVoice, modelId, timeoutMs = 5_500L)
            if (firebaseAudio != null) {
                lastWorkingCloudTtsModel = modelId
                return@withContext true to "HUMU Cloud Female ($safeVoice • $modelId) live"
            }
        }

        val reason = lastCloudTtsError?.let { " (${SecretSanitizer.redactSecrets(it)})" }.orEmpty()
        false to "Cloud studio voice unavailable$reason — using Google Female TTS"
    }

    private fun resolveGeminiTtsCandidates(): List<String> {
        val preferred = geminiVoiceModel.trim()
        val cached = lastWorkingCloudTtsModel?.takeIf { it.isNotBlank() }
        val defaults = listOfNotNull(
            cached,
            GeminiVoiceModel.GEMINI_2_5_FLASH_TTS.modelId,
            GeminiVoiceModel.GEMINI_3_1_FLASH_TTS.modelId
        )
        return when {
            preferred.isBlank() ||
                preferred == GeminiVoiceModel.GEMINI_AUTO.modelId ||
                preferred == GeminiVoiceModel.GOOGLE_ONLINE.modelId -> defaults.distinct()
            else -> (listOfNotNull(preferred, cached) + defaults).distinct()
        }
    }

    private fun sanitizeForSpeech(raw: String): String =
        VoiceAudioHelper.sanitizeForNaturalSpeech(raw)

    private fun splitIntoSpeechChunks(clean: String): List<String> {
        if (clean.length <= 180) return listOf(clean)
        val rawSentences = clean.split(Regex("(?<=[।.!?])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        if (rawSentences.isEmpty()) return listOf(clean)
        val grouped = mutableListOf<String>()
        val current = StringBuilder()
        for (sentence in rawSentences) {
            if (current.length + sentence.length > 220 && current.isNotEmpty()) {
                grouped += current.toString().trim()
                current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
        }
        if (current.isNotEmpty()) grouped += current.toString().trim()
        return grouped.ifEmpty { listOf(clean) }
    }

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
            _activeVoiceStatus.value = "Speaking via $net (${desiredVoice.locale.toLanguageTag()})"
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
            _activeVoiceStatus.value = "Google Female voice"
        }

        engine.setPitch(effectiveFemalePitch(currentPitch, desiredVoice))
        engine.setSpeechRate(currentRate.coerceIn(0.75f, 1.6f))

        currentSpeechLanguage = languageMode
        currentSpeechChunks = splitIntoSpeechChunks(clean)
        currentChunkIndex = 0
        _isSpeaking.value = true
        _isPaused.value = false
        speakChunkWithTts(token, 0, desiredVoice?.isNetworkConnectionRequired == true)
    }

    private fun speakChunkWithTts(token: Long, index: Int, useNetwork: Boolean = false) {
        val engine = tts ?: run {
            notifySpeechDone(token)
            return
        }
        val chunk = currentSpeechChunks.getOrNull(index) ?: run {
            notifySpeechDone(token)
            return
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
            if (useNetwork) {
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "true")
            }
        }
        val res = engine.speak(chunk, TextToSpeech.QUEUE_FLUSH, params, "$token:$index")
        if (res == TextToSpeech.ERROR) {
            notifySpeechDone(token)
        }
    }

    private suspend fun trySpeakWithGeminiFemaleVoice(
        text: String,
        voiceName: String,
        languageMode: LanguageMode,
        token: Long,
        bypassCooldown: Boolean = false
    ): Boolean {
        val safeVoice = voiceName.ifBlank { GeminiFemaleVoice.ZEPHYR.voiceId }
        val fastCandidates = resolveGeminiTtsCandidates().take(if (bypassCooldown) 3 else 2)
        lastCloudTtsError = null

        if (customGeminiApiKey.isNotBlank()) {
            val restAudio = trySynthesizeGeminiRestAudio(text, customGeminiApiKey, safeVoice, fastCandidates)
            if (restAudio != null) {
                lastWorkingCloudTtsModel = restAudio.third
                cloudTtsCooldownUntilMs = 0L
                _activeVoiceStatus.value = "Gemini Studio Female • $safeVoice (${restAudio.third})"
                return playEncodedOrPcmAudio(restAudio.first, restAudio.second, text, languageMode, token)
            }
            if (!bypassCooldown) {
                cloudTtsCooldownUntilMs = System.currentTimeMillis() + CLOUD_TTS_COOLDOWN_MS
            }
            return false
        }

        val primaryFirebaseModel = fastCandidates.firstOrNull() ?: return false
        val firebaseAudio = trySynthesizeFirebaseAiAudio(
            text = text,
            voiceName = safeVoice,
            modelId = primaryFirebaseModel,
            timeoutMs = if (bypassCooldown) 6_000L else 4_200L
        )
        if (firebaseAudio != null) {
            lastWorkingCloudTtsModel = primaryFirebaseModel
            cloudTtsCooldownUntilMs = 0L
            _activeVoiceStatus.value = "Gemini Cloud Female • $safeVoice ($primaryFirebaseModel)"
            return playEncodedOrPcmAudio(firebaseAudio.first, firebaseAudio.second, text, languageMode, token)
        }

        if (!bypassCooldown) {
            cloudTtsCooldownUntilMs = System.currentTimeMillis() + CLOUD_TTS_COOLDOWN_MS
        }
        return false
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun trySynthesizeFirebaseAiAudio(
        text: String,
        voiceName: String,
        modelId: String,
        timeoutMs: Long = 4_500L
    ): Pair<ByteArray, String>? {
        return try {
            val ttsModel = Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(GeminiAiVoice(voiceName))
                }
            )
            val response = withTimeout(timeoutMs) {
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
            val rawMsg = SecretSanitizer.redactSecrets(e.message)
            lastCloudTtsError = when {
                "403" in rawMsg || "app check" in rawMsg.lowercase() -> "Add Gemini API key for Studio voice"
                "timeout" in rawMsg.lowercase() -> "Slow network timeout"
                else -> rawMsg.take(48).ifBlank { "Cloud TTS error" }
            }
            Log.w(TAG, "Firebase AI female TTS ($modelId) failed: ${lastCloudTtsError.orEmpty()}")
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

        val cleanKey = SecretSanitizer.sanitizeApiKey(apiKey)
        if (cleanKey.isBlank()) return null

        for (modelId in ttsModels) {
            try {
                val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
                val req = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", cleanKey)
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errBody = resp.body?.string().orEmpty()
                        val errMsg = SecretSanitizer.redactSecrets(
                            runCatching {
                                JSONObject(errBody).getJSONObject("error").getString("message")
                            }.getOrElse { "HTTP ${resp.code}" }
                        )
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
                lastCloudTtsError = SecretSanitizer.redactSecrets(e.message).take(48)
                Log.w(TAG, "Gemini REST TTS ($modelId) exception: ${lastCloudTtsError.orEmpty()}")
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
            activeMediaTempFile = tempFile
            runCatching {
                mediaPlayer?.release()
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(assistantAudioAttributes)
                    setDataSource(tempFile.absolutePath)
                    setVolume(currentVolume, currentVolume)
                    setOnPreparedListener {
                        if (activeCompletionToken == token) {
                            _isSpeaking.value = true
                            _isPaused.value = false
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
        activeMediaTempFile?.let { f -> runCatching { f.delete() } }
        activeMediaTempFile = null
        currentSpeechChunks = emptyList()
        currentChunkIndex = 0
        abandonAudioFocus()
        _isSpeaking.value = false
        _isPaused.value = false
        _activeSpokenText.value = ""
    }

    private fun stopListeningSync() {
        onErrorCallback = null
        onFinalResultCallback = null
        fastWhisperRecognizer.cancel()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            _isListening.value = false
            _rmsLevel.value = 0f
        } else {
            mainHandler.post {
                runCatching { speechRecognizer?.cancel() }
                runCatching { speechRecognizer?.destroy() }
                speechRecognizer = null
                _isListening.value = false
                _rmsLevel.value = 0f
            }
        }
    }

    fun startListening(
        languageMode: LanguageMode,
        preferOffline: Boolean,
        stopCurrentSpeech: Boolean = true,
        useFastWhisper: Boolean = true,
        onError: ((Int, String) -> Unit)? = null,
        onResult: (String) -> Unit
    ) {
        onFinalResultCallback = onResult
        onErrorCallback = onError
        _voiceError.value = null
        mainHandler.post {
            if (stopCurrentSpeech) {
                stopSpeaking()
            } else if (_isSpeaking.value && !_isPaused.value) {
                // Prevent self-hearing STT/TTS loop when speech is actively playing
                return@post
            }

            fastWhisperRecognizer.cancel()

            val shouldUseGroqWhisper = useFastWhisper &&
                !preferOffline &&
                groqVoiceKeysCsv.isNotBlank() &&
                isNetworkAvailable()

            if (shouldUseGroqWhisper) {
                fastWhisperRecognizer.startCaptureAndTranscribe(
                    groqKeysCsv = groqVoiceKeysCsv,
                    customBaseUrl = customOpenAiBaseUrl,
                    languageMode = languageMode,
                    onReady = {
                        if (_isSpeaking.value && !_isPaused.value) {
                            fastWhisperRecognizer.cancel()
                            return@startCaptureAndTranscribe
                        }
                        _isListening.value = true
                        _partialTranscript.value = ""
                        _activeVoiceStatus.value = "Listening fast (Voice keys)"
                    },
                    onRmsChanged = { level ->
                        if (!_isSpeaking.value || _isPaused.value) {
                            _rmsLevel.value = level
                        }
                    },
                    onSpeechEndedCapture = {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                    },
                    onTranscript = { transcript ->
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        if (_isSpeaking.value && !_isPaused.value) return@startCaptureAndTranscribe
                        _partialTranscript.value = transcript
                        onFinalResultCallback?.invoke(transcript)
                    },
                    onNoMatch = {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        onErrorCallback?.invoke(
                            SpeechRecognizer.ERROR_NO_MATCH,
                            "Kotha bujhte pari ni, abar bolun Boss."
                        )
                    },
                    onFallbackToDeviceStt = { _ ->
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        if (!(_isSpeaking.value && !_isPaused.value)) {
                            startAndroidSpeechRecognizer(languageMode, preferOffline)
                        }
                    }
                )
                return@post
            }

            startAndroidSpeechRecognizer(languageMode, preferOffline)
        }
    }

    private fun startAndroidSpeechRecognizer(
        languageMode: LanguageMode,
        preferOffline: Boolean
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            val msg = if (languageMode != LanguageMode.ENGLISH) {
                "এই ডিভাইসে স্পিচ রিকগনিশন সার্ভিস পাওয়া যাচ্ছে না। লিখে ব্যবহার করুন।"
            } else {
                "Speech recognition service is unavailable on this device. You can type instead."
            }
            _voiceError.value = msg
            onErrorCallback?.invoke(-1, msg)
            return
        }

        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (_isSpeaking.value && !_isPaused.value) return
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
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Network error during voice recognition."
                            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
                                "Selected speech locale unavailable on device."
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
                        // Conflict guard: discard any stray recognition result arriving while TTS is actively speaking
                        if (_isSpeaking.value && !_isPaused.value) return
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
                        if (_isSpeaking.value && !_isPaused.value) return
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
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 260L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 180L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 180L)
                if (preferOffline) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }
            speechRecognizer?.startListening(intent)
            _isListening.value = true
        } catch (e: Exception) {
            Log.e(TAG, "Speech start failed")
            _isListening.value = false
            val msg = "Could not start voice listener."
            _voiceError.value = msg
            onErrorCallback?.invoke(-2, msg)
        }
    }

    fun stopListening() {
        fastWhisperRecognizer.cancel()
        mainHandler.post {
            onErrorCallback = null
            onFinalResultCallback = null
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
        fastWhisperRecognizer.cancel()
        cloudVoiceJob?.cancel()
        scope.cancel()
        abandonAudioFocus()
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
        private const val CLOUD_TTS_COOLDOWN_MS = 45_000L
    }
}
