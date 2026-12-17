package com.example

import com.example.ai.ActionSafetyPolicy
import com.example.ai.AiFailureKind
import com.example.ai.ApiModelUpdater
import com.example.ai.BrainJsonParser
import com.example.ai.HumuAction
import com.example.ai.HumuBrainRepository
import com.example.ai.OfflineCommandEngine
import com.example.ai.VoiceConfirmDecision
import com.example.data.prefs.LanguageMode
import com.example.security.SecretSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ExampleUnitTest {

  @Test
  fun offlineEngineParsesBengaliAndEnglishCommands() {
    val scrollRes = OfflineCommandEngine.tryHandleLocally(
      input = "নিচে স্ক্রল করো",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = true
    )
    assertNotNull(scrollRes)
    assertEquals("scroll_down", scrollRes?.action?.type)

    val openRes = OfflineCommandEngine.tryHandleLocally(
      input = "Open YouTube",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = true
    )
    assertNotNull(openRes)
    assertEquals("open_app", openRes?.action?.type)
    assertEquals("youtube", openRes?.action?.target)

    val chatRes = OfflineCommandEngine.tryHandleLocally(
      input = "কেমন আছো",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = true
    )
    assertNotNull(chatRes)

    val songRes = OfflineCommandEngine.tryHandleLocally(
      input = "Play song Kesariya",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = true
    )
    assertEquals("play_song", songRes?.action?.type)
    assertEquals("Kesariya", songRes?.action?.target)

    val nextRes = OfflineCommandEngine.tryHandleLocally(
      input = "গান পাল্টাও",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = true
    )
    assertEquals("media_control", nextRes?.action?.type)
    assertEquals("next", nextRes?.action?.extra)

    val webRes = OfflineCommandEngine.tryHandleLocally(
      input = "prothomalo.com খোলো",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = true
    )
    assertEquals("open_website", webRes?.action?.type)
    assertEquals("prothomalo.com", webRes?.action?.target)

    val typeRes = OfflineCommandEngine.tryHandleLocally(
      input = "লিখে দাও আমি আসছি",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = true
    )
    assertEquals("type_text", typeRes?.action?.type)
    assertEquals("আমি আসছি", typeRes?.action?.target)

    val timerRes = OfflineCommandEngine.tryHandleLocally(
      input = "5 minute er timer set koro",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("set_timer", timerRes?.action?.type)
    assertEquals("300", timerRes?.action?.extra)

    val batteryRes = OfflineCommandEngine.tryHandleLocally(
      input = "ফোনের চার্জ কত",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("battery_status", batteryRes?.action?.type)

    val clipRes = OfflineCommandEngine.tryHandleLocally(
      input = "read clipboard",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.ENGLISH,
      forceConversationalFallback = false
    )
    assertEquals("read_clipboard", clipRes?.action?.type)

    val flashRes = OfflineCommandEngine.tryHandleLocally(
      input = "flash jalaw",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("torch_on", flashRes?.action?.type)

    val dataRes = OfflineCommandEngine.tryHandleLocally(
      input = "mobile data on",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("settings_panel", dataRes?.action?.type)
    assertEquals("data", dataRes?.action?.target)

    val btRes = OfflineCommandEngine.tryHandleLocally(
      input = "ব্লুটুথ চালু করো",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("settings_panel", btRes?.action?.type)
    assertEquals("bluetooth", btRes?.action?.target)

    val locRes = OfflineCommandEngine.tryHandleLocally(
      input = "location on",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("settings_panel", locRes?.action?.type)
    assertEquals("location", locRes?.action?.target)

    val ytSongRes = OfflineCommandEngine.tryHandleLocally(
      input = "play Kesariya on YouTube",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("play_song", ytSongRes?.action?.type)
    assertEquals("Kesariya", ytSongRes?.action?.target)
    assertEquals("youtube", ytSongRes?.action?.extra)

    val mapNavRes = OfflineCommandEngine.tryHandleLocally(
      input = "Mirpur 10 map e connect koro",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("navigate_maps", mapNavRes?.action?.type)
    assertEquals("Mirpur 10", mapNavRes?.action?.target)
  }

  @Test
  fun apiModelUpdaterMigratesDeprecatedModels() {
    assertEquals(
      ApiModelUpdater.DEFAULT_GEMINI_MODEL,
      ApiModelUpdater.migrateGeminiModelIfDeprecated("gemini-1.5-flash")
    )
    assertEquals(
      "gemini-3-flash-preview",
      ApiModelUpdater.migrateGeminiModelIfDeprecated("models/gemini-3-flash-preview")
    )
    assertEquals(
      ApiModelUpdater.DEFAULT_GROQ_MODEL,
      ApiModelUpdater.migrateGroqModelIfDeprecated("llama3-70b-8192")
    )
    assertEquals(
      "meta-llama/llama-4-scout-17b-16e-instruct",
      ApiModelUpdater.migrateGroqModelIfDeprecated("meta-llama/llama-4-scout-17b-16e-instruct")
    )
  }

  @Test
  fun apiModelUpdaterParsesLiveProviderJson() {
    val geminiJson = """
      {
        "models": [
          {
            "name": "models/gemini-2.5-flash",
            "displayName": "Gemini 2.5 Flash",
            "description": "Fast hybrid model",
            "supportedGenerationMethods": ["generateContent"]
          },
          {
            "name": "models/text-embedding-004",
            "displayName": "Embedding",
            "supportedGenerationMethods": ["embedContent"]
          },
          {
            "name": "models/gemini-3-flash-preview",
            "displayName": "Gemini 3 Flash Preview",
            "supportedGenerationMethods": ["generateContent"]
          }
        ]
      }
    """.trimIndent()
    val geminiParsed = ApiModelUpdater.parseGeminiModelsJson(geminiJson)
    assertEquals(2, geminiParsed.size)
    assertEquals("gemini-2.5-flash", geminiParsed.first().id)
    assertTrue(geminiParsed.any { it.id == "gemini-3-flash-preview" })

    val groqJson = """
      {
        "data": [
          {"id": "whisper-large-v3", "active": true, "owned_by": "OpenAI"},
          {"id": "llama-3.3-70b-versatile", "active": true, "owned_by": "Meta", "context_window": 131072},
          {"id": "meta-llama/llama-4-scout-17b-16e-instruct", "active": true, "owned_by": "Meta", "context_window": 131072},
          {"id": "old-inactive", "active": false, "owned_by": "Meta"}
        ]
      }
    """.trimIndent()
    val groqParsed = ApiModelUpdater.parseGroqModelsJson(groqJson)
    assertEquals(2, groqParsed.size)
    assertFalse(groqParsed.any { "whisper" in it.id })
    assertEquals("llama-3.3-70b-versatile", groqParsed.first().id)

    assertEquals("gemini-3-flash-preview", ApiModelUpdater.pickLatestGeminiModel(geminiParsed))
    assertEquals(
      "meta-llama/llama-4-scout-17b-16e-instruct",
      ApiModelUpdater.pickLatestGroqModel(groqParsed)
    )
  }

  @Test
  fun offlineEngineParsesNaturalBengaliAlarmAndTasks() {
    val tomorrowNoonRes = OfflineCommandEngine.tryHandleLocally(
      input = "একটা এলার্ম সেট করো কাল দুপুর ২টায় অফিসের মিটিং",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("set_alarm", tomorrowNoonRes?.action?.type)
    assertEquals("14:0|1", tomorrowNoonRes?.action?.extra)
    assertTrue(tomorrowNoonRes?.action?.target?.contains("অফিসের মিটিং") == true)

    val todayMorningRes = OfflineCommandEngine.tryHandleLocally(
      input = "আজকে সকাল ৮টায় আমার পড়ার কাজ এলাম সেট করো",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("set_alarm", todayMorningRes?.action?.type)
    assertEquals("8:0|0", todayMorningRes?.action?.extra)
    assertTrue(todayMorningRes?.action?.target?.contains("পড়ার") == true)

    val banglishDefaultHourRes = OfflineCommandEngine.tryHandleLocally(
      input = "ekta alam set koro kal sokal e amr bank kaj",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals("set_alarm", banglishDefaultHourRes?.action?.type)
    assertEquals("8:0|1", banglishDefaultHourRes?.action?.extra)
    assertTrue(banglishDefaultHourRes?.action?.target?.contains("bank") == true)
  }

  @Test
  fun voiceAudioHelperFiltersMaleVoicesAndWrapsPcmAudio() {
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-in-x-bnd-local"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-in-x-bne-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-bd-x-bng-local"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-bd-x-bnm-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("en-us-x-iom-local"))

    assertFalse(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-bd-x-ban-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("bn-bd-x-ban-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("bn-in-x-bna-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("bng-x-bnx-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Zephyr"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Aoede"))

    val pcm = ByteArray(480) { 0x11 }
    val (wavBytes, ext) = com.example.voice.VoiceAudioHelper.ensurePlayableAudio(
      pcm,
      "audio/L16;codec=pcm;rate=24000"
    )
    assertEquals("wav", ext)
    assertEquals(44 + pcm.size, wavBytes.size)
    assertEquals('R'.code.toByte(), wavBytes[0])
    assertEquals('I'.code.toByte(), wavBytes[1])
    assertEquals('F'.code.toByte(), wavBytes[2])
    assertEquals('F'.code.toByte(), wavBytes[3])
    assertEquals('W'.code.toByte(), wavBytes[8])
    assertEquals('A'.code.toByte(), wavBytes[9])
    assertEquals('V'.code.toByte(), wavBytes[10])
    assertEquals('E'.code.toByte(), wavBytes[11])
    assertEquals(24_000, com.example.voice.VoiceAudioHelper.parseSampleRate("audio/L16;codec=pcm;rate=24000"))

    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Sulafat"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Despina"))
    val cleaned = com.example.voice.VoiceAudioHelper.sanitizeForNaturalSpeech("**হ্যালো বস** 🌟 কেমন আছেন? — সব ঠিক!")
    assertEquals("হ্যালো বস কেমন আছেন? , সব ঠিক!", cleaned)

    assertEquals(com.example.data.prefs.PersonalityMode.GF_MODE, com.example.data.prefs.PersonalityMode.fromStored("CARING"))
    assertEquals(com.example.data.prefs.PersonalityMode.FRIENDLY, com.example.data.prefs.PersonalityMode.fromStored("BESTIE"))
    assertEquals(com.example.data.prefs.PersonalityMode.GF_MODE, com.example.data.prefs.PersonalityMode.fromStored("GF_MODE"))
  }

  @Test
  fun brainJsonParserAndQuestionGuardsWorkCorrectly() {
    val defaults = com.example.data.prefs.HumuSettings()
    assertEquals(0.95f, defaults.ttsRate, 0.001f)
    assertTrue(defaults.humanVoiceInChat)
    assertFalse(defaults.autoListenOnOpen)
    assertFalse(defaults.heyHumuEnabled)
    assertEquals(com.example.data.prefs.GeminiVoiceModel.GEMINI_AUTO.modelId, defaults.geminiVoiceModel)
    assertEquals(com.example.data.prefs.GeminiFemaleVoice.ZEPHYR.voiceId, defaults.geminiVoiceName)
    assertEquals(com.example.data.prefs.BrainEngine.AUTO_HYBRID, defaults.brainEngine)
    assertTrue(defaults.notificationAllowlist.isEmpty())

    val wakeWithCmd = com.example.voice.VoiceAudioHelper.extractWakeCommand("Hey HUMU open YouTube")
    assertTrue(wakeWithCmd.first)
    assertEquals("open YouTube", wakeWithCmd.second)
    val wakeBnOnly = com.example.voice.VoiceAudioHelper.extractWakeCommand("হেই হুমু")
    assertTrue(wakeBnOnly.first)
    assertEquals("", wakeBnOnly.second)
    assertFalse(com.example.voice.VoiceAudioHelper.extractWakeCommand("আজকে আবহাওয়া কেমন").first)

    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-bd-x-bnb-local"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("Orus"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Kalpana"))

    val fenced = """
      ```json
      {"reply":"হ্যালো বস, ইউটিউব খুলে দিয়েছি!","actionType":"open_app","actionTarget":"YouTube","actionExtra":""}
      ```
    """.trimIndent()
    val fencedParsed = BrainJsonParser.parse(fenced, "Groq")
    assertEquals("হ্যালো বস, ইউটিউব খুলে দিয়েছি!", fencedParsed.reply)
    assertEquals("open_app", fencedParsed.action?.type)
    assertEquals("YouTube", fencedParsed.action?.target)

    val plain = "ভালো আছি রাকিব বস! আপনি দুপুরের খাবার খেয়েছেন তো?"
    val plainParsed = BrainJsonParser.parse(plain, "Groq Fallback")
    assertEquals(plain, plainParsed.reply)
    assertTrue(plainParsed.actions.isEmpty())

    val songQuestion = OfflineCommandEngine.tryHandleLocally(
      input = "এই গানের নাম কি?",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals(null, songQuestion)

    val wifiQuestion = OfflineCommandEngine.tryHandleLocally(
      input = "আজকে ওয়াইফাই কেন এতো স্লো?",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals(null, wifiQuestion)

    val roadQuestion = OfflineCommandEngine.tryHandleLocally(
      input = "রাস্তায় আজকে জ্যাম কেন?",
      bossName = "Rakib Mahmud",
      languageMode = LanguageMode.BENGALI,
      forceConversationalFallback = false
    )
    assertEquals(null, roadQuestion)
  }

  @Test
  fun actionSafetyPolicyEnforcesAllowlistAndConfirmationGate() {
    assertTrue(ActionSafetyPolicy.isAllowedAction("scroll_down"))
    assertTrue(ActionSafetyPolicy.isAllowedAction("send_whatsapp"))
    assertFalse(ActionSafetyPolicy.isAllowedAction("exec_shell"))
    assertFalse(ActionSafetyPolicy.isAllowedAction("wipe_device"))

    assertTrue(ActionSafetyPolicy.requiresConfirmation(HumuAction("send_whatsapp", "Amma", "Aschi")))
    assertTrue(ActionSafetyPolicy.requiresConfirmation(HumuAction("send_sms", "01700000000", "Hello")))
    assertTrue(ActionSafetyPolicy.requiresConfirmation(HumuAction("send_email", "a@b.com", "Hi")))
    assertTrue(ActionSafetyPolicy.requiresConfirmation(HumuAction("dial", "Baba", "")))
    assertTrue(ActionSafetyPolicy.requiresConfirmation(HumuAction("lock_screen", "", "")))
    assertTrue(ActionSafetyPolicy.requiresConfirmation(HumuAction("open_website", "https://example.com", "")))
    assertTrue(ActionSafetyPolicy.requiresConfirmation(HumuAction("type_text", "Hello", "submit")))

    assertFalse(ActionSafetyPolicy.requiresConfirmation(HumuAction("scroll_down", "", "")))
    assertFalse(ActionSafetyPolicy.requiresConfirmation(HumuAction("torch_on", "", "")))
    assertFalse(ActionSafetyPolicy.requiresConfirmation(HumuAction("type_text", "Hello", "")))

    assertEquals(VoiceConfirmDecision.CONFIRM, ActionSafetyPolicy.parseVoiceConfirmation("হ্যাঁ পাঠাও"))
    assertEquals(VoiceConfirmDecision.CONFIRM, ActionSafetyPolicy.parseVoiceConfirmation("yes proceed"))
    assertEquals(VoiceConfirmDecision.CANCEL, ActionSafetyPolicy.parseVoiceConfirmation("না বাদ দাও"))
    assertEquals(VoiceConfirmDecision.CANCEL, ActionSafetyPolicy.parseVoiceConfirmation("cancel"))
    assertEquals(VoiceConfirmDecision.AMBIGUOUS, ActionSafetyPolicy.parseVoiceConfirmation("hmm maybe later"))

    val disallowedJson = """
      {
        "reply": "Test",
        "actionType": "exec_shell",
        "actionTarget": "rm -rf /",
        "steps": [
          {"actionType": "drop_db", "actionTarget": "all"},
          {"actionType": "scroll_down", "actionTarget": ""}
        ]
      }
    """.trimIndent()
    val filtered = BrainJsonParser.parse(disallowedJson, "Test")
    assertEquals(1, filtered.actions.size)
    assertEquals("scroll_down", filtered.actions.first().type)
  }

  @Test
  fun secretSanitizerAndProviderErrorClassificationWorkCleanly() {
    val leaked = "HTTP 401 Bearer gsk_supersecretkey12345 failed at https://api.example.com?key=AIzaSySecretToken123456 and sk-proj1234567890abcdef"
    val sanitized = SecretSanitizer.redactSecrets(leaked)
    assertFalse(sanitized.contains("gsk_supersecretkey12345"))
    assertFalse(sanitized.contains("AIzaSySecretToken123456"))
    assertFalse(sanitized.contains("sk-proj1234567890abcdef"))
    assertTrue(sanitized.contains("[REDACTED]"))

    assertEquals("https://api.groq.com/openai/v1", SecretSanitizer.validateHttpsBaseUrl("https://api.groq.com/openai/v1/"))
    assertEquals("http://localhost:8080/v1", SecretSanitizer.validateHttpsBaseUrl("http://localhost:8080/v1"))
    assertNull(SecretSanitizer.validateHttpsBaseUrl("http://insecure.example.com/v1"))
    assertNull(SecretSanitizer.validateHttpsBaseUrl("ftp://files.example.com"))

    val e401 = HumuBrainRepository.classifyHttpError("Gemini", 401, "API key not valid: AIzaFakeKey9999999")
    assertEquals(AiFailureKind.INVALID_KEY, e401.kind)
    assertFalse(e401.message.orEmpty().contains("AIzaFakeKey9999999"))

    val e403 = HumuBrainRepository.classifyHttpError("Gemini", 403, "App Check token rejected")
    assertEquals(AiFailureKind.AUTH_FORBIDDEN, e403.kind)

    val e429 = HumuBrainRepository.classifyHttpError("Groq", 429, "rate limit exceeded")
    assertEquals(AiFailureKind.RATE_LIMIT_QUOTA, e429.kind)

    val e404 = HumuBrainRepository.classifyHttpError("Groq", 404, "model_not_found")
    assertEquals(AiFailureKind.UNSUPPORTED_MODEL, e404.kind)

    val timeoutEx = HumuBrainRepository.classifyNetworkException("Groq", SocketTimeoutException("read timed out"))
    assertEquals(AiFailureKind.TIMEOUT, timeoutEx.kind)

    val offlineEx = HumuBrainRepository.classifyNetworkException("Gemini", UnknownHostException("api.groq.com"))
    assertEquals(AiFailureKind.OFFLINE, offlineEx.kind)
  }

  @Test
  fun fastWhisperAudioHelpersAndHybridVoiceRoutingWorksCleanly() {
    val loudSamples = ShortArray(512) { 2000 }
    val quietSamples = ShortArray(512) { 20 }
    val loudRms = com.example.voice.VoiceAudioHelper.computePcm16Rms(loudSamples, loudSamples.size)
    val quietRms = com.example.voice.VoiceAudioHelper.computePcm16Rms(quietSamples, quietSamples.size)
    assertEquals(2000.0, loudRms, 0.1)
    assertTrue(com.example.voice.VoiceAudioHelper.normalizeRmsToUi(loudRms) > 0.4f)
    assertEquals(0f, com.example.voice.VoiceAudioHelper.normalizeRmsToUi(quietRms), 0.001f)

    assertEquals(
      "হুমু কেমন আছো?",
      com.example.voice.VoiceAudioHelper.parseWhisperTranscriptJson("""{"text": "  হুমু কেমন আছো? "}""")
    )
    assertEquals("", com.example.voice.VoiceAudioHelper.parseWhisperTranscriptJson("""{"text": "Thank you."}"""))
    assertEquals("", com.example.voice.VoiceAudioHelper.parseWhisperTranscriptJson("""{"text": "..."}"""))
    assertEquals("", com.example.voice.VoiceAudioHelper.parseWhisperTranscriptJson("invalid json"))

    assertTrue(com.example.voice.VoiceAudioHelper.isScreenInspectionQuery("স্ক্রিনে কী লেখা আছে দেখো"))
    assertTrue(com.example.voice.VoiceAudioHelper.isScreenInspectionQuery("Please scroll down"))
    assertFalse(com.example.voice.VoiceAudioHelper.isScreenInspectionQuery("আজকে বাংলাদেশের সময় কত"))

    // Normal conversational voice turns always prefer Groq when Voice keys are configured
    assertTrue(
      HumuBrainRepository.shouldPreferGroqInHybrid(
        hasGroq = true,
        hasCustomGemini = true,
        isVoiceTurn = true,
        userMessage = "তুমি কেমন আছো হুমু?"
      )
    )
    // Screen inspection voice queries defer to custom Gemini first when custom Gemini is configured
    assertFalse(
      HumuBrainRepository.shouldPreferGroqInHybrid(
        hasGroq = true,
        hasCustomGemini = true,
        isVoiceTurn = true,
        userMessage = "স্ক্রিনে কী লেখা আছে পড়ে শোনাও"
      )
    )
    // Without custom Gemini, Groq still handles voice screen queries fast
    assertTrue(
      HumuBrainRepository.shouldPreferGroqInHybrid(
        hasGroq = true,
        hasCustomGemini = false,
        isVoiceTurn = true,
        userMessage = "স্ক্রিনে কী লেখা আছে"
      )
    )
    assertFalse(
      HumuBrainRepository.shouldPreferGroqInHybrid(
        hasGroq = false,
        hasCustomGemini = true,
        isVoiceTurn = true,
        userMessage = "হ্যালো"
      )
    )
  }

  @Test
  fun keySanitizerAndModelFilteringPreventHeaderAndSelectionBugs() {
    val dirtySingle = "  AIzaSyTestKey_12345\n\r\t \u200B\u00A0 বাংলা  "
    assertEquals("AIzaSyTestKey_12345", SecretSanitizer.sanitizeApiKey(dirtySingle))

    val dirtyCsv = " gsk_keyOne111\n ,  gsk_keyTwo222\u200B ,   "
    assertEquals("gsk_keyOne111,gsk_keyTwo222", SecretSanitizer.sanitizeCommaSeparatedKeys(dirtyCsv))

    val e413 = HumuBrainRepository.classifyHttpError("Groq", 413, "Request too large")
    assertEquals(AiFailureKind.RATE_LIMIT_QUOTA, e413.kind)

    val filteredGemini = ApiModelUpdater.pickLatestGeminiModel(
      listOf(
        com.example.ai.ApiModelOption("gemini-2.5-flash-native-audio-preview", "Native Audio"),
        com.example.ai.ApiModelOption("gemini-2.5-flash", "Gemini 2.5 Flash")
      )
    )
    assertEquals("gemini-2.5-flash", filteredGemini)

    val filteredGroq = ApiModelUpdater.pickLatestGroqModel(
      listOf(
        com.example.ai.ApiModelOption("compound-beta", "Compound"),
        com.example.ai.ApiModelOption("playai-tts-orpheus", "Orpheus"),
        com.example.ai.ApiModelOption("llama-3.3-70b-versatile", "Llama 3.3 70B")
      )
    )
    assertEquals("llama-3.3-70b-versatile", filteredGroq)
  }
}
