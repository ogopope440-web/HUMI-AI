package com.example.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.data.prefs.LanguageMode
import com.example.security.SecretSanitizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Low-latency Groq Whisper ("Voice keys") speech recognizer using 16kHz PCM AudioRecord +
 * RMS Voice Activity Detection (VAD) with trailing-silence endpointer (~290ms) and pre-roll buffer.
 * Automatically notifies caller to fall back to Android SpeechRecognizer if mic init or cloud fails.
 */
class FastWhisperRecognizer(
    private val scope: CoroutineScope
) {
    private val whisperHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
        .connectTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(7, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    fun preconnect(customBaseUrl: String = "") {
        scope.launch(Dispatchers.IO) {
            val baseUrl = SecretSanitizer.validateHttpsBaseUrl(customBaseUrl) ?: DEFAULT_GROQ_BASE_URL
            runCatching {
                val req = Request.Builder().url("$baseUrl/models").head().build()
                whisperHttpClient.newCall(req).execute().close()
            }
        }
    }

    private var activeJob: Job? = null
    private val cancelled = AtomicBoolean(false)

    fun cancel() {
        cancelled.set(true)
        activeJob?.cancel()
        activeJob = null
    }

    @SuppressLint("MissingPermission")
    fun startCaptureAndTranscribe(
        groqKeysCsv: String,
        customBaseUrl: String,
        languageMode: LanguageMode,
        onReady: () -> Unit,
        onRmsChanged: (Float) -> Unit,
        onSpeechEndedCapture: () -> Unit,
        onTranscript: (String) -> Unit,
        onNoMatch: () -> Unit,
        onFallbackToDeviceStt: (String) -> Unit
    ) {
        cancel()
        cancelled.set(false)

        val keys = SecretSanitizer.sanitizeCommaSeparatedKeys(groqKeysCsv)
            .split(",")
            .filter { it.isNotEmpty() }
        if (keys.isEmpty()) {
            onFallbackToDeviceStt("No voice keys configured")
            return
        }

        activeJob = scope.launch(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            try {
                val minBufBytes = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBufBytes <= 0) {
                    withContext(Dispatchers.Main) {
                        onFallbackToDeviceStt("Unsupported audio buffer size")
                    }
                    return@launch
                }

                val bufferSize = maxOf(minBufBytes * 2, FRAME_SAMPLES * 2 * 4)
                val source = runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE_HZ,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                    )
                }.getOrNull() ?: AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )

                if (source.state != AudioRecord.STATE_INITIALIZED) {
                    runCatching { source.release() }
                    withContext(Dispatchers.Main) {
                        onFallbackToDeviceStt("Microphone unavailable for fast VAD")
                    }
                    return@launch
                }

                recorder = source
                source.startRecording()
                if (source.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    withContext(Dispatchers.Main) {
                        onFallbackToDeviceStt("Microphone failed to start recording")
                    }
                    return@launch
                }

                withContext(Dispatchers.Main) {
                    if (!cancelled.get()) onReady()
                }

                val pcmSamples = ShortArray(FRAME_SAMPLES)
                val pcmStream = ByteArrayOutputStream(SAMPLE_RATE_HZ * 2 * 4)
                val preRoll = ArrayDeque<ByteArray>(PRE_ROLL_FRAMES + 1)

                var ambientRmsSum = 0.0
                var ambientFrames = 0
                var speechDetected = false
                var onsetConsecutiveFrames = 0
                var speechActiveMs = 0L
                var trailingSilenceMs = 0L
                val startTimeMs = System.currentTimeMillis()
                var lastRmsUiUpdateMs = 0L

                while (isActive && !cancelled.get()) {
                    val readCount = source.read(pcmSamples, 0, pcmSamples.size)
                    if (readCount <= 0) {
                        if (readCount < 0) break
                        continue
                    }

                    val frameBytes = shortsToLittleEndianBytes(pcmSamples, readCount)
                    val rms = VoiceAudioHelper.computePcm16Rms(pcmSamples, readCount)
                    val now = System.currentTimeMillis()
                    val frameDurationMs = (readCount * 1000L) / SAMPLE_RATE_HZ

                    if (now - lastRmsUiUpdateMs >= 45L) {
                        lastRmsUiUpdateMs = now
                        val uiLevel = VoiceAudioHelper.normalizeRmsToUi(rms)
                        withContext(Dispatchers.Main) {
                            if (!cancelled.get()) onRmsChanged(uiLevel)
                        }
                    }

                    if (!speechDetected) {
                        if (ambientFrames < 6) {
                            ambientRmsSum += rms
                            ambientFrames++
                        } else if (rms < 380.0) {
                            // Slowly track quiet ambient floor
                            ambientRmsSum = (ambientRmsSum * 0.85) + (rms * 0.15 * ambientFrames)
                        }
                        val ambientAvg = if (ambientFrames > 0) ambientRmsSum / ambientFrames else 200.0
                        val startThreshold = maxOf(420.0, ambientAvg * 2.55).coerceAtMost(1450.0)

                        if (preRoll.size >= PRE_ROLL_FRAMES) {
                            preRoll.removeFirst()
                        }
                        preRoll.addLast(frameBytes)

                        if (rms >= startThreshold) {
                            onsetConsecutiveFrames++
                            if (onsetConsecutiveFrames >= 2) {
                                speechDetected = true
                                speechActiveMs = frameDurationMs * 2
                                trailingSilenceMs = 0L
                                for (cached in preRoll) {
                                    pcmStream.write(cached)
                                }
                                preRoll.clear()
                            }
                        } else {
                            onsetConsecutiveFrames = 0
                        }

                        if (!speechDetected && now - startTimeMs >= IDLE_NO_SPEECH_TIMEOUT_MS) {
                            break
                        }
                    } else {
                        pcmStream.write(frameBytes)
                        val ambientAvg = if (ambientFrames > 0) ambientRmsSum / ambientFrames else 200.0
                        val continueThreshold = maxOf(290.0, ambientAvg * 1.85).coerceAtMost(1050.0)
                        if (rms >= continueThreshold) {
                            speechActiveMs += frameDurationMs
                            trailingSilenceMs = 0L
                        } else {
                            trailingSilenceMs += frameDurationMs
                        }

                        if (trailingSilenceMs >= TRAILING_SILENCE_STOP_MS && speechActiveMs >= MIN_SPEECH_DURATION_MS) {
                            break
                        }
                        if (now - startTimeMs >= MAX_UTTERANCE_MS) {
                            break
                        }
                    }
                }

                runCatching { source.stop() }
                runCatching { source.release() }
                recorder = null

                if (cancelled.get()) return@launch

                withContext(Dispatchers.Main) {
                    if (!cancelled.get()) onSpeechEndedCapture()
                }

                val capturedPcm = pcmStream.toByteArray()
                if (!speechDetected || capturedPcm.size < MIN_VALID_PCM_BYTES) {
                    withContext(Dispatchers.Main) {
                        if (!cancelled.get()) onNoMatch()
                    }
                    return@launch
                }

                val wavBytes = VoiceAudioHelper.wrapPcmAsWav(
                    pcmData = capturedPcm,
                    sampleRate = SAMPLE_RATE_HZ,
                    channels = 1,
                    bitsPerSample = 16
                )

                val transcript = transcribeWithGroqKeys(
                    wavBytes = wavBytes,
                    keys = keys,
                    customBaseUrl = customBaseUrl,
                    languageMode = languageMode
                )

                if (cancelled.get()) return@launch

                if (transcript == null) {
                    withContext(Dispatchers.Main) {
                        if (!cancelled.get()) onFallbackToDeviceStt("Whisper request failed")
                    }
                } else if (transcript.isBlank()) {
                    withContext(Dispatchers.Main) {
                        if (!cancelled.get()) onNoMatch()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        if (!cancelled.get()) onTranscript(transcript)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "FastWhisper capture error: ${SecretSanitizer.redactSecrets(e.message)}")
                if (!cancelled.get()) {
                    withContext(Dispatchers.Main) {
                        onFallbackToDeviceStt("Audio capture exception")
                    }
                }
            } finally {
                runCatching {
                    recorder?.stop()
                }
                runCatching {
                    recorder?.release()
                }
            }
        }
    }

    private fun transcribeWithGroqKeys(
        wavBytes: ByteArray,
        keys: List<String>,
        customBaseUrl: String,
        languageMode: LanguageMode
    ): String? {
        val baseUrl = SecretSanitizer.validateHttpsBaseUrl(customBaseUrl) ?: DEFAULT_GROQ_BASE_URL
        val endpoint = "$baseUrl/audio/transcriptions"
        val promptHint = when (languageMode) {
            LanguageMode.ENGLISH -> "Natural conversational English voice assistant commands."
            LanguageMode.BENGALI, LanguageMode.BILINGUAL ->
                "বাংলা এবং English স্বাভাবিক কথোপকথন। হুমু, বস, ইউটিউব, হোয়াটসঅ্যাপ।"
        }

        val multipartBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                "voice.wav",
                wavBytes.toRequestBody("audio/wav".toMediaType())
            )
            .addFormDataPart("model", WHISPER_MODEL_ID)
            .addFormDataPart("response_format", "json")
            .addFormDataPart("temperature", "0")
            .addFormDataPart("prompt", promptHint)

        when (languageMode) {
            LanguageMode.BENGALI -> multipartBuilder.addFormDataPart("language", "bn")
            LanguageMode.ENGLISH -> multipartBuilder.addFormDataPart("language", "en")
            LanguageMode.BILINGUAL -> Unit
        }
        val body = multipartBuilder.build()

        for (apiKey in keys) {
            if (cancelled.get()) return null
            try {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("Authorization", "Bearer $apiKey")
                    .post(body)
                    .build()
                whisperHttpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        return VoiceAudioHelper.parseWhisperTranscriptJson(raw)
                    }
                    Log.w(TAG, "Groq Whisper HTTP ${response.code}: ${SecretSanitizer.redactSecrets(raw).take(120)}")
                    if (response.code == 429) {
                        return@use // Rotate to next voice key
                    }
                    if (response.code == 401 || response.code == 403) {
                        return@use // Try next key if provided
                    }
                    return null
                }
            } catch (e: Exception) {
                Log.w(TAG, "Groq Whisper network error: ${SecretSanitizer.redactSecrets(e.message)}")
                return null
            }
        }
        return null
    }

    private fun shortsToLittleEndianBytes(samples: ShortArray, count: Int): ByteArray {
        val buf = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            buf.putShort(samples[i])
        }
        return buf.array()
    }

    companion object {
        private const val TAG = "FastWhisperRecognizer"
        private const val DEFAULT_GROQ_BASE_URL = "https://api.groq.com/openai/v1"
        private const val WHISPER_MODEL_ID = "whisper-large-v3-turbo"
        private const val SAMPLE_RATE_HZ = 16_000
        private const val FRAME_SAMPLES = 512 // 32ms per frame at 16kHz
        private const val PRE_ROLL_FRAMES = 6 // ~192ms leading speech context
        private const val TRAILING_SILENCE_STOP_MS = 270L
        private const val MIN_SPEECH_DURATION_MS = 180L
        private const val IDLE_NO_SPEECH_TIMEOUT_MS = 5_500L
        private const val MAX_UTTERANCE_MS = 12_000L
        private const val MIN_VALID_PCM_BYTES = (SAMPLE_RATE_HZ * 2 * 160) / 1000
    }
}
