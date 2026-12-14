package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.ai.ApiModelUpdater
import com.example.data.prefs.LanguageMode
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class VoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOfflineReady: Boolean,
    val isFemaleLikely: Boolean = true
)

class HumuVoiceManager(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val assistantAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var elevenLabsJob: Job? = null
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

    private var onFinalResultCallback: ((String) -> Unit)? = null
    private var onErrorCallback: ((Int, String) -> Unit)? = null

    private var currentPitch = 1.16f
    private var currentRate = 1.10f
    private var currentVolume = 0.90f
    private var currentLanguageMode = LanguageMode.BENGALI
    private var preferredVoiceName = ""
    private var elevenLabsKey = ""
    private var elevenLabsVoiceId = ""
    private var elevenLabsModelId = ApiModelUpdater.DEFAULT_ELEVENLABS_MODEL

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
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
                            speakWithDeviceTts(queued.first, queued.second, queued.third)
                        }
                    }
                }
            } else {
                Log.e(TAG, "TTS initialization failed with status $status")
                val queued = pendingSpeech
                pendingSpeech = null
                if (queued != null) {
                    notifySpeechDone(queued.third)
                }
            }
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
        val filtered = voices
            .filter { v ->
                val lang = v.locale.language.lowercase()
                lang == "bn" || lang == "en"
            }
            .sortedWith(
                compareByDescending<Voice> { it.locale.language == "bn" }
                    .thenByDescending { isLikelyFemaleVoice(it) }
                    .thenBy { isLikelyMaleVoice(it) }
                    .thenByDescending { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )
            .map { v ->
                val female = isLikelyFemaleVoice(v)
                val male = isLikelyMaleVoice(v)
                val langCode = v.locale.language.lowercase()
                val idx = if (langCode == "bn") bnIndex++ else enIndex++
                val genderHint = when {
                    female -> "Female #$idx"
                    male -> "Male #$idx"
                    else -> "Voice #$idx"
                }
                val offlineHint = if (!v.isNetworkConnectionRequired) "Offline" else "Network"
                val country = v.locale.country.ifBlank { langCode.uppercase() }
                VoiceOption(
                    name = v.name,
                    displayLabel = "${v.locale.displayLanguage} ($country) • $genderHint • $offlineHint",
                    localeTag = v.locale.toLanguageTag(),
                    isOfflineReady = !v.isNetworkConnectionRequired,
                    isFemaleLikely = female || !male
                )
            }
        _availableVoices.value = filtered
    }

    fun applyVoiceConfig(
        pitch: Float,
        rate: Float,
        volume: Float,
        voiceName: String,
        languageMode: LanguageMode,
        elevenApiKey: String = elevenLabsKey,
        elevenVoice: String = elevenLabsVoiceId,
        elevenModel: String = elevenLabsModelId
    ) {
        currentPitch = pitch
        currentRate = rate
        currentVolume = volume.coerceIn(0.1f, 1.0f)
        preferredVoiceName = voiceName
        currentLanguageMode = languageMode
        elevenLabsKey = elevenApiKey
        elevenLabsVoiceId = elevenVoice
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
            allVoices.firstOrNull { it.name == voiceName }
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
            engine.setPitch(maxOf(pitch, 1.18f).coerceIn(0.75f, 1.5f))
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

        // Strictly avoid confirmed male voices whenever any non-male voice exists
        val nonMale = pool.filterNot { isLikelyMaleVoice(it) }
        val searchPool = if (nonMale.isNotEmpty()) nonMale else pool

        return searchPool.sortedWith(
            compareByDescending<Voice> { isLikelyFemaleVoice(it) }
                .thenByDescending { it.locale.country.equals(targetLocale.country, ignoreCase = true) }
                .thenByDescending { !it.isNetworkConnectionRequired }
                .thenByDescending { it.quality }
        ).firstOrNull()
    }

    private fun effectiveFemalePitch(requestedPitch: Float, voice: Voice?): Float {
        val base = when {
            voice != null && isLikelyMaleVoice(voice) -> maxOf(requestedPitch, 1.32f)
            voice != null && isLikelyFemaleVoice(voice) -> requestedPitch
            else -> maxOf(requestedPitch, 1.16f)
        }
        return base.coerceIn(0.75f, 1.5f)
    }

    private fun voiceSignalText(voice: Voice): String {
        val features = runCatching { voice.features?.joinToString(" ").orEmpty() }.getOrElse { "" }
        return "${voice.name} $features".lowercase()
    }

    private fun isLikelyMaleVoice(voice: Voice): Boolean {
        val signal = voiceSignalText(voice)
        if ("female" in signal) return false
        return MALE_WORD_REGEX.containsMatchIn(signal) ||
            signal.contains("-male") ||
            signal.contains("_male") ||
            signal.contains("-m00") ||
            signal.contains("-m01") ||
            signal.contains("bng-x-bnm") ||
            signal.contains("bnm") ||
            signal.contains("-bad") ||
            signal.contains("-iol") ||
            signal.contains("-iom") ||
            signal.contains("-iog") ||
            signal.contains("-rjs") ||
            signal.contains("-tpb")
    }

    private fun isLikelyFemaleVoice(voice: Voice): Boolean {
        if (isLikelyMaleVoice(voice)) return false
        val signal = voiceSignalText(voice)
        return signal.contains("female") ||
            signal.contains("bng-x-bnx") ||
            signal.contains("bn-bd-x-ban") ||
            signal.contains("bn-in-x-bnf") ||
            signal.contains("bn-in-x-bna") ||
            signal.contains("bnf") ||
            signal.contains("bnx") ||
            signal.contains("-sfg") ||
            signal.contains("-f00") ||
            signal.contains("-f01") ||
            signal.contains("tpf") ||
            signal.contains("tpc") ||
            signal.contains("iob") ||
            signal.contains("-ena") ||
            signal.contains("-ene") ||
            signal.contains("-gba") ||
            signal.contains("-gbc") ||
            signal.contains("samantha") ||
            signal.contains("lekha") ||
            signal.contains("veena") ||
            signal.contains("karen") ||
            signal.contains("neerja") ||
            signal.contains("aria") ||
            signal.contains("jenny")
    }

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
        val chosen = if (voiceName.isNotBlank()) allVoices.firstOrNull { it.name == voiceName } else null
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
        engine.speak(sampleText, TextToSpeech.QUEUE_FLUSH, params, token.toString())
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

        if (elevenLabsKey.isNotBlank() && elevenLabsVoiceId.isNotBlank()) {
            _isSpeaking.value = true
            elevenLabsJob = scope.launch {
                val played = trySpeakWithElevenLabs(clean, elevenLabsKey, elevenLabsVoiceId, token)
                if (!played && activeCompletionToken == token) {
                    withContext(Dispatchers.Main) {
                        if (activeCompletionToken == token) {
                            speakWithDeviceTts(clean, languageMode, token)
                        }
                    }
                }
            }
            return
        }

        speakWithDeviceTts(clean, languageMode, token)
    }

    private fun sanitizeForSpeech(raw: String): String {
        return raw
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("(?m)^#{1,6}\\s+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun speakWithDeviceTts(clean: String, languageMode: LanguageMode, token: Long) {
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
        val desiredVoice = (if (preferredVoiceName.isNotBlank()) {
            cachedVoices.firstOrNull { it.name == preferredVoiceName }
        } else null) ?: when {
            hasBengaliScript -> cachedBnVoice ?: cachedEnVoice
            languageMode == LanguageMode.ENGLISH -> cachedEnVoice ?: cachedBnVoice
            else -> cachedBnVoice ?: cachedEnVoice
        }

        if (desiredVoice != null && desiredVoice.name != activeVoiceKey) {
            engine.voice = desiredVoice
            activeVoiceKey = desiredVoice.name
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
                if (activeCompletionToken != token) return true

                val tempFile = File(context.cacheDir, "humu_tts_${System.currentTimeMillis()}.mp3")
                tempFile.writeBytes(bytes)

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
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "ElevenLabs TTS failed, falling back to device TTS", e)
            false
        }
    }

    fun stopSpeaking() {
        activeCompletionToken = -1L
        onSpeechFinishedCallback = null
        pendingSpeech = null
        elevenLabsJob?.cancel()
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
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val best = matches?.firstOrNull()?.trim().orEmpty()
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
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    // Snappy end-of-speech thresholds so HUMU responds like a live human call
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 550L)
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

    fun release() {
        utteranceToken.incrementAndGet()
        activeCompletionToken = -1L
        onSpeechFinishedCallback = null
        pendingSpeech = null
        _activeSpokenText.value = ""
        elevenLabsJob?.cancel()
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
        private val MALE_WORD_REGEX = Regex("\\bmale\\b")
    }
}
