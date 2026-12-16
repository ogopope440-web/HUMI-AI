package com.example.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure Kotlin helpers for:
 * 1) Strict female vs. male TTS voice classification across Google TTS / Samsung / Xiaomi / Android engines.
 * 2) Wake-word detection for "Hey HUMU" / "হেই হুমু".
 * 3) Converting Gemini TTS raw 16-bit PCM audio payloads into standard playable WAV files.
 */
object VoiceAudioHelper {

    private val MALE_WORD_REGEX = Regex("\\bmale\\b")
    private val GUY_WORD_REGEX = Regex("\\bguy\\b")
    private val MAN_WORD_REGEX = Regex("\\bman\\b")
    private val RATE_PARAM_REGEX = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)

    private val WAKE_PREFIX_REGEX = Regex(
        "^(?:hey|hi|hello|ok|okay|yo|oh|o)?\\s*(?:humu|huma|hummu|হেই\\s*হুমু|হাই\\s*হুমু|ও\\s*হুমু|হুমু|হুমা)[,\\s:!?।-]*(.*)$",
        setOf(RegexOption.IGNORE_CASE)
    )

    fun extractWakeCommand(transcript: String): Pair<Boolean, String> {
        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) return false to ""
        val match = WAKE_PREFIX_REGEX.matchEntire(trimmed)
        if (match != null) {
            return true to match.groupValues[1].trim()
        }
        val lower = trimmed.lowercase()
        val hasWakeWord = lower.contains("hey humu") ||
            lower.contains("hi humu") ||
            lower.contains("ok humu") ||
            lower.contains("হেই হুমু") ||
            lower.contains("ও হুমু") ||
            lower == "হুমু" ||
            lower == "humu"
        return if (hasWakeWord) {
            val remainder = trimmed
                .replace(Regex("(?i)(hey|hi|ok|হেই|ও)\\s*(humu|হুমু)[,\\s:!?।-]*"), "")
                .trim()
            true to remainder
        } else {
            false to ""
        }
    }

    fun isLikelyMaleVoiceSignal(rawSignal: String): Boolean {
        val signal = rawSignal.lowercase()
        if (signal.isBlank()) return false
        if ("female" in signal || "woman" in signal) return false
        return MALE_WORD_REGEX.containsMatchIn(signal) ||
            GUY_WORD_REGEX.containsMatchIn(signal) ||
            MAN_WORD_REGEX.containsMatchIn(signal) ||
            signal.contains("-male") ||
            signal.contains("_male") ||
            signal.contains("-m00") ||
            signal.contains("-m01") ||
            signal.contains("-m02") ||
            signal.contains("_m0") ||
            signal.contains("bng-x-bnm") ||
            signal.contains("-x-bnm") ||
            signal.contains("-x-bnd") ||
            signal.contains("-x-bne") ||
            signal.contains("-x-bnb") ||
            signal.contains("bn-bd-x-bng") ||
            signal.contains("-x-bad") ||
            signal.contains("-iom") ||
            signal.contains("-iol") ||
            signal.contains("-iog") ||
            signal.contains("-rjs") ||
            signal.contains("-tpb") ||
            signal.contains("-tpd") ||
            signal.contains("-sfb") ||
            signal.contains("-gbb") ||
            signal.contains("-gbd") ||
            signal.contains("en-in-x-end") ||
            signal.contains("en-au-x-aud") ||
            signal.contains("prabhat") ||
            signal.contains("nabanil") ||
            signal.contains("bashkar") ||
            signal.contains("arindam") ||
            signal.contains("manish") ||
            signal.contains("rishi") ||
            signal.contains("hemant") ||
            signal.contains("daniel") ||
            signal.contains("arthur") ||
            signal.contains("oliver") ||
            signal.contains("ryan") ||
            signal.contains("david") ||
            signal.contains("puck") ||
            signal.contains("charon") ||
            signal.contains("fenrir") ||
            signal.contains("orus") ||
            signal.contains("algenib")
    }

    fun isLikelyFemaleVoiceSignal(rawSignal: String): Boolean {
        if (isLikelyMaleVoiceSignal(rawSignal)) return false
        val signal = rawSignal.lowercase()
        return signal.contains("female") ||
            signal.contains("woman") ||
            signal.contains("bn-bd-x-ban") ||
            signal.contains("bn-bd-x-bnf") ||
            signal.contains("bn-bd-x-bnx") ||
            signal.contains("bng-x-bnx") ||
            signal.contains("bn-in-x-bna") ||
            signal.contains("bn-in-x-bnc") ||
            signal.contains("bn-in-x-bnf") ||
            signal.contains("-x-ban") ||
            signal.contains("-x-bnf") ||
            signal.contains("-x-bnx") ||
            signal.contains("-x-bna") ||
            signal.contains("-x-bnc") ||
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
            signal.contains("en-au-x-aub") ||
            signal.contains("en-au-x-aua") ||
            signal.contains("en-au-x-auc") ||
            signal.contains("tanisha") ||
            signal.contains("nabanita") ||
            signal.contains("kalpana") ||
            signal.contains("samantha") ||
            signal.contains("lekha") ||
            signal.contains("veena") ||
            signal.contains("karen") ||
            signal.contains("neerja") ||
            signal.contains("aria") ||
            signal.contains("jenny") ||
            signal.contains("zephyr") ||
            signal.contains("aoede") ||
            signal.contains("kore") ||
            signal.contains("leda") ||
            signal.contains("autonoe") ||
            signal.contains("callirrhoe") ||
            signal.contains("despina") ||
            signal.contains("sulafat") ||
            signal.contains("vindemiatrix")
    }

    private val MARKDOWN_HEADER_REGEX = Regex("(?m)^#{1,6}\\s+")
    private val BULLET_PREFIX_REGEX = Regex("(?m)^[\\-*+]\\s+")
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun sanitizeForNaturalSpeech(raw: String): String {
        val noMarkdown = raw
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace("•", ", ")
            .replace("—", ", ")
            .replace(MARKDOWN_HEADER_REGEX, "")
            .replace(BULLET_PREFIX_REGEX, "")

        val sb = StringBuilder(noMarkdown.length)
        var i = 0
        while (i < noMarkdown.length) {
            val cp = Character.codePointAt(noMarkdown, i)
            val charCount = Character.charCount(cp)
            val isEmojiOrSymbol = Character.getType(cp) == Character.OTHER_SYMBOL.toInt() ||
                cp == 0xFE0F ||
                cp == 0x200D
            if (isEmojiOrSymbol) {
                sb.append(' ')
            } else {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return sb.toString()
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    fun parseSampleRate(mimeType: String?, defaultRate: Int = 24_000): Int {
        if (mimeType.isNullOrBlank()) return defaultRate
        val match = RATE_PARAM_REGEX.find(mimeType) ?: return defaultRate
        return match.groupValues[1].toIntOrNull()?.coerceIn(8_000, 96_000) ?: defaultRate
    }

    fun ensurePlayableAudio(bytes: ByteArray, mimeType: String?): Pair<ByteArray, String> {
        val mime = mimeType.orEmpty().lowercase()
        if (hasWavHeader(bytes) || "wav" in mime) {
            return if (hasWavHeader(bytes)) bytes to "wav" else wrapPcmAsWav(bytes, parseSampleRate(mime)) to "wav"
        }
        if (hasMp3Header(bytes) || "mpeg" in mime || "mp3" in mime) {
            return bytes to "mp3"
        }
        if (hasOggHeader(bytes) || "ogg" in mime || "opus" in mime) {
            return bytes to "ogg"
        }
        // Gemini native TTS typically returns raw 16-bit mono PCM (audio/L16;codec=pcm;rate=24000)
        val rate = parseSampleRate(mime, 24_000)
        return wrapPcmAsWav(bytes, rate) to "wav"
    }

    fun wrapPcmAsWav(pcmData: ByteArray, sampleRate: Int = 24_000, channels: Int = 1, bitsPerSample: Int = 16): ByteArray {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = (channels * (bitsPerSample / 8)).toShort()
        val totalDataLen = pcmData.size + 36

        val buffer = ByteBuffer.allocate(44 + pcmData.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put('R'.code.toByte())
        buffer.put('I'.code.toByte())
        buffer.put('F'.code.toByte())
        buffer.put('F'.code.toByte())
        buffer.putInt(totalDataLen)
        buffer.put('W'.code.toByte())
        buffer.put('A'.code.toByte())
        buffer.put('V'.code.toByte())
        buffer.put('E'.code.toByte())
        buffer.put('f'.code.toByte())
        buffer.put('m'.code.toByte())
        buffer.put('t'.code.toByte())
        buffer.put(' '.code.toByte())
        buffer.putInt(16) // Subchunk1Size (PCM)
        buffer.putShort(1) // AudioFormat = 1 (PCM)
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort(blockAlign)
        buffer.putShort(bitsPerSample.toShort())
        buffer.put('d'.code.toByte())
        buffer.put('a'.code.toByte())
        buffer.put('t'.code.toByte())
        buffer.put('a'.code.toByte())
        buffer.putInt(pcmData.size)
        buffer.put(pcmData)
        return buffer.array()
    }

    private fun hasWavHeader(bytes: ByteArray): Boolean =
        bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'A'.code.toByte() &&
            bytes[10] == 'V'.code.toByte() &&
            bytes[11] == 'E'.code.toByte()

    private fun hasMp3Header(bytes: ByteArray): Boolean =
        (bytes.size >= 3 && bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) ||
            (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0)

    private fun hasOggHeader(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 'O'.code.toByte() &&
            bytes[1] == 'g'.code.toByte() &&
            bytes[2] == 'g'.code.toByte() &&
            bytes[3] == 'S'.code.toByte()

    private val WHISPER_HALLUCINATION_PHRASES = setOf(
        "thank you",
        "thank you.",
        "thanks for watching",
        "thanks for watching.",
        "thank you for watching",
        "thank you for watching.",
        "you",
        "bye",
        "bye.",
        "mbc",
        "amara.org",
        "subtitles by"
    )

    private val SCREEN_QUERY_KEYWORDS = listOf(
        "স্ক্রিন", "দেখো", "দেখ", "পড়ে", "পড়ো", "পড়", "ক্লিক", "ট্যাপ", "স্ক্রল",
        "টাইপ", "লিখে দাও", "বাটন", "কি লেখা", "কী লেখা", "নোটিফিকেশন",
        "screen", "scroll", "tap", "click", "type", "read screen", "what's on", "visible"
    )

    fun computePcm16Rms(samples: ShortArray, count: Int): Double {
        if (count <= 0) return 0.0
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sumSq += s * s
        }
        return kotlin.math.sqrt(sumSq / count)
    }

    fun normalizeRmsToUi(rms: Double): Float {
        if (rms <= 0.0) return 0f
        return ((rms - 180.0) / 3600.0).toFloat().coerceIn(0f, 1f)
    }

    private val whisperMoshiAdapter by lazy {
        val moshi = com.squareup.moshi.Moshi.Builder().build()
        val type = com.squareup.moshi.Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        moshi.adapter<Map<String, Any?>>(type)
    }

    fun parseWhisperTranscriptJson(rawJson: String): String {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return ""
        val parsedMap = runCatching { whisperMoshiAdapter.fromJson(trimmed) }.getOrNull()
        val text = (parsedMap?.get("text") as? String)?.trim().orEmpty()
        if (text.isEmpty()) return ""
        val lower = text.lowercase()
        if (lower in WHISPER_HALLUCINATION_PHRASES) return ""
        if (text.all { !it.isLetterOrDigit() }) return ""
        return text
    }

    fun isScreenInspectionQuery(input: String): Boolean {
        val lower = input.lowercase()
        return SCREEN_QUERY_KEYWORDS.any { it in lower }
    }
}

