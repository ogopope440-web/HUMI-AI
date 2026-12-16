package com.example

import com.example.ai.ApiModelUpdater
import com.example.ai.OfflineCommandEngine
import com.example.data.prefs.LanguageMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    // Confirmed Bengali & English male TTS voices must be blocked
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-in-x-bnd-local"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-in-x-bne-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-bd-x-bng-local"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-bd-x-bnm-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("en-us-x-iom-local"))

    // Confirmed Bengali & English & Gemini female voices must be accepted
    assertFalse(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-bd-x-ban-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("bn-bd-x-ban-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("bn-in-x-bna-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("bng-x-bnx-network"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Zephyr"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Aoede"))

    // Raw 24kHz PCM bytes must be wrapped with a valid 44-byte RIFF/WAVE header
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

    // Expanded female voices + natural speech cleanup
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Sulafat"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Despina"))
    val cleaned = com.example.voice.VoiceAudioHelper.sanitizeForNaturalSpeech("**হ্যালো বস** 🌟 কেমন আছেন? — সব ঠিক!")
    assertEquals("হ্যালো বস কেমন আছেন? , সব ঠিক!", cleaned)

    // Backward-compatible PersonalityMode migration
    assertEquals(com.example.data.prefs.PersonalityMode.GF_MODE, com.example.data.prefs.PersonalityMode.fromStored("CARING"))
    assertEquals(com.example.data.prefs.PersonalityMode.FRIENDLY, com.example.data.prefs.PersonalityMode.fromStored("BESTIE"))
    assertEquals(com.example.data.prefs.PersonalityMode.GF_MODE, com.example.data.prefs.PersonalityMode.fromStored("GF_MODE"))
  }

  @Test
  fun brainJsonParserAndQuestionGuardsWorkCorrectly() {
    // Default speech speed must be 95% (0.95f), humanVoiceInChat ON, GEMINI_AUTO, and hybrid brain
    val defaults = com.example.data.prefs.HumuSettings()
    assertEquals(0.95f, defaults.ttsRate, 0.001f)
    assertTrue(defaults.humanVoiceInChat)
    assertEquals(com.example.data.prefs.GeminiVoiceModel.GEMINI_AUTO.modelId, defaults.geminiVoiceModel)
    assertEquals(com.example.data.prefs.GeminiFemaleVoice.ZEPHYR.voiceId, defaults.geminiVoiceName)
    assertEquals(com.example.data.prefs.BrainEngine.AUTO_HYBRID, defaults.brainEngine)

    // Wake phrase detection ("Hey HUMU" / "হেই হুমু")
    val wakeWithCmd = com.example.voice.VoiceAudioHelper.extractWakeCommand("Hey HUMU open YouTube")
    assertTrue(wakeWithCmd.first)
    assertEquals("open YouTube", wakeWithCmd.second)
    val wakeBnOnly = com.example.voice.VoiceAudioHelper.extractWakeCommand("হেই হুমু")
    assertTrue(wakeBnOnly.first)
    assertEquals("", wakeBnOnly.second)
    assertFalse(com.example.voice.VoiceAudioHelper.extractWakeCommand("আজকে আবহাওয়া কেমন").first)

    // Expanded male voice rejection
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("bn-bd-x-bnb-local"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyMaleVoiceSignal("Orus"))
    assertTrue(com.example.voice.VoiceAudioHelper.isLikelyFemaleVoiceSignal("Kalpana"))

    // Markdown fenced JSON parses cleanly
    val fenced = """
      ```json
      {"reply":"হ্যালো বস, ইউটিউব খুলে দিয়েছি!","actionType":"open_app","actionTarget":"YouTube","actionExtra":""}
      ```
    """.trimIndent()
    val fencedParsed = com.example.ai.BrainJsonParser.parse(fenced, "Groq")
    assertEquals("হ্যালো বস, ইউটিউব খুলে দিয়েছি!", fencedParsed.reply)
    assertEquals("open_app", fencedParsed.action?.type)
    assertEquals("YouTube", fencedParsed.action?.target)

    // Plain conversational response when Groq retries without response_format recovers cleanly
    val plain = "ভালো আছি রাকিব বস! আপনি দুপুরের খাবার খেয়েছেন তো?"
    val plainParsed = com.example.ai.BrainJsonParser.parse(plain, "Groq Fallback")
    assertEquals(plain, plainParsed.reply)
    assertTrue(plainParsed.actions.isEmpty())

    // Informational questions must NOT be hijacked into wrong device actions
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
}
