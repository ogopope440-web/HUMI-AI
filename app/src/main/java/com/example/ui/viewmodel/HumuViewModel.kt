package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.accessibility.HumuAccessibilityBridge
import com.example.ai.ApiModelOption
import com.example.ai.ApiModelUpdater
import com.example.ai.ElevenRemoteVoice
import com.example.ai.HumuAction
import com.example.ai.HumuBrainRepository
import com.example.ai.OfflineCommandEngine
import com.example.checkin.CheckInScheduler
import com.example.data.db.ChatMessageEntity
import com.example.data.db.CheckInEntity
import com.example.data.db.CommandLogEntity
import com.example.data.db.HumuDatabase
import com.example.data.prefs.BrainEngine
import com.example.data.prefs.FemaleVoicePreset
import com.example.data.prefs.HumuPreferencesRepository
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.data.prefs.PersonalityMode
import com.example.data.prefs.ResponseStyle
import com.example.data.prefs.ThemeMode
import com.example.device.DeviceActionResult
import com.example.device.DeviceController
import com.example.device.InstalledAppInfo
import com.example.voice.HumuVoiceManager
import com.example.voice.VoiceOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

sealed interface AiTurnState {
    data object Idle : AiTurnState
    data object Thinking : AiTurnState
    data class Error(val message: String) : AiTurnState
}

class HumuViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = HumuDatabase.getInstance(application).humuDao()
    private val prefsRepo = HumuPreferencesRepository(application)
    private val brainRepo = HumuBrainRepository(application)
    val deviceController = DeviceController(application)
    val voiceManager = HumuVoiceManager(application)

    val settings: StateFlow<HumuSettings> = prefsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = HumuSettings()
    )

    val messages: StateFlow<List<ChatMessageEntity>> = dao.observeMessages().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val checkIns: StateFlow<List<CheckInEntity>> = dao.observeCheckIns().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val commandLogs: StateFlow<List<CommandLogEntity>> = dao.observeCommandLogs().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val installedApps: StateFlow<List<InstalledAppInfo>> = deviceController.installedApps
    val isTorchOn: StateFlow<Boolean> = deviceController.isTorchOn
    val isAccessibilityConnected: StateFlow<Boolean> = HumuAccessibilityBridge.isConnected
    val activePackage: StateFlow<String> = HumuAccessibilityBridge.activePackage

    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val rmsLevel: StateFlow<Float> = voiceManager.rmsLevel
    val voiceError: StateFlow<String?> = voiceManager.voiceError
    val availableVoices: StateFlow<List<VoiceOption>> = voiceManager.availableVoices

    private val _aiTurnState = MutableStateFlow<AiTurnState>(AiTurnState.Idle)
    val aiTurnState: StateFlow<AiTurnState> = _aiTurnState.asStateFlow()

    private val _keyTestStatus = MutableStateFlow<String?>(null)
    val keyTestStatus: StateFlow<String?> = _keyTestStatus.asStateFlow()

    private val _needsAccessibilityBanner = MutableStateFlow(false)
    val needsAccessibilityBanner: StateFlow<Boolean> = _needsAccessibilityBanner.asStateFlow()

    private val _isOnline = MutableStateFlow(brainRepo.isNetworkAvailable())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _geminiModels = MutableStateFlow(ApiModelUpdater.defaultGeminiModels)
    val geminiModels: StateFlow<List<ApiModelOption>> = _geminiModels.asStateFlow()

    private val _groqModels = MutableStateFlow(ApiModelUpdater.defaultGroqModels)
    val groqModels: StateFlow<List<ApiModelOption>> = _groqModels.asStateFlow()

    private val _elevenLabsModels = MutableStateFlow(ApiModelUpdater.defaultElevenLabsModels)
    val elevenLabsModels: StateFlow<List<ApiModelOption>> = _elevenLabsModels.asStateFlow()

    private val _elevenRemoteVoices = MutableStateFlow<List<ElevenRemoteVoice>>(emptyList())
    val elevenRemoteVoices: StateFlow<List<ElevenRemoteVoice>> = _elevenRemoteVoices.asStateFlow()

    private val _isRefreshingModels = MutableStateFlow(false)
    val isRefreshingModels: StateFlow<Boolean> = _isRefreshingModels.asStateFlow()

    init {
        viewModelScope.launch {
            deviceController.refreshInstalledApps()
        }
        viewModelScope.launch {
            settings.collect { current ->
                voiceManager.applyVoiceConfig(
                    pitch = current.ttsPitch,
                    rate = current.ttsRate,
                    volume = current.voiceVolume,
                    voiceName = current.selectedVoiceName,
                    languageMode = current.languageMode,
                    elevenApiKey = current.elevenLabsApiKey,
                    elevenVoice = current.elevenLabsVoiceId,
                    elevenModel = current.elevenLabsModel
                )
                CheckInScheduler.scheduleCheckIns(getApplication(), current.checkInRemindersEnabled)
            }
        }
        seedWelcomeIfEmpty()
    }

    private fun seedWelcomeIfEmpty() {
        viewModelScope.launch {
            val existing = dao.getRecentMessages(1)
            if (existing.isEmpty()) {
                val greeting = buildBossGreeting(settings.value)
                dao.insertMessage(
                    ChatMessageEntity(
                        isFromUser = false,
                        text = greeting,
                        actionLabel = "Boss Check-in",
                        engineUsed = "HUMU"
                    )
                )
            }
        }
    }

    fun refreshConnectivityAndAccessibility() {
        _isOnline.value = brainRepo.isNetworkAvailable()
        val enabled = HumuAccessibilityBridge.isServiceEnabledInSettings(getApplication())
        if (enabled) {
            _needsAccessibilityBanner.value = false
        }
    }

    fun startVoiceCapture() {
        voiceManager.clearError()
        val current = settings.value
        val preferOffline = current.brainEngine == BrainEngine.OFFLINE_LOCAL || !brainRepo.isNetworkAvailable()
        voiceManager.startListening(
            languageMode = current.languageMode,
            preferOffline = preferOffline
        ) { transcript ->
            sendUserMessage(transcript)
        }
    }

    fun stopVoiceCapture() {
        voiceManager.stopListening()
    }

    fun toggleSpeechOrMic(hasMicPermission: Boolean, requestMic: () -> Unit) {
        if (isSpeaking.value) {
            voiceManager.stopSpeaking()
            return
        }
        if (isListening.value) {
            stopVoiceCapture()
            return
        }
        if (!hasMicPermission) {
            requestMic()
            return
        }
        startVoiceCapture()
    }

    fun sendUserMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        viewModelScope.launch {
            _isOnline.value = brainRepo.isNetworkAvailable()
            _aiTurnState.value = AiTurnState.Thinking

            dao.insertMessage(
                ChatMessageEntity(
                    isFromUser = true,
                    text = text,
                    engineUsed = "Rakib"
                )
            )

            val currentSettings = settings.value
            val history = dao.getRecentMessages(12).reversed()
            val screenContext = buildString {
                val pkg = activePackage.value
                if (pkg.isNotBlank()) append("Active app package: $pkg. ")
                val screenText = HumuAccessibilityBridge.serviceOrNull()?.readRichScreenContext(35).orEmpty()
                if (screenText.isNotBlank()) append("Visible UI: $screenText")
            }
            val appsSummary = installedApps.value.take(65).joinToString(", ") { it.appName }

            try {
                val result = brainRepo.askHumu(
                    userMessage = text,
                    history = history,
                    settings = currentSettings,
                    screenContext = screenContext,
                    installedAppsSummary = appsSummary
                )

                var finalReply = result.reply
                var actionBadge: String? = null

                result.action?.let { action ->
                    val exec = executeAction(action)
                    actionBadge = action.type.replace("_", " ").replaceFirstChar { it.uppercase() }
                    dao.insertCommandLog(
                        CommandLogEntity(
                            commandType = action.type,
                            summary = exec.message,
                            succeeded = exec.success
                        )
                    )
                    if (exec.requiresAccessibility) {
                        _needsAccessibilityBanner.value = true
                        finalReply = exec.message
                    } else if (action.type == "read_screen" || !exec.success) {
                        finalReply = exec.message
                    }
                }

                dao.insertMessage(
                    ChatMessageEntity(
                        isFromUser = false,
                        text = finalReply,
                        actionLabel = actionBadge,
                        engineUsed = result.engineLabel
                    )
                )
                _aiTurnState.value = AiTurnState.Idle

                if (currentSettings.autoSpeakReplies) {
                    voiceManager.speak(finalReply, currentSettings.languageMode)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI inference error", e)
                // Graceful fallback to Offline engine only when network/cloud unavailable, otherwise surface transparent error
                val errMsg = e.localizedMessage ?: "AI request failed."
                _aiTurnState.value = AiTurnState.Error(errMsg)
                dao.insertMessage(
                    ChatMessageEntity(
                        isFromUser = false,
                        text = "Boss, AI connect korte problem hoyeche: $errMsg",
                        actionLabel = "Error",
                        engineUsed = currentSettings.brainEngine.title
                    )
                )
            }
        }
    }

    fun executeQuickControl(type: String, target: String = "", extra: String = "") {
        viewModelScope.launch {
            val action = HumuAction(type, target, extra)
            val result = executeAction(action)
            dao.insertCommandLog(
                CommandLogEntity(
                    commandType = type,
                    summary = result.message,
                    succeeded = result.success
                )
            )
            if (result.requiresAccessibility) {
                _needsAccessibilityBanner.value = true
            }
            if (settings.value.autoSpeakReplies) {
                voiceManager.speak(result.message, settings.value.languageMode)
            }
        }
    }

    private suspend fun executeAction(action: HumuAction): DeviceActionResult {
        return when (action.type) {
            "open_app" -> deviceController.launchAppByName(action.target)
            "open_website" -> deviceController.openWebsite(action.target)
            "scroll_down", "scroll_up", "scroll_left", "scroll_right",
            "back", "home", "recents", "notifications", "quick_settings",
            "screenshot", "lock_screen", "power_menu", "read_screen",
            "tap_text", "type_text" -> deviceController.performScreenCommand(action.type, action.target, action.extra)
            "torch_on" -> deviceController.toggleFlashlight(true)
            "torch_off" -> deviceController.toggleFlashlight(false)
            "volume_up" -> deviceController.adjustVolume("up")
            "volume_down" -> deviceController.adjustVolume("down")
            "volume_mute" -> deviceController.adjustVolume("mute")
            "volume_unmute" -> deviceController.adjustVolume("unmute")
            "send_sms" -> deviceController.sendMessage(action.target, action.extra, viaWhatsApp = false)
            "send_whatsapp" -> deviceController.sendMessage(action.target, action.extra, viaWhatsApp = true)
            "dial" -> deviceController.openDialer(action.target)
            "settings_panel" -> deviceController.openSettingsPanel(action.target.ifBlank { "main" })
            "play_song" -> deviceController.playSong(action.target, action.extra)
            "media_control" -> deviceController.dispatchMediaControl(action.extra.ifBlank { "toggle" })
            "search_web" -> deviceController.searchWeb(action.target)
            "set_alarm" -> {
                val parts = action.extra.split(":")
                val hour = parts.getOrNull(0)?.toIntOrNull() ?: 7
                val min = parts.getOrNull(1)?.toIntOrNull() ?: 0
                deviceController.setAlarm(hour, min, action.target)
            }
            else -> DeviceActionResult(true, "Done")
        }
    }

    fun submitBossCheckIn(mood: String, note: String = "") {
        viewModelScope.launch {
            val current = settings.value
            val firstName = current.bossName.substringBefore(" ").ifBlank { "Rakib" }
            val useBn = current.languageMode != LanguageMode.ENGLISH

            val caringReply = when (mood) {
                "Great" -> if (useBn) {
                    "আলহামদুলিল্লাহ! শুনে অনেক ভালো লাগল $firstName বস। এভাবেই হাসিখুশি থাকুন আর কাজে মন দিন!"
                } else {
                    "Alhamdulillah! So happy to hear you're feeling great, $firstName Boss!"
                }
                "Tired" -> if (useBn) {
                    "একটু রেস্ট নিন $firstName বস। এক গ্লাস পানি খান আর চোখ বন্ধ করে ৫ মিনিট বিশ্রাম নিন।"
                } else {
                    "Please rest a little, $firstName Boss. Drink water and take a 5-minute break."
                }
                "Busy" -> if (useBn) {
                    "কাজের চাপ বেশি থাকলে আমাকে বলুন বস! মেসেজ পাঠানো বা অ্যাপ খোলার কাজ আমি করে দিচ্ছি।"
                } else {
                    "Tell me what to handle, $firstName Boss! I can open apps and manage tasks for you."
                }
                else -> if (useBn) {
                    "মন খারাপ করবেন না $firstName বস, সব ঠিক হয়ে যাবে। আমি হুমু সবসময় আপনার পাশে আছি!"
                } else {
                    "Cheer up, $firstName Boss! I'm HUMU and I'm always right here with you."
                }
            }

            dao.insertCheckIn(
                CheckInEntity(
                    mood = mood,
                    note = note.ifBlank { mood },
                    humuReply = caringReply
                )
            )
            dao.insertMessage(
                ChatMessageEntity(
                    isFromUser = false,
                    text = caringReply,
                    actionLabel = "Boss Check-in ($mood)",
                    engineUsed = "HUMU Care"
                )
            )
            if (current.autoSpeakReplies) {
                voiceManager.speak(caringReply, current.languageMode)
            }
        }
    }

    fun buildBossGreeting(s: HumuSettings): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val firstName = s.bossName.substringBefore(" ").ifBlank { "Rakib" }
        return if (s.languageMode == LanguageMode.ENGLISH) {
            when (hour) {
                in 5..11 -> "Good morning, $firstName Boss! Have you had breakfast yet? Tap my orb whenever you need me."
                in 12..16 -> "Good afternoon, $firstName Boss! How is your day going? Remember to stay hydrated."
                in 17..20 -> "Good evening, $firstName Boss! Need me to check messages, open apps, or chat?"
                else -> "Hey $firstName Boss, it's getting late! Don't overwork yourself—I'm here if you need anything."
            }
        } else {
            when (hour) {
                in 5..11 -> "আসসালামু আলাইকুম $firstName বস! শুভ সকাল। সকালের নাস্তা করেছেন তো? আজকে কী কাজ করব বলুন!"
                in 12..16 -> "শুভ দুপুর $firstName বস! কাজ কেমন চলছে? দুপুরের খাবার আর পানি খেয়েছেন তো?"
                in 17..20 -> "শুভ সন্ধ্যা $firstName বস! কেমন আছেন? ফোন কন্ট্রোল বা কোনো কথা বলার থাকলে ট্যাপ করে বলুন।"
                else -> "শুভ রাত্রি $firstName বস! অনেক রাত হয়েছে, নিজের খেয়াল রাখবেন। কোনো দরকার হলে আমাকে বলুন।"
            }
        }
    }

    fun toggleThemeQuick() {
        viewModelScope.launch {
            val next = when (settings.value.themeMode) {
                ThemeMode.DARK -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.DARK
                ThemeMode.SYSTEM -> ThemeMode.LIGHT
            }
            prefsRepo.updateThemeMode(next)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.updateThemeMode(mode) }
    }

    fun setLanguageMode(mode: LanguageMode) {
        viewModelScope.launch { prefsRepo.updateLanguageMode(mode) }
    }

    fun setBrainEngine(engine: BrainEngine) {
        viewModelScope.launch { prefsRepo.updateBrainEngine(engine) }
    }

    fun setPersonalityMode(mode: PersonalityMode) {
        viewModelScope.launch { prefsRepo.updatePersonality(mode) }
    }

    fun setResponseStyle(style: ResponseStyle) {
        viewModelScope.launch { prefsRepo.updateResponseStyle(style) }
    }

    fun saveCustomGemini(apiKey: String, model: String) {
        viewModelScope.launch {
            val cleanModel = ApiModelUpdater.migrateGeminiModelIfDeprecated(model)
            prefsRepo.updateCustomGeminiConfig(apiKey, cleanModel)
            _keyTestStatus.value = "Gemini key saved ($cleanModel)."
            if (apiKey.isNotBlank()) {
                refreshGeminiModelsInternal(apiKey)
            }
        }
    }

    fun saveGroq(apiKey: String, model: String) {
        viewModelScope.launch {
            val cleanModel = ApiModelUpdater.migrateGroqModelIfDeprecated(model)
            prefsRepo.updateGroqConfig(apiKey, cleanModel)
            _keyTestStatus.value = "Groq key(s) saved ($cleanModel)."
            if (apiKey.isNotBlank()) {
                refreshGroqModelsInternal(apiKey)
            }
        }
    }

    fun saveElevenLabs(
        apiKey: String,
        voiceId: String,
        model: String = settings.value.elevenLabsModel
    ) {
        viewModelScope.launch {
            val cleanModel = ApiModelUpdater.normalizeElevenLabsModel(model)
            prefsRepo.updateElevenLabsConfig(apiKey, voiceId, cleanModel)
            _keyTestStatus.value = "ElevenLabs config saved ($cleanModel)."
            if (apiKey.isNotBlank()) {
                refreshElevenLabsCatalogInternal(apiKey)
            }
        }
    }

    fun refreshGeminiModels(apiKeyOverride: String? = null) {
        viewModelScope.launch {
            val key = (apiKeyOverride ?: settings.value.customGeminiApiKey).trim()
            if (key.isEmpty()) {
                _geminiModels.value = ApiModelUpdater.defaultGeminiModels
                _keyTestStatus.value = "Built-in Gemini catalog loaded (${_geminiModels.value.size} models). Add a key to fetch live account models."
                return@launch
            }
            refreshGeminiModelsInternal(key)
        }
    }

    fun refreshGroqModels(apiKeyOverride: String? = null) {
        viewModelScope.launch {
            val key = (apiKeyOverride ?: settings.value.groqApiKey).trim()
            if (key.isEmpty()) {
                _groqModels.value = ApiModelUpdater.defaultGroqModels
                _keyTestStatus.value = "Latest Groq catalog loaded (${_groqModels.value.size} models). Add a Groq key to sync live."
                return@launch
            }
            refreshGroqModelsInternal(key)
        }
    }

    fun refreshElevenLabsCatalog(apiKeyOverride: String? = null) {
        viewModelScope.launch {
            val key = (apiKeyOverride ?: settings.value.elevenLabsApiKey).trim()
            if (key.isEmpty()) {
                _elevenLabsModels.value = ApiModelUpdater.defaultElevenLabsModels
                _keyTestStatus.value = "Latest ElevenLabs catalog loaded. Add an ElevenLabs key to sync live voices & models."
                return@launch
            }
            refreshElevenLabsCatalogInternal(key)
        }
    }

    private suspend fun refreshGeminiModelsInternal(apiKey: String) {
        _isRefreshingModels.value = true
        ApiModelUpdater.fetchGeminiModels(apiKey).fold(
            onSuccess = { models ->
                _geminiModels.value = models
                _keyTestStatus.value = "Updated ${models.size} live Gemini models!"
            },
            onFailure = { err ->
                _keyTestStatus.value = "Gemini model update failed: ${err.localizedMessage ?: "Error"}"
            }
        )
        _isRefreshingModels.value = false
    }

    private suspend fun refreshGroqModelsInternal(apiKeysCsv: String) {
        _isRefreshingModels.value = true
        ApiModelUpdater.fetchGroqModels(apiKeysCsv).fold(
            onSuccess = { models ->
                _groqModels.value = models
                _keyTestStatus.value = "Updated ${models.size} live Groq models!"
            },
            onFailure = { err ->
                _keyTestStatus.value = "Groq model update failed: ${err.localizedMessage ?: "Error"}"
            }
        )
        _isRefreshingModels.value = false
    }

    private suspend fun refreshElevenLabsCatalogInternal(apiKey: String) {
        _isRefreshingModels.value = true
        ApiModelUpdater.fetchElevenLabsCatalog(apiKey).fold(
            onSuccess = { (models, voices) ->
                _elevenLabsModels.value = models
                _elevenRemoteVoices.value = voices
                _keyTestStatus.value = "Updated ${models.size} ElevenLabs models & ${voices.size} voices!"
            },
            onFailure = { err ->
                _keyTestStatus.value = "ElevenLabs update failed: ${err.localizedMessage ?: "Error"}"
            }
        )
        _isRefreshingModels.value = false
    }

    fun setElevenLabsVoice(voiceId: String) {
        viewModelScope.launch { prefsRepo.updateElevenLabsVoiceOnly(voiceId) }
    }

    fun setElevenLabsModel(modelId: String) {
        viewModelScope.launch { prefsRepo.updateElevenLabsModelOnly(modelId) }
    }

    fun refreshDeviceVoices() {
        voiceManager.refreshVoices()
    }

    fun applyFemaleVoicePreset(preset: FemaleVoicePreset) {
        val current = settings.value
        viewModelScope.launch {
            prefsRepo.updateVoiceSettings(
                pitch = preset.pitch,
                rate = preset.rate,
                volume = current.voiceVolume,
                voiceName = current.selectedVoiceName,
                autoSpeak = current.autoSpeakReplies,
                autoListen = current.autoListenOnOpen
            )
        }
        previewSpecificVoice(current.selectedVoiceName, preset.pitch, preset.rate)
    }

    fun previewSpecificVoice(
        voiceName: String,
        pitch: Float = settings.value.ttsPitch,
        rate: Float = settings.value.ttsRate
    ) {
        val current = settings.value
        val firstName = current.bossName.substringBefore(" ").ifBlank { "Rakib" }
        val sample = if (current.languageMode == LanguageMode.ENGLISH) {
            "Hi $firstName Boss! I am HUMU, your female voice assistant."
        } else {
            "হ্যালো $firstName বস! আমি হুমু বলছি, আমার কণ্ঠটা কেমন লাগছে?"
        }
        voiceManager.previewSpecificDeviceVoice(sample, voiceName, pitch, rate, current.languageMode)
    }

    fun testApiKey(engine: BrainEngine, apiKey: String, model: String) {
        viewModelScope.launch {
            _keyTestStatus.value = "Testing connection..."
            val res = brainRepo.testCustomKey(engine, apiKey, model)
            res.fold(
                onSuccess = { okMsg ->
                    _keyTestStatus.value = okMsg
                    when (engine) {
                        BrainEngine.CUSTOM_GEMINI -> refreshGeminiModelsInternal(apiKey)
                        BrainEngine.GROQ_FAST -> refreshGroqModelsInternal(apiKey)
                        else -> Unit
                    }
                },
                onFailure = {
                    _keyTestStatus.value = "Test failed: ${it.localizedMessage ?: "Error"}"
                }
            )
        }
    }

    fun clearKeyTestStatus() {
        _keyTestStatus.value = null
    }

    fun updateVoiceSettings(
        pitch: Float,
        rate: Float,
        volume: Float,
        voiceName: String,
        autoSpeak: Boolean,
        autoListen: Boolean
    ) {
        viewModelScope.launch {
            prefsRepo.updateVoiceSettings(pitch, rate, volume, voiceName, autoSpeak, autoListen)
        }
    }

    fun setAutoListenOnOpen(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateAutoListenOnOpen(enabled) }
    }

    fun previewFemaleVoice() {
        val current = settings.value
        val firstName = current.bossName.substringBefore(" ").ifBlank { "Rakib" }
        val sample = if (current.languageMode == LanguageMode.ENGLISH) {
            "Hi $firstName Boss! My voice is clear, fast, and ready to help you anytime."
        } else {
            "হ্যালো $firstName বস! আমার কণ্ঠ এখন একদম স্পষ্ট এবং দ্রুত। বলুন আপনার কী সাহায্য লাগবে?"
        }
        voiceManager.speak(sample, current.languageMode)
    }

    fun updateBossProfile(name: String, remindersEnabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateBossProfile(name, remindersEnabled)
        }
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            deviceController.refreshInstalledApps()
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            dao.clearMessages()
            seedWelcomeIfEmpty()
        }
    }

    fun dismissError() {
        _aiTurnState.value = AiTurnState.Idle
        voiceManager.clearError()
    }

    override fun onCleared() {
        voiceManager.release()
        deviceController.cleanup()
        super.onCleared()
    }

    companion object {
        private const val TAG = "HumuViewModel"
    }
}
