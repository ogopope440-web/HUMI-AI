package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.ai.ActionSafetyPolicy
import com.example.ai.ApiModelUpdater
import com.example.ai.HumuAction
import com.example.data.db.ChatMessageEntity
import com.example.data.prefs.HumuSettings
import com.example.security.AndroidKeystoreSecretProtector
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ConnectionsSubScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.VoiceOrbScreen
import com.example.ui.theme.HumuAiTheme
import com.example.ui.viewmodel.AiTurnState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HumuUiRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun secretProtectorEncryptsAndDecryptsRoundTripAndLegacyPlaintext() {
        val protector = AndroidKeystoreSecretProtector()
        val rawSecret = "AIzaSyTestSecretKey1234567890"
        val protectedVal = protector.protect(rawSecret)
        assertTrue(AndroidKeystoreSecretProtector.isEncryptedPayload(protectedVal))
        assertFalse(protectedVal.contains(rawSecret))
        assertEquals(rawSecret, protector.unprotect(protectedVal))
        // Legacy plaintext passes through transparently for seamless migration
        assertEquals("gsk_legacy_plain_token", protector.unprotect("gsk_legacy_plain_token"))
    }

    @Test
    fun homeScreenShowsPermissionsPromptSpeakingControlsAndErrorRetry() {
        var retried = false
        var stoppedTts = false

        composeTestRule.setContent {
            HumuAiTheme {
                HomeScreen(
                    settings = HumuSettings(),
                    isLiveCallActive = false,
                    isListening = false,
                    isSpeaking = true,
                    activeSpokenText = "হ্যালো বস, কেমন আছেন?",
                    partialTranscript = "",
                    rmsLevel = 0.5f,
                    aiTurnState = AiTurnState.Error("নেটওয়ার্ক সমস্যা"),
                    voiceError = null,
                    isAccessibilityConnected = true,
                    hasPhonePermissions = false,
                    isOnline = true,
                    onTapOrb = {},
                    onRequestPhonePermissions = {},
                    onSendCommand = {},
                    onBossCheckIn = {},
                    onToggleTheme = {},
                    onCycleLanguage = {},
                    onOpenChatTab = {},
                    onOpenHistoryTab = {},
                    onOpenSettingsTab = {},
                    onDismissError = {},
                    onStopVoice = { stoppedTts = true },
                    onRetryLast = { retried = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("phone_permissions_chip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_tts_stop_btn").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("home_retry_btn").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        assertTrue(stoppedTts)
        assertTrue(retried)
    }

    @Test
    fun chatScreenSupportsEditableDraftPlaybackControlsStopRetryAndClearConfirm() {
        var sentMessage = ""
        var stoppedGeneration = false
        var pausedTts = false
        var clearedChat = false

        val msgs = listOf(
            ChatMessageEntity(id = 1L, isFromUser = true, text = "হ্যালো", engineUsed = "Rakib"),
            ChatMessageEntity(id = 2L, isFromUser = false, text = "হ্যালো বস!", engineUsed = "HUMU")
        )

        composeTestRule.setContent {
            HumuAiTheme {
                ChatScreen(
                    settings = HumuSettings(),
                    messages = msgs,
                    isListening = false,
                    isSpeaking = true,
                    aiTurnState = AiTurnState.Thinking,
                    onSendMessage = { sentMessage = it },
                    onTapMic = {},
                    onSpeakText = {},
                    onClearChat = { clearedChat = true },
                    isVoicePaused = false,
                    canReplayVoice = true,
                    draftTranscript = "আজকের আবহাওয়া",
                    onConsumeDraft = {},
                    onStopGeneration = { stoppedGeneration = true },
                    onPauseVoice = { pausedTts = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("chat_input_field").assertTextContains("আজকের আবহাওয়া")
        composeTestRule.onNodeWithTag("chat_input_field").performTextInput(" কেমন?")
        composeTestRule.onNodeWithTag("chat_send_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("আজকের আবহাওয়া কেমন?", sentMessage)

        composeTestRule.onNodeWithTag("chat_stop_btn").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("tts_pause_resume_btn").assertIsDisplayed().performClick()
        assertTrue(stoppedGeneration)
        assertTrue(pausedTts)

        // Clicking clear chat opens confirmation dialog instead of deleting immediately
        composeTestRule.onNodeWithTag("clear_chat_button").performClick()
        composeTestRule.waitForIdle()
        assertFalse(clearedChat)
        composeTestRule.onNodeWithTag("confirm_clear_chat_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_clear_chat_btn").performClick()
        composeTestRule.waitForIdle()
        assertTrue(clearedChat)
    }

    @Test
    fun voiceOrbAndPendingConfirmationGateWorkCorrectly() {
        var confirmed = false
        var cancelled = false
        val pending = ActionSafetyPolicy.buildConfirmationRequest(
            id = 42L,
            actions = listOf(HumuAction("send_whatsapp", "Amma", "Ami aschi"))
        )

        composeTestRule.setContent {
            HumuAiTheme {
                VoiceOrbScreen(
                    settings = HumuSettings(),
                    isLiveCallActive = true,
                    isMicMuted = false,
                    isListening = false,
                    isSpeaking = false,
                    isAccessibilityConnected = true,
                    partialTranscript = "",
                    latestReply = "",
                    rmsLevel = 0.2f,
                    aiTurnState = AiTurnState.Idle,
                    voiceError = null,
                    onTapOrb = {},
                    onMuteToggle = {},
                    onEndSession = {},
                    onMinimize = {},
                    onOpenAccessibility = {},
                    pendingConfirmation = pending,
                    onConfirmAction = { confirmed = true },
                    onCancelAction = { cancelled = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("orb_confirm_action_btn").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("orb_cancel_action_btn").assertIsDisplayed().performClick()
        assertTrue(confirmed)
        assertTrue(cancelled)

        confirmed = false
        cancelled = false
        composeTestRule.setContent {
            HumuAiTheme {
                PendingActionConfirmDialog(
                    confirmation = pending,
                    useBn = false,
                    onConfirm = { confirmed = true },
                    onCancel = { cancelled = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("pending_action_confirm_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithText("Confirm WhatsApp Message").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_sensitive_action_btn").performClick()
        composeTestRule.onNodeWithTag("cancel_sensitive_action_btn").performClick()
        assertTrue(confirmed)
        assertTrue(cancelled)
    }

    @Test
    fun connectionsSubScreenValidatesHttpsBaseUrlAndClearKeysDialog() {
        var clearedKeys = false
        var savedAndTestedVoice = false

        composeTestRule.setContent {
            HumuAiTheme {
                ConnectionsSubScreen(
                    settings = HumuSettings(
                        customGeminiApiKey = "AIzaTestKey123456789",
                        groqApiKey = "gsk_test123456789"
                    ),
                    geminiModels = ApiModelUpdater.defaultGeminiModels,
                    groqModels = ApiModelUpdater.defaultGroqModels,
                    isRefreshingModels = false,
                    testingProvider = null,
                    providerTestResults = emptyMap(),
                    keyTestStatus = null,
                    onBack = {},
                    onSetBrainEngine = {},
                    onSaveCustomGemini = { _, _ -> },
                    onSaveGroq = { _, _ -> },
                    onRefreshGeminiModels = {},
                    onRefreshGroqModels = {},
                    onTestApiKey = { _, _, _ -> },
                    onClearKeyStatus = {},
                    onClearAllKeys = { clearedKeys = true },
                    onSaveAndTestApiKey = { engine, _, _ ->
                        if (engine == com.example.data.prefs.BrainEngine.GROQ_FAST) {
                            savedAndTestedVoice = true
                        }
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Brain key").assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_gemini_key_btn").assertTextContains("Save brain key")
        composeTestRule.onNodeWithTag("gemini_key_visibility_btn").assertIsDisplayed().performClick()

        composeTestRule.onNodeWithTag("connections_list").performScrollToNode(hasTestTag("test_groq_key_btn"))
        composeTestRule.onNodeWithText("Voice keys").assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_groq_key_btn").assertTextContains("Save voice keys")
        composeTestRule.onNodeWithTag("test_groq_key_btn").performClick()
        composeTestRule.waitForIdle()
        assertTrue(savedAndTestedVoice)

        composeTestRule.onNodeWithTag("connections_list").performScrollToNode(hasTestTag("custom_base_url_input"))
        composeTestRule.onNodeWithTag("custom_base_url_input").performTextInput("http://insecure.example.com")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Base URL must start with https://").assertIsDisplayed()

        composeTestRule.onNodeWithTag("connections_list").performScrollToNode(hasTestTag("clear_all_keys_btn"))
        composeTestRule.onNodeWithTag("clear_all_keys_btn").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clear_keys_confirm_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("confirm_clear_keys_btn").performClick()
        composeTestRule.waitForIdle()
        assertTrue(clearedKeys)
    }
}
