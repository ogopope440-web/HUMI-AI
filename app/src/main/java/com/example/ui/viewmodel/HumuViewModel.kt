package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.HumuLiveAgentRuntime
import com.example.ai.ApiKeyTestResult
import com.example.ai.ApiModelOption
import com.example.ai.PendingActionConfirmation
import com.example.data.db.AgentMemoryEntity
import com.example.data.db.ChatMessageEntity
import com.example.data.db.CheckInEntity
import com.example.data.db.CommandLogEntity
import com.example.data.prefs.BrainEngine
import com.example.data.prefs.FemaleVoicePreset
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.data.prefs.PersonalityMode
import com.example.data.prefs.ResponseStyle
import com.example.data.prefs.ThemeMode
import com.example.device.DeviceController
import com.example.device.InstalledAppInfo
import com.example.voice.HumuVoiceManager
import com.example.voice.VoiceOption
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

sealed interface AiTurnState {
    data object Idle : AiTurnState
    data object Thinking : AiTurnState
    data class Error(val message: String) : AiTurnState
}

class HumuViewModel(application: Application) : AndroidViewModel(application) {

    private val runtime = HumuLiveAgentRuntime.getInstance(application)

    val deviceController: DeviceController = runtime.deviceController
    val voiceManager: HumuVoiceManager = runtime.voiceManager

    val settings: StateFlow<HumuSettings> = runtime.settings

    val messages: StateFlow<List<ChatMessageEntity>> = runtime.messagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val checkIns: StateFlow<List<CheckInEntity>> = runtime.checkInsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val commandLogs: StateFlow<List<CommandLogEntity>> = runtime.commandLogsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val agentMemories: StateFlow<List<AgentMemoryEntity>> = runtime.memoriesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val installedApps: StateFlow<List<InstalledAppInfo>> = runtime.installedApps
    val isTorchOn: StateFlow<Boolean> = runtime.isTorchOn
    val isAccessibilityConnected: StateFlow<Boolean> = runtime.isAccessibilityConnected
    val activePackage: StateFlow<String> = runtime.activePackage

    val isListening: StateFlow<Boolean> = runtime.isListening
    val isSpeaking: StateFlow<Boolean> = runtime.isSpeaking
    val isVoicePaused: StateFlow<Boolean> = runtime.isVoicePaused
    val canReplayVoice: StateFlow<Boolean> = runtime.canReplayVoice
    val activeSpokenText: StateFlow<String> = runtime.activeSpokenText
    val partialTranscript: StateFlow<String> = runtime.partialTranscript
    val draftTranscript: StateFlow<String> = runtime.draftTranscript
    val rmsLevel: StateFlow<Float> = runtime.rmsLevel
    val voiceError: StateFlow<String?> = runtime.voiceError
    val activeVoiceStatus: StateFlow<String> = runtime.activeVoiceStatus
    val availableVoices: StateFlow<List<VoiceOption>> = runtime.availableVoices

    val isLiveCallActive: StateFlow<Boolean> = runtime.isLiveCallActive
    val isMicMuted: StateFlow<Boolean> = runtime.isMicMuted
    val aiTurnState: StateFlow<AiTurnState> = runtime.aiTurnState
    val pendingConfirmation: StateFlow<PendingActionConfirmation?> = runtime.pendingConfirmation
    val keyTestStatus: StateFlow<String?> = runtime.keyTestStatus
    val testingProvider: StateFlow<String?> = runtime.testingProvider
    val providerTestResults: StateFlow<Map<String, ApiKeyTestResult>> = runtime.providerTestResults
    val needsAccessibilityBanner: StateFlow<Boolean> = runtime.needsAccessibilityBanner
    val isOnline: StateFlow<Boolean> = runtime.isOnline
    val geminiModels: StateFlow<List<ApiModelOption>> = runtime.geminiModels
    val groqModels: StateFlow<List<ApiModelOption>> = runtime.groqModels
    val isRefreshingModels: StateFlow<Boolean> = runtime.isRefreshingModels
    val isCheckingVoiceModels: StateFlow<Boolean> = runtime.isCheckingVoiceModels
    val voiceModelCheckStatus: StateFlow<String?> = runtime.voiceModelCheckStatus

    fun setAppInForeground(inForeground: Boolean) = runtime.setAppInForeground(inForeground)

    fun refreshConnectivityAndAccessibility() = runtime.refreshConnectivityAndAccessibility()

    fun startLiveCall() = runtime.startLiveCall()

    fun endLiveCall() = runtime.endLiveCall()

    fun toggleLiveMute() = runtime.toggleLiveMute()

    fun onLiveOrbTapped() = runtime.onLiveOrbTapped()

    fun startVoiceCapture() = runtime.startLiveCall()

    fun startVoiceDraftCapture() = runtime.startVoiceDraftCapture()

    fun clearDraftTranscript() = runtime.clearDraftTranscript()

    fun stopVoiceCapture() = runtime.stopVoiceCapture()

    fun pauseVoice() = runtime.pauseVoice()

    fun resumeVoice() = runtime.resumeVoice()

    fun stopVoicePlayback() = runtime.stopVoicePlayback()

    fun replayLastVoice() = runtime.replayLastVoice()

    fun cancelGeneration() = runtime.cancelGeneration()

    fun regenerateLastReply() = runtime.regenerateLastReply()

    fun confirmPendingAction() = runtime.confirmPendingAction()

    fun cancelPendingAction() = runtime.cancelPendingAction()

    fun sendUserMessage(rawText: String, fromVoice: Boolean = false) =
        runtime.sendUserMessage(rawText, fromVoice)

    fun executeQuickControl(type: String, target: String = "", extra: String = "") =
        runtime.executeQuickControl(type, target, extra)

    fun deleteMemory(id: Long) = runtime.deleteMemory(id)

    fun clearMemories() = runtime.clearMemories()

    fun submitBossCheckIn(mood: String, note: String = "") = runtime.submitBossCheckIn(mood, note)

    fun buildBossGreeting(s: HumuSettings): String = runtime.buildBossGreeting(s)

    fun toggleThemeQuick() = runtime.toggleThemeQuick()

    fun setThemeMode(mode: ThemeMode) = runtime.setThemeMode(mode)

    fun setLanguageMode(mode: LanguageMode) = runtime.setLanguageMode(mode)

    fun setBrainEngine(engine: BrainEngine) = runtime.setBrainEngine(engine)

    fun setPersonalityMode(mode: PersonalityMode) = runtime.setPersonalityMode(mode)

    fun setResponseStyle(style: ResponseStyle) = runtime.setResponseStyle(style)

    fun saveCustomGemini(apiKey: String, model: String) = runtime.saveCustomGemini(apiKey, model)

    fun saveGroq(apiKey: String, model: String) = runtime.saveGroq(apiKey, model)

    fun clearAllApiKeys() = runtime.clearAllApiKeys()

    fun updateNetworkAndModelParams(
        baseUrl: String,
        timeoutSec: Int,
        temperature: Float,
        maxOutputTokens: Int
    ) = runtime.updateNetworkAndModelParams(baseUrl, timeoutSec, temperature, maxOutputTokens)

    fun updateRetentionLimit(limit: Int) = runtime.updateRetentionLimit(limit)

    fun updateNotificationAllowlist(packages: Set<String>) = runtime.updateNotificationAllowlist(packages)

    suspend fun buildExportTranscriptText(): String = runtime.buildExportTranscriptText()

    suspend fun buildExportTranscriptJson(): String = runtime.buildExportTranscriptJson()

    fun refreshGeminiModels(apiKeyOverride: String? = null) = runtime.refreshGeminiModels(apiKeyOverride)

    fun refreshGroqModels(apiKeyOverride: String? = null) = runtime.refreshGroqModels(apiKeyOverride)

    fun setGeminiVoice(voiceId: String) = runtime.setGeminiVoice(voiceId)

    fun setGeminiVoiceModel(modelId: String) = runtime.setGeminiVoiceModel(modelId)

    fun setHumanVoiceInChat(enabled: Boolean) = runtime.setHumanVoiceInChat(enabled)

    fun setAutoListenOnOpen(enabled: Boolean) = runtime.setAutoListenOnOpen(enabled)

    fun setHeyHumuEnabled(enabled: Boolean) = runtime.setHeyHumuEnabled(enabled)

    fun checkLiveAndNaturalVoiceModels() = runtime.checkLiveAndNaturalVoiceModels()

    fun previewGeminiVoice(voiceId: String) = runtime.previewGeminiVoice(voiceId)

    fun refreshDeviceVoices() = runtime.refreshDeviceVoices()

    fun applyFemaleVoicePreset(preset: FemaleVoicePreset) = runtime.applyFemaleVoicePreset(preset)

    fun previewSpecificVoice(
        voiceName: String,
        pitch: Float = settings.value.ttsPitch,
        rate: Float = settings.value.ttsRate
    ) = runtime.previewSpecificVoice(voiceName, pitch, rate)

    fun saveAndTestApiKey(engine: BrainEngine, apiKey: String, model: String) =
        runtime.saveAndTestApiKey(engine, apiKey, model)

    fun testApiKey(engine: BrainEngine, apiKey: String, model: String) =
        runtime.testApiKey(engine, apiKey, model)

    fun clearKeyTestStatus() = runtime.clearKeyTestStatus()

    fun updateVoiceSettings(
        pitch: Float,
        rate: Float,
        volume: Float,
        voiceName: String,
        autoSpeak: Boolean,
        autoListen: Boolean
    ) = runtime.updateVoiceSettings(pitch, rate, volume, voiceName, autoSpeak, autoListen)

    fun previewFemaleVoice() = runtime.previewFemaleVoice()

    fun updateBossProfile(name: String, remindersEnabled: Boolean) =
        runtime.updateBossProfile(name, remindersEnabled)

    fun refreshInstalledApps() = runtime.refreshInstalledApps()

    fun clearChatHistory() = runtime.clearChatHistory()

    fun dismissError() = runtime.dismissError()
}
