package com.example.voice

import android.content.Context
import android.content.Intent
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
import java.util.UUID
import java.util.concurrent.TimeUnit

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
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var elevenLabsJob: Job? = null
    private var ttsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private var onFinalResultCallback: ((String) -> Unit)? = null
    private var currentPitch = 1.14f
    private var currentRate = 1.08f
    private var currentVolume = 0.85f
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
                        _isSpeaking.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }
                })
            } else {
                Log.e(TAG, "TTS initialization failed with status $status")
            }
        }
    }

    fun refreshVoices() {
        val engine = tts ?: return
        val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrElse { emptyList() }
        var bnIndex = 1
        var enIndex = 1
        val filtered = voices
            .filter { v ->
                val lang = v.locale.language.lowercase()
                lang == "bn" || lang == "en"
            }
            .sortedWith(
                compareByDescending<Voice> { it.locale.language == "bn" }
                    .thenByDescending { isLikelyFemaleVoice(it.name) }
                    .thenByDescending { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )
            .map { v ->
                val female = isLikelyFemaleVoice(v.name)
                val male = isLikelyMaleVoice(v.name)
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

        val engine = tts ?: return
        if (!ttsReady) return

        engine.setPitch(pitch.coerceIn(0.75f, 1.5f))
        engine.setSpeechRate(rate.coerceIn(0.75f, 1.6f))

        val targetLocale = when (languageMode) {
            LanguageMode.ENGLISH -> Locale("en", "US")
            LanguageMode.BENGALI, LanguageMode.BILINGUAL -> Locale("bn", "BD")
        }

        val allVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrElse { emptyList() }
        val chosen = if (voiceName.isNotBlank()) {
            allVoices.firstOrNull { it.name == voiceName }
        } else {
            pickBestFemaleVoice(allVoices, targetLocale)
        }

        if (chosen != null) {
            engine.voice = chosen
        } else {
            val res = engine.setLanguage(targetLocale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale("bn", "IN"))
            }
        }
    }

    private fun pickBestFemaleVoice(voices: List<Voice>, targetLocale: Locale): Voice? {
        val langVoices = voices.filter { it.locale.language.equals(targetLocale.language, ignoreCase = true) }
        val pool = if (langVoices.isNotEmpty()) langVoices else voices.filter { it.locale.language == "en" }
        return pool.sortedWith(
            compareByDescending<Voice> { it.locale.country.equals(targetLocale.country, ignoreCase = true) }
                .thenByDescending { isLikelyFemaleVoice(it.name) }
                .thenByDescending { !it.isNetworkConnectionRequired }
                .thenByDescending { it.quality }
        ).firstOrNull()
    }

    private fun isLikelyFemaleVoice(name: String): Boolean {
        val lower = name.lowercase()
        return lower.contains("female") ||
            lower.contains("bng-x-bnx") ||
            lower.contains("bn-bd-x-") ||
            lower.contains("-sfg") ||
            lower.contains("-f00") ||
            lower.contains("tpf") ||
            lower.contains("iob") ||
            lower.contains("samantha") ||
            lower.contains("lekha") ||
            lower.contains("veena") ||
            lower.contains("karen")
    }

    private fun isLikelyMaleVoice(name: String): Boolean {
        val lower = name.lowercase()
        return lower.contains("-male") ||
            lower.contains("_male") ||
            lower.contains("-m00") ||
            lower.contains("bng-x-bnm") ||
            lower.contains("-iol") ||
            lower.contains("-iom")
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
        engine.setPitch(pitch.coerceIn(0.75f, 1.5f))
        engine.setSpeechRate(rate.coerceIn(0.75f, 1.6f))
        val allVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrElse { emptyList() }
        val chosen = if (voiceName.isNotBlank()) allVoices.firstOrNull { it.name == voiceName } else null
        if (chosen != null) {
            engine.voice = chosen
        } else {
            val locale = if (languageMode == LanguageMode.ENGLISH) Locale("en", "US") else Locale("bn", "BD")
            pickBestFemaleVoice(allVoices, locale)?.let { engine.voice = it }
        }
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
        }
        engine.speak(sampleText, TextToSpeech.QUEUE_FLUSH, params, UUID.randomUUID().toString())
    }

    fun speak(text: String, languageMode: LanguageMode = currentLanguageMode) {
        val clean = text.trim()
        if (clean.isEmpty()) return

        stopSpeaking()

        if (elevenLabsKey.isNotBlank() && elevenLabsVoiceId.isNotBlank()) {
            elevenLabsJob = scope.launch {
                val played = trySpeakWithElevenLabs(clean, elevenLabsKey, elevenLabsVoiceId)
                if (!played) {
                    withContext(Dispatchers.Main) {
                        speakWithDeviceTts(clean, languageMode)
                    }
                }
            }
            return
        }

        speakWithDeviceTts(clean, languageMode)
    }

    private fun speakWithDeviceTts(clean: String, languageMode: LanguageMode) {
        val engine = tts ?: return
        if (!ttsReady) return

        val hasBengaliScript = clean.any { it in '\u0980'..'\u09FF' }
        val dynamicMode = if (hasBengaliScript) LanguageMode.BENGALI else if (languageMode == LanguageMode.ENGLISH) LanguageMode.ENGLISH else LanguageMode.BILINGUAL
        if (preferredVoiceName.isBlank()) {
            val voices = runCatching { engine.voices?.toList().orEmpty() }.getOrElse { emptyList() }
            val locale = if (hasBengaliScript) Locale("bn", "BD") else Locale("en", "US")
            pickBestFemaleVoice(voices, locale)?.let { engine.voice = it }
        } else {
            applyVoiceConfig(currentPitch, currentRate, currentVolume, preferredVoiceName, dynamicMode)
        }

        engine.setPitch(currentPitch)
        engine.setSpeechRate(currentRate)

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentVolume)
        }
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, params, UUID.randomUUID().toString())
    }

    private fun trySpeakWithElevenLabs(text: String, apiKey: String, voiceId: String): Boolean {
        return try {
            val payload = JSONObject().apply {
                put("text", text)
                put("model_id", elevenLabsModelId.ifBlank { ApiModelUpdater.DEFAULT_ELEVENLABS_MODEL })
                put("voice_settings", JSONObject().apply {
                    put("stability", 0.48)
                    put("similarity_boost", 0.78)
                })
            }.toString()

            val request = Request.Builder()
                .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId")
                .header("xi-api-key", apiKey.trim())
                .header("Accept", "audio/mpeg")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false
                val bytes = response.body?.bytes() ?: return false
                val tempFile = File(context.cacheDir, "humu_tts_${System.currentTimeMillis()}.mp3")
                tempFile.writeBytes(bytes)

                mainHandler.post {
                    runCatching {
                        mediaPlayer?.release()
                        mediaPlayer = MediaPlayer().apply {
                            setDataSource(tempFile.absolutePath)
                            setVolume(currentVolume, currentVolume)
                            setOnPreparedListener {
                                _isSpeaking.value = true
                                start()
                            }
                            setOnCompletionListener {
                                _isSpeaking.value = false
                                runCatching { tempFile.delete() }
                            }
                            setOnErrorListener { _, _, _ ->
                                _isSpeaking.value = false
                                runCatching { tempFile.delete() }
                                true
                            }
                            prepareAsync()
                        }
                    }.onFailure {
                        _isSpeaking.value = false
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
        elevenLabsJob?.cancel()
        tts?.stop()
        runCatching {
            if (mediaPlayer?.isPlaying == true) mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _isSpeaking.value = false
    }

    fun startListening(
        languageMode: LanguageMode,
        preferOffline: Boolean,
        onResult: (String) -> Unit
    ) {
        onFinalResultCallback = onResult
        _voiceError.value = null
        mainHandler.post {
            stopSpeaking()
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _voiceError.value = "Speech recognition service unavailable on this device."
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
                            _voiceError.value = msg
                        }

                        override fun onResults(results: Bundle?) {
                            _isListening.value = false
                            _rmsLevel.value = 0f
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val best = matches?.firstOrNull()?.trim().orEmpty()
                            _partialTranscript.value = best
                            if (best.isNotEmpty()) {
                                onFinalResultCallback?.invoke(best)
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
                    if (preferOffline) {
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                }
                speechRecognizer?.startListening(intent)
                _isListening.value = true
            } catch (e: Exception) {
                Log.e(TAG, "Speech start failed", e)
                _isListening.value = false
                _voiceError.value = "Could not start voice listener."
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
            _isListening.value = false
            _rmsLevel.value = 0f
        }
    }

    fun clearError() {
        _voiceError.value = null
    }

    fun release() {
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
    }
}
