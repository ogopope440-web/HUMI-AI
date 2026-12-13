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

    val elevenModelsJson = """
      [
        {"model_id": "eleven_flash_v2_5", "name": "Eleven Flash v2.5", "can_do_text_to_speech": true},
        {"model_id": "eleven_multilingual_v2", "name": "Eleven Multilingual v2", "can_do_text_to_speech": true}
      ]
    """.trimIndent()
    val elevenParsed = ApiModelUpdater.parseElevenLabsModelsJson(elevenModelsJson)
    assertEquals(2, elevenParsed.size)
    assertEquals("eleven_multilingual_v2", elevenParsed.first().id)
  }
}
