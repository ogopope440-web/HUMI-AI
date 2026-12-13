package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.OfflineCommandEngine
import com.example.data.prefs.LanguageMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("HUMU AI", appName)
  }

  @Test
  fun `offline engine parses Bengali scroll and open commands`() {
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
  }
}
