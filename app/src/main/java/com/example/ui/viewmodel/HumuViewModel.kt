package com.example.ui.viewmodel

import android.app.Application
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.accessibility.HumuAccessibilityBridge
import com.example.ai.ApiKeyTestResult
import com.example.ai.ApiModelOption
import com.example.ai.ApiModelUpdater
import com.example.ai.ElevenRemoteVoice
import com.example.ai.HumuAction
import com.example.ai.HumuBrainRepository
import com.example.checkin.CheckInScheduler
import com.example.data.db.AgentMemoryEntity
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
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

    val agentMemories: StateFlow<List<AgentMemoryEntity>> = dao.observeMemories().stateIn(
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
    val activeSpokenText: StateFlow<String> = voiceManager.activeSpokenText
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val rmsLevel: StateFlow<Float> = voiceManager.rmsLevel
    val voiceError: StateFlow<String?> = voiceManager.voiceError
    val activeVoiceStatus: StateFlow<String> = voiceManager.activeVoiceStatus
    val availableVoices: StateFlow<List<VoiceOption>> = voiceManager.availableVoices

    private val _isLiveCallActive = MutableStateFlow(false)
    val isLiveCallActive: StateFlow<Boolean> = _isLiveCallActive.asStateFlow()

    private val _isMicMuted = MutableStateFlow(false)
    val isMicMuted: StateFlow<Boolean> = _isMicMuted.asStateFlow()

    private val _aiTurnState = MutableStateFlow<AiTurnState>(AiTurnState.Idle)
    val aiTurnState: StateFlow<AiTurnState> = _aiTurnState.asStateFlow()

    private val _keyTestStatus = MutableStateFlow<String?>(null)
    val keyTestStatus: StateFlow<String?> = _keyTestStatus.asStateFlow()

    private val _testingProvider = MutableStateFlow<String?>(null)
    val testingProvider: StateFlow<String?> = _testingProvider.asStateFlow()

    private val _providerTestResults = MutableStateFlow<Map<String, ApiKeyTestResult>>(emptyMap())
    val providerTestResults: StateFlow<Map<String, ApiKeyTestResult>> = _providerTestResults.asStateFlow()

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

    private var liveCallGeneration = 0L
    private var relistenJob: Job? = null
    private var activeTurnJob: Job? = null
    private var consecutiveVoiceErrors = 0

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
                    geminiVoice = current.geminiVoiceName,
                    geminiModel = current.geminiVoiceModel,
                    customGeminiKey = current.customGeminiApiKey,
                    elevenApiKey = current.elevenLabsApiKey,
                    elevenVoice = current.elevenLabsVoiceId,
                    elevenModel = current.elevenLabsModel
                )
                CheckInScheduler.scheduleCheckIns(getApplication(), current.checkInRemindersEnabled)
            }
        }
        seedWelcomeIfEmpty()
        viewModelScope.launch {
            // Silently sync latest live models if user already saved API keys
            val current = settings.value
            if (brainRepo.isNetworkAvailable()) {
                if (current.customGeminiApiKey.isNotBlank()) {
                    refreshGeminiModelsInternal(current.customGeminiApiKey, autoSelectLatest = true)
                }
                if (current.groqApiKey.isNotBlank()) {
                    refreshGroqModelsInternal(current.groqApiKey, autoSelectLatest = true)
                }
                if (current.elevenLabsApiKey.isNotBlank()) {
                    refreshElevenLabsCatalogInternal(current.elevenLabsApiKey, autoSelectLatest = true)
                }
            }
        }
    }

    private fun seedWelcomeIfEmpty() {
        viewModelScope.launch {
            val current = settings.value
            val useBn = current.languageMode != LanguageMode.ENGLISH
            val firstName = current.bossName.substringBefore(" ").ifBlank { "রাকিব" }
            val existing = dao.getRecentMessages(1)
            if (existing.isEmpty()) {
                val greeting = CheckInScheduler.buildBangladeshTimeCareMessage(firstName, useBn = useBn)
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

    fun startLiveCall() {
        liveCallGeneration++
        relistenJob?.cancel()
        consecutiveVoiceErrors = 0
        _isLiveCallActive.value = true
        _isMicMuted.value = false
        voiceManager.clearError()
        startVoiceCaptureInternal(liveCallGeneration)
    }

    fun endLiveCall() {
        liveCallGeneration++
        relistenJob?.cancel()
        activeTurnJob?.cancel()
        consecutiveVoiceErrors = 0
        _isLiveCallActive.value = false
        _isMicMuted.value = false
        _aiTurnState.value = AiTurnState.Idle
        voiceManager.stopListening()
        voiceManager.stopSpeaking()
        voiceManager.clearError()
    }

    fun toggleLiveMute() {
        if (!_isLiveCallActive.value) {
            startLiveCall()
            return
        }
        val nextMuted = !_isMicMuted.value
        _isMicMuted.value = nextMuted
        relistenJob?.cancel()
        if (nextMuted) {
            voiceManager.stopListening()
        } else {
            voiceManager.clearError()
            startVoiceCaptureInternal(liveCallGeneration)
        }
    }

    fun onLiveOrbTapped() {
        if (!_isLiveCallActive.value) {
            startLiveCall()
            return
        }
        // Natural human barge-in: tap orb while HUMU is speaking to interrupt & talk immediately
        if (isSpeaking.value) {
            relistenJob?.cancel()
            voiceManager.stopSpeaking()
            _isMicMuted.value = false
            startVoiceCaptureInternal(liveCallGeneration)
            return
        }
        if (_isMicMuted.value) {
            _isMicMuted.value = false
            startVoiceCaptureInternal(liveCallGeneration)
            return
        }
        if (_aiTurnState.value is AiTurnState.Thinking) {
            activeTurnJob?.cancel()
            _aiTurnState.value = AiTurnState.Idle
            startVoiceCaptureInternal(liveCallGeneration)
            return
        }
        if (!isListening.value) {
            startVoiceCaptureInternal(liveCallGeneration)
        }
    }

    fun startVoiceCapture() {
        startLiveCall()
    }

    fun stopVoiceCapture() {
        relistenJob?.cancel()
        voiceManager.stopListening()
    }

    private fun startVoiceCaptureInternal(sessionGen: Long) {
        if (sessionGen != liveCallGeneration || !_isLiveCallActive.value || _isMicMuted.value) return
        val current = settings.value
        val preferOffline = current.brainEngine == BrainEngine.OFFLINE_LOCAL || !brainRepo.isNetworkAvailable()
        voiceManager.startListening(
            languageMode = current.languageMode,
            preferOffline = preferOffline,
            onError = { errorCode, msg ->
                handleLiveListeningError(sessionGen, errorCode, msg)
            },
            onResult = { transcript ->
                consecutiveVoiceErrors = 0
                sendUserMessage(transcript, fromVoice = true)
            }
        )
    }

    private fun handleLiveListeningError(sessionGen: Long, errorCode: Int, msg: String) {
        if (sessionGen != liveCallGeneration || !_isLiveCallActive.value || _isMicMuted.value) return

        // Fatal errors: pause mic & inform user instead of spinning
        if (errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
            errorCode == SpeechRecognizer.ERROR_AUDIO ||
            errorCode < 0
        ) {
            _isMicMuted.value = true
            voiceManager.setVoiceError(msg)
            return
        }

        // Normal silence / no match / busy during live call -> silently re-arm listener
        val isSilenceOrNoMatch = errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
            errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
            errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY

        if (isSilenceOrNoMatch) {
            relistenJob?.cancel()
            relistenJob = viewModelScope.launch {
                delay(280L)
                if (sessionGen == liveCallGeneration &&
                    _isLiveCallActive.value &&
                    !_isMicMuted.value &&
                    !isSpeaking.value &&
                    _aiTurnState.value !is AiTurnState.Thinking
                ) {
                    startVoiceCaptureInternal(sessionGen)
                }
            }
            return
        }

        consecutiveVoiceErrors++
        if (consecutiveVoiceErrors <= 4) {
            relistenJob?.cancel()
            relistenJob = viewModelScope.launch {
                delay(650L)
                if (sessionGen == liveCallGeneration &&
                    _isLiveCallActive.value &&
                    !_isMicMuted.value &&
                    !isSpeaking.value
                ) {
                    startVoiceCaptureInternal(sessionGen)
                }
            }
        } else {
            _isMicMuted.value = true
            voiceManager.setVoiceError(msg)
        }
    }

    private fun scheduleAutoRelisten(sessionGen: Long, delayMs: Long = 220L) {
        if (sessionGen != liveCallGeneration || !_isLiveCallActive.value || _isMicMuted.value) return
        relistenJob?.cancel()
        relistenJob = viewModelScope.launch {
            delay(delayMs)
            if (sessionGen == liveCallGeneration &&
                _isLiveCallActive.value &&
                !_isMicMuted.value &&
                !isSpeaking.value &&
                _aiTurnState.value !is AiTurnState.Thinking
            ) {
                startVoiceCaptureInternal(sessionGen)
            }
        }
    }

    fun sendUserMessage(rawText: String, fromVoice: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        val turnGen = liveCallGeneration
        activeTurnJob?.cancel()
        activeTurnJob = viewModelScope.launch {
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
            val history = dao.getRecentMessages(10).reversed()
            val memoriesSummary = dao.getRecentMemories(12)
                .joinToString("; ") { it.fact }
            val screenContext = buildString {
                val pkg = activePackage.value
                if (pkg.isNotBlank()) append("Active app: $pkg. ")
                val screenText = HumuAccessibilityBridge.serviceOrNull()?.readRichScreenContext(28).orEmpty()
                if (screenText.isNotBlank()) append("Visible UI: $screenText")
            }
            val appsSummary = installedApps.value.take(55).joinToString(", ") { it.appName }

            try {
                val result = brainRepo.askHumu(
                    userMessage = text,
                    history = history,
                    settings = currentSettings,
                    screenContext = screenContext,
                    installedAppsSummary = appsSummary,
                    memoriesSummary = memoriesSummary,
                    isVoiceTurn = fromVoice || _isLiveCallActive.value
                )

                result.memoryToSave?.let { fact ->
                    dao.insertMemory(AgentMemoryEntity(fact = fact, category = "preference"))
                }

                var finalReply = result.reply
                val badges = mutableListOf<String>()

                // Autonomous multi-step action executor
                for ((index, action) in result.actions.withIndex()) {
                    val exec = executeAction(action, currentSettings.languageMode)
                    badges += action.type.replace("_", " ").replaceFirstChar { it.uppercase() }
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
                        break
                    }
                    if (action.type in setOf("read_screen", "read_clipboard", "battery_status", "time_date") || !exec.success) {
                        finalReply = exec.message
                    }
                    // Wait briefly after navigation/launch before next UI action in a multi-step flow
                    if (index < result.actions.lastIndex &&
                        action.type in setOf("open_app", "open_website", "tap_text", "scroll_down", "scroll_up")
                    ) {
                        delay(850L)
                    }
                }

                dao.insertMessage(
                    ChatMessageEntity(
                        isFromUser = false,
                        text = finalReply,
                        actionLabel = badges.takeIf { it.isNotEmpty() }?.joinToString(" -> "),
                        engineUsed = result.engineLabel
                    )
                )
                _aiTurnState.value = AiTurnState.Idle

                if (currentSettings.autoSpeakReplies || (fromVoice && _isLiveCallActive.value)) {
                    voiceManager.speak(finalReply, currentSettings.languageMode) {
                        scheduleAutoRelisten(turnGen)
                    }
                } else {
                    scheduleAutoRelisten(turnGen)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI inference error", e)
                val errMsg = e.localizedMessage ?: "AI request failed."
                _aiTurnState.value = AiTurnState.Error(errMsg)
                val spokenErr = if (currentSettings.languageMode != LanguageMode.ENGLISH) {
                    "বস, কানেক্ট করতে সমস্যা হয়েছে: $errMsg"
                } else {
                    "Sorry Boss, connection failed: $errMsg"
                }
                dao.insertMessage(
                    ChatMessageEntity(
                        isFromUser = false,
                        text = spokenErr,
                        actionLabel = "Error",
                        engineUsed = currentSettings.brainEngine.title
                    )
                )
                if (_isLiveCallActive.value && !_isMicMuted.value) {
                    voiceManager.speak(spokenErr, currentSettings.languageMode) {
                        scheduleAutoRelisten(turnGen, delayMs = 450L)
                    }
                }
            }
        }
    }

    fun executeQuickControl(type: String, target: String = "", extra: String = "") {
        viewModelScope.launch {
            val action = HumuAction(type, target, extra)
            val result = executeAction(action, settings.value.languageMode)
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

    private suspend fun executeAction(action: HumuAction, languageMode: LanguageMode): DeviceActionResult {
        val useBn = languageMode != LanguageMode.ENGLISH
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
            "send_email" -> deviceController.sendEmail(action.target, "HUMU AI Message", action.extra)
            "dial" -> deviceController.openDialer(action.target)
            "settings_panel" -> deviceController.openSettingsPanel(action.target.ifBlank { "main" })
            "play_song" -> deviceController.playSong(action.target, action.extra)
            "media_control" -> deviceController.dispatchMediaControl(action.extra.ifBlank { "toggle" })
            "search_web" -> deviceController.searchWeb(action.target)
            "open_maps" -> deviceController.openMaps(action.target, navigate = false)
            "navigate_maps" -> deviceController.openMaps(action.target, navigate = true)
            "add_calendar_event" -> deviceController.addCalendarEvent(action.target, action.extra)
            "copy_clipboard" -> deviceController.copyToClipboard(action.target)
            "read_clipboard" -> deviceController.readClipboard()
            "battery_status" -> deviceController.getBatteryStatus(useBn)
            "time_date" -> deviceController.getTimeDateStatus(useBn)
            "set_timer" -> {
                val secs = action.extra.toIntOrNull()
                    ?: action.target.filter { it.isDigit() }.toIntOrNull()?.times(60)
                    ?: 60
                deviceController.setTimer(secs, action.target)
            }
            "set_alarm" -> {
                val parts = action.extra.split("|")
                val timeParts = parts.getOrNull(0).orEmpty().split(":")
                val hour = timeParts.getOrNull(0)?.trim()?.toIntOrNull() ?: 8
                val min = timeParts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
                val dayOffset = parts.getOrNull(1)?.trim()?.toIntOrNull()?.coerceIn(0, 7) ?: 0
                deviceController.setAlarm(hour, min, action.target, dayOffset)
            }
            "remember_fact" -> {
                val fact = action.target.ifBlank { action.extra }.trim()
                if (fact.isNotBlank()) {
                    dao.insertMemory(AgentMemoryEntity(fact = fact, category = "boss_note"))
                    DeviceActionResult(true, "মনে রেখে দিলাম বস: $fact")
                } else {
                    DeviceActionResult(false, "কী মনে রাখতে হবে বুঝতে পারিনি বস।")
                }
            }
            else -> DeviceActionResult(true, "Done")
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { dao.deleteMemoryById(id) }
    }

    fun clearMemories() {
        viewModelScope.launch { dao.clearMemories() }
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
        val firstName = s.bossName.substringBefore(" ").ifBlank { "Rakib" }
        val useBn = s.languageMode != LanguageMode.ENGLISH
        return CheckInScheduler.buildBangladeshTimeCareMessage(firstName, useBn = useBn)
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
            val prev = settings.value
            val cleanKey = apiKey.trim()
            val shouldAutoConnectLatest = cleanKey.isNotBlank() &&
                (cleanKey != prev.customGeminiApiKey.trim() || model.trim() == prev.customGeminiModel.trim())
            val cleanModel = ApiModelUpdater.migrateGeminiModelIfDeprecated(model)
            prefsRepo.updateCustomGeminiConfig(cleanKey, cleanModel)
            if (cleanKey.isNotBlank()) {
                prefsRepo.updateBrainEngine(BrainEngine.CUSTOM_GEMINI)
                _keyTestStatus.value = "Gemini connected ($cleanModel) — checking latest model..."
                refreshGeminiModelsInternal(cleanKey, autoSelectLatest = shouldAutoConnectLatest)
            } else {
                _keyTestStatus.value = "Gemini key cleared; using built-in HUMU Cloud."
            }
        }
    }

    fun saveGroq(apiKey: String, model: String) {
        viewModelScope.launch {
            val prev = settings.value
            val cleanKey = apiKey.trim()
            val shouldAutoConnectLatest = cleanKey.isNotBlank() &&
                (cleanKey != prev.groqApiKey.trim() || model.trim() == prev.groqModel.trim())
            val cleanModel = ApiModelUpdater.migrateGroqModelIfDeprecated(model)
            prefsRepo.updateGroqConfig(cleanKey, cleanModel)
            if (cleanKey.isNotBlank()) {
                prefsRepo.updateBrainEngine(BrainEngine.GROQ_FAST)
                _keyTestStatus.value = "Groq connected ($cleanModel) — syncing latest model..."
                refreshGroqModelsInternal(cleanKey, autoSelectLatest = shouldAutoConnectLatest)
            } else {
                _keyTestStatus.value = "Groq key cleared."
            }
        }
    }

    fun saveElevenLabs(
        apiKey: String,
        voiceId: String,
        model: String = settings.value.elevenLabsModel
    ) {
        viewModelScope.launch {
            val prev = settings.value
            val cleanKey = apiKey.trim()
            val shouldAutoConnectLatest = cleanKey.isNotBlank() &&
                (cleanKey != prev.elevenLabsApiKey.trim() || model.trim() == prev.elevenLabsModel.trim())
            val cleanModel = ApiModelUpdater.normalizeElevenLabsModel(model)
            prefsRepo.updateElevenLabsConfig(cleanKey, voiceId, cleanModel)
            if (cleanKey.isNotBlank()) {
                _keyTestStatus.value = "ElevenLabs connected ($cleanModel) — syncing latest model..."
                refreshElevenLabsCatalogInternal(cleanKey, autoSelectLatest = shouldAutoConnectLatest)
            } else {
                _keyTestStatus.value = "ElevenLabs disabled; using female device voice."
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
            refreshGeminiModelsInternal(key, autoSelectLatest = true)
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
            refreshGroqModelsInternal(key, autoSelectLatest = true)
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
            refreshElevenLabsCatalogInternal(key, autoSelectLatest = true)
        }
    }

    private suspend fun refreshGeminiModelsInternal(apiKey: String, autoSelectLatest: Boolean = false) {
        _isRefreshingModels.value = true
        ApiModelUpdater.fetchGeminiModels(apiKey).fold(
            onSuccess = { models ->
                _geminiModels.value = models
                if (autoSelectLatest && models.isNotEmpty()) {
                    val latest = ApiModelUpdater.pickLatestGeminiModel(models)
                    prefsRepo.updateCustomGeminiConfig(apiKey.trim(), latest)
                    _keyTestStatus.value = "Auto-connected latest Gemini model: $latest (${models.size} available)"
                } else {
                    _keyTestStatus.value = "Updated ${models.size} live Gemini models!"
                }
            },
            onFailure = { err ->
                _keyTestStatus.value = "Gemini model update failed: ${err.localizedMessage ?: "Error"}"
            }
        )
        _isRefreshingModels.value = false
    }

    private suspend fun refreshGroqModelsInternal(apiKeysCsv: String, autoSelectLatest: Boolean = false) {
        _isRefreshingModels.value = true
        ApiModelUpdater.fetchGroqModels(apiKeysCsv).fold(
            onSuccess = { models ->
                _groqModels.value = models
                if (autoSelectLatest && models.isNotEmpty()) {
                    val latest = ApiModelUpdater.pickLatestGroqModel(models)
                    prefsRepo.updateGroqConfig(apiKeysCsv.trim(), latest)
                    _keyTestStatus.value = "Auto-connected latest Groq model: $latest (${models.size} available)"
                } else {
                    _keyTestStatus.value = "Updated ${models.size} live Groq models!"
                }
            },
            onFailure = { err ->
                _keyTestStatus.value = "Groq model update failed: ${err.localizedMessage ?: "Error"}"
            }
        )
        _isRefreshingModels.value = false
    }

    private suspend fun refreshElevenLabsCatalogInternal(apiKey: String, autoSelectLatest: Boolean = false) {
        _isRefreshingModels.value = true
        ApiModelUpdater.fetchElevenLabsCatalog(apiKey).fold(
            onSuccess = { (models, voices) ->
                _elevenLabsModels.value = models
                _elevenRemoteVoices.value = voices
                if (autoSelectLatest && models.isNotEmpty()) {
                    val latest = ApiModelUpdater.pickLatestElevenLabsModel(models)
                    prefsRepo.updateElevenLabsModelOnly(latest)
                    if (settings.value.elevenLabsVoiceId.isBlank() && voices.isNotEmpty()) {
                        prefsRepo.updateElevenLabsVoiceOnly(voices.first().voiceId)
                    }
                    _keyTestStatus.value = "Auto-connected latest ElevenLabs model: $latest (${voices.size} female voices)"
                } else {
                    _keyTestStatus.value = "Updated ${models.size} ElevenLabs models & ${voices.size} voices!"
                }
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

    fun setGeminiVoice(voiceId: String) {
        viewModelScope.launch { prefsRepo.updateGeminiVoiceName(voiceId) }
    }

    fun setGeminiVoiceModel(modelId: String) {
        viewModelScope.launch { prefsRepo.updateGeminiVoiceModel(modelId) }
    }

    fun previewGeminiVoice(voiceId: String) {
        val current = settings.value
        val firstName = current.bossName.substringBefore(" ").ifBlank { "Rakib" }
        val sample = if (current.languageMode == LanguageMode.ENGLISH) {
            "Hi $firstName Boss! I am HUMU speaking in your pure female cloud voice."
        } else {
            "হ্যালো $firstName বস! আমি হুমু বলছি, আমার মেয়ে কণ্ঠটা এখন কেমন লাগছে?"
        }
        voiceManager.previewGeminiFemaleVoice(sample, voiceId, current.languageMode)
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
        val providerKey = when (engine) {
            BrainEngine.GROQ_FAST -> "GROQ"
            else -> "GEMINI"
        }
        viewModelScope.launch {
            _testingProvider.value = providerKey
            _keyTestStatus.value = "Testing $providerKey connection..."
            val result = when (engine) {
                BrainEngine.GROQ_FAST -> brainRepo.testGroqKeys(apiKey, model)
                else -> brainRepo.testCustomGeminiKey(apiKey, model)
            }
            _providerTestResults.update { it + (providerKey to result) }
            _keyTestStatus.value = result.message
            _testingProvider.value = null

            if (result.success) {
                when {
                    engine == BrainEngine.GROQ_FAST -> refreshGroqModelsInternal(apiKey)
                    apiKey.isNotBlank() -> refreshGeminiModelsInternal(apiKey)
                }
            }
        }
    }

    fun testElevenLabsKey(apiKey: String) {
        viewModelScope.launch {
            _testingProvider.value = "ELEVENLABS"
            _keyTestStatus.value = "Testing ElevenLabs connection..."
            val result = brainRepo.testElevenLabsKey(apiKey)
            _providerTestResults.update { it + ("ELEVENLABS" to result) }
            _keyTestStatus.value = result.message
            _testingProvider.value = null
            if (result.success && apiKey.isNotBlank()) {
                refreshElevenLabsCatalogInternal(apiKey)
            }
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
