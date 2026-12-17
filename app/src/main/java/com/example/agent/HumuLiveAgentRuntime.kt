package com.example.agent

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.accessibility.HumuAccessibilityBridge
import com.example.ai.ActionSafetyPolicy
import com.example.ai.AiProviderException
import com.example.ai.ApiKeyTestResult
import com.example.ai.ApiModelOption
import com.example.ai.ApiModelUpdater
import com.example.ai.HumuAction
import com.example.ai.HumuBrainRepository
import com.example.ai.PendingActionConfirmation
import com.example.ai.VoiceConfirmDecision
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
import com.example.security.SecretSanitizer
import com.example.service.HumuBackgroundVoiceService
import com.example.service.HumuNotificationListenerService
import com.example.ui.viewmodel.AiTurnState
import com.example.voice.HumuVoiceManager
import com.example.voice.VoiceAudioHelper
import com.example.voice.VoiceOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Application-scoped live voice agent runtime shared seamlessly across:
 * - MainActivity / HumuViewModel (foreground UI)
 * - HumuBackgroundVoiceService (continuous background microphone & speech)
 * - HumuAccessibilityService / FloatingDotOverlayController (floating background dot & screen control)
 */
class HumuLiveAgentRuntime private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val dao = HumuDatabase.getInstance(appContext).humuDao()
    private val prefsRepo = HumuPreferencesRepository(appContext)
    private val brainRepo = HumuBrainRepository(appContext)
    val deviceController = DeviceController(appContext)
    val voiceManager = HumuVoiceManager(appContext)

    val settings: StateFlow<HumuSettings> = prefsRepo.settingsFlow.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = HumuSettings()
    )

    val messagesFlow: Flow<List<ChatMessageEntity>> = dao.observeMessages()
    val checkInsFlow: Flow<List<CheckInEntity>> = dao.observeCheckIns()
    val commandLogsFlow: Flow<List<CommandLogEntity>> = dao.observeCommandLogs()
    val memoriesFlow: Flow<List<AgentMemoryEntity>> = dao.observeMemories()

    val installedApps: StateFlow<List<InstalledAppInfo>> = deviceController.installedApps
    val isTorchOn: StateFlow<Boolean> = deviceController.isTorchOn
    val isAccessibilityConnected: StateFlow<Boolean> = HumuAccessibilityBridge.isConnected
    val activePackage: StateFlow<String> = HumuAccessibilityBridge.activePackage

    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val isVoicePaused: StateFlow<Boolean> = voiceManager.isPaused
    val canReplayVoice: StateFlow<Boolean> = voiceManager.canReplay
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

    private val _isAppInForeground = MutableStateFlow(true)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    private val _aiTurnState = MutableStateFlow<AiTurnState>(AiTurnState.Idle)
    val aiTurnState: StateFlow<AiTurnState> = _aiTurnState.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingActionConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingActionConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _draftTranscript = MutableStateFlow("")
    val draftTranscript: StateFlow<String> = _draftTranscript.asStateFlow()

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

    private val _isRefreshingModels = MutableStateFlow(false)
    val isRefreshingModels: StateFlow<Boolean> = _isRefreshingModels.asStateFlow()

    private val _isCheckingVoiceModels = MutableStateFlow(false)
    val isCheckingVoiceModels: StateFlow<Boolean> = _isCheckingVoiceModels.asStateFlow()

    private val _voiceModelCheckStatus = MutableStateFlow<String?>(null)
    val voiceModelCheckStatus: StateFlow<String?> = _voiceModelCheckStatus.asStateFlow()

    private val confirmationSeq = AtomicLong(1L)
    private var liveCallGeneration = 0L
    private var relistenJob: Job? = null
    private var wakeStandbyJob: Job? = null
    private var activeTurnJob: Job? = null
    private var consecutiveVoiceErrors = 0
    private var lastUserPrompt: String = ""

    init {
        scope.launch {
            prefsRepo.migratePlaintextSecretsIfNeeded()
            deviceController.refreshInstalledApps()
        }
        scope.launch {
            settings.collect { current ->
                voiceManager.applyVoiceConfig(
                    pitch = current.ttsPitch,
                    rate = current.ttsRate,
                    volume = current.voiceVolume,
                    voiceName = current.selectedVoiceName,
                    languageMode = current.languageMode,
                    geminiVoice = current.geminiVoiceName,
                    geminiModel = current.geminiVoiceModel,
                    humanVoiceInChat = current.humanVoiceInChat,
                    customGeminiKey = current.customGeminiApiKey,
                    groqKeysCsv = current.groqApiKey,
                    customBaseUrl = current.customOpenAiBaseUrl
                )
                HumuNotificationListenerService.updateAllowlist(current.notificationAllowlist)
                CheckInScheduler.scheduleCheckIns(appContext, current.checkInRemindersEnabled)
                syncWakeWordStandbyState(current.heyHumuEnabled)
            }
        }
        seedWelcomeIfEmpty()
        scope.launch {
            val current = settings.value
            if (brainRepo.isNetworkAvailable()) {
                brainRepo.preconnectProviders(
                    hasCustomGemini = current.customGeminiApiKey.isNotBlank(),
                    hasGroq = current.groqApiKey.isNotBlank(),
                    customBaseUrl = current.customOpenAiBaseUrl
                )
                voiceManager.preconnectVoice()
                if (current.customGeminiApiKey.isNotBlank()) {
                    refreshGeminiModelsInternal(current.customGeminiApiKey, autoSelectLatest = false)
                }
                if (current.groqApiKey.isNotBlank()) {
                    refreshGroqModelsInternal(
                        current.groqApiKey,
                        baseUrl = current.customOpenAiBaseUrl,
                        autoSelectLatest = false
                    )
                }
            }
        }
    }

    fun setAppInForeground(inForeground: Boolean) {
        _isAppInForeground.value = inForeground
        if (!inForeground && !_isLiveCallActive.value) {
            _pendingConfirmation.value = null
            if (!settings.value.heyHumuEnabled) {
                voiceManager.stopListening()
            }
        }
    }

    private fun seedWelcomeIfEmpty() {
        scope.launch {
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
        val enabled = HumuAccessibilityBridge.isServiceEnabledInSettings(appContext)
        if (enabled) {
            _needsAccessibilityBanner.value = false
        }
    }

    fun startLiveCall(initialCommand: String? = null) {
        val hasMic = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            voiceManager.setVoiceError(
                if (settings.value.languageMode != LanguageMode.ENGLISH) {
                    "মাইক্রোফোন পারমিশন প্রয়োজন। হোম বা সেটিংস থেকে অনুমতি দিন।"
                } else {
                    "Microphone permission is required for voice."
                }
            )
            return
        }
        liveCallGeneration++
        relistenJob?.cancel()
        wakeStandbyJob?.cancel()
        consecutiveVoiceErrors = 0
        _isLiveCallActive.value = true
        _isMicMuted.value = false
        voiceManager.clearError()
        HumuBackgroundVoiceService.start(appContext)
        val current = settings.value
        scope.launch {
            brainRepo.preconnectProviders(
                hasCustomGemini = current.customGeminiApiKey.isNotBlank(),
                hasGroq = current.groqApiKey.isNotBlank(),
                customBaseUrl = current.customOpenAiBaseUrl
            )
            voiceManager.preconnectVoice()
        }
        if (!initialCommand.isNullOrBlank()) {
            sendUserMessage(initialCommand, fromVoice = true)
        } else {
            startVoiceCaptureInternal(liveCallGeneration)
        }
    }

    fun endLiveCall() {
        liveCallGeneration++
        relistenJob?.cancel()
        wakeStandbyJob?.cancel()
        activeTurnJob?.cancel()
        consecutiveVoiceErrors = 0
        _isLiveCallActive.value = false
        _isMicMuted.value = false
        _pendingConfirmation.value = null
        _aiTurnState.value = AiTurnState.Idle
        voiceManager.stopListening()
        voiceManager.stopSpeaking()
        voiceManager.clearError()
        if (settings.value.heyHumuEnabled) {
            syncWakeWordStandbyState(true)
        } else {
            HumuBackgroundVoiceService.stop(appContext)
        }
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

    /**
     * Single-turn push-to-talk capture for Chat screen: fills an editable draft
     * so the user can review/edit the recognized transcript before sending.
     */
    fun startVoiceDraftCapture() {
        val hasMic = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            voiceManager.setVoiceError(
                if (settings.value.languageMode != LanguageMode.ENGLISH) {
                    "ভয়েস ড্রাফটের জন্য মাইক্রোফোন অনুমতি দিন।"
                } else {
                    "Microphone permission needed for voice input."
                }
            )
            return
        }
        if (isListening.value && !_isLiveCallActive.value) {
            voiceManager.stopListening()
            return
        }
        val current = settings.value
        val preferOffline = current.brainEngine == BrainEngine.OFFLINE_LOCAL || !brainRepo.isNetworkAvailable()
        voiceManager.startListening(
            languageMode = current.languageMode,
            preferOffline = preferOffline,
            stopCurrentSpeech = true,
            onError = { _, msg ->
                if (msg.isNotBlank()) voiceManager.setVoiceError(msg)
            },
            onResult = { transcript ->
                val clean = transcript.trim()
                if (clean.isNotEmpty()) {
                    _draftTranscript.value = clean
                }
            }
        )
    }

    fun clearDraftTranscript() {
        _draftTranscript.value = ""
    }

    fun stopVoiceCapture() {
        relistenJob?.cancel()
        voiceManager.stopListening()
    }

    fun pauseVoice() = voiceManager.pauseSpeaking()

    fun resumeVoice() = voiceManager.resumeSpeaking()

    fun stopVoicePlayback() = voiceManager.stopSpeaking()

    fun replayLastVoice() = voiceManager.replayLastSpeech()

    fun cancelGeneration() {
        activeTurnJob?.cancel()
        activeTurnJob = null
        _aiTurnState.value = AiTurnState.Idle
    }

    fun regenerateLastReply() {
        if (_aiTurnState.value is AiTurnState.Thinking) return
        scope.launch {
            val prompt = lastUserPrompt.ifBlank {
                dao.getRecentMessages(12).firstOrNull { it.isFromUser }?.text.orEmpty()
            }
            if (prompt.isNotBlank()) {
                sendUserMessage(prompt, fromVoice = false)
            }
        }
    }

    fun confirmPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        scope.launch {
            val currentSettings = settings.value
            val turnGen = liveCallGeneration
            val results = mutableListOf<String>()
            var lastMessage = ""
            var anyAccessibilityNeeded = false

            for ((index, action) in pending.actions.withIndex()) {
                val exec = executeAction(action, currentSettings.languageMode)
                results += exec.message
                lastMessage = exec.message
                dao.insertCommandLog(
                    CommandLogEntity(
                        commandType = action.type,
                        summary = exec.message,
                        succeeded = exec.success
                    )
                )
                if (exec.requiresAccessibility) {
                    anyAccessibilityNeeded = true
                    _needsAccessibilityBanner.value = true
                    break
                }
                if (index < pending.actions.lastIndex) {
                    delay(550L)
                }
            }
            trimStorageIfNeeded(currentSettings.chatRetentionLimit)

            val reply = if (lastMessage.isNotBlank()) {
                lastMessage
            } else if (currentSettings.languageMode != LanguageMode.ENGLISH) {
                "কনফার্মেশন অনুযায়ী কাজটি সম্পন্ন হয়েছে বস।"
            } else {
                "Confirmed action completed, Boss."
            }

            dao.insertMessage(
                ChatMessageEntity(
                    isFromUser = false,
                    text = reply,
                    actionLabel = if (anyAccessibilityNeeded) "Accessibility Needed" else "Confirmed",
                    engineUsed = "HUMU Guard"
                )
            )
            if (currentSettings.autoSpeakReplies || _isLiveCallActive.value) {
                voiceManager.speak(reply, currentSettings.languageMode, forLiveCall = _isLiveCallActive.value) {
                    scheduleAutoRelisten(turnGen)
                }
            }
        }
    }

    fun cancelPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        scope.launch {
            val current = settings.value
            val useBn = current.languageMode != LanguageMode.ENGLISH
            val msg = if (useBn) {
                "ঠিক আছে বস, কাজটি বাতিল করা হয়েছে।"
            } else {
                "Cancelled safely, Boss."
            }
            dao.insertCommandLog(
                CommandLogEntity(
                    commandType = pending.actions.firstOrNull()?.type ?: "cancelled",
                    summary = "Cancelled by user confirmation gate",
                    succeeded = false
                )
            )
            dao.insertMessage(
                ChatMessageEntity(
                    isFromUser = false,
                    text = msg,
                    actionLabel = "Cancelled",
                    engineUsed = "HUMU Guard"
                )
            )
            if (current.autoSpeakReplies || _isLiveCallActive.value) {
                voiceManager.speak(msg, current.languageMode, forLiveCall = _isLiveCallActive.value) {
                    scheduleAutoRelisten(liveCallGeneration)
                }
            }
        }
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

        if (errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
            errorCode == SpeechRecognizer.ERROR_AUDIO ||
            errorCode < 0
        ) {
            _isMicMuted.value = true
            voiceManager.setVoiceError(msg)
            return
        }

        val isSilenceOrNoMatch = errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
            errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
            errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY

        if (isSilenceOrNoMatch) {
            relistenJob?.cancel()
            relistenJob = scope.launch {
                val backoff = if (errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 180L else 80L
                delay(backoff)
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
            relistenJob = scope.launch {
                delay(420L)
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

    private fun scheduleAutoRelisten(sessionGen: Long, delayMs: Long = 35L) {
        if (sessionGen != liveCallGeneration || !_isLiveCallActive.value || _isMicMuted.value) return
        relistenJob?.cancel()
        relistenJob = scope.launch {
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

        // If a sensitive confirmation dialog is active and the user responded verbally,
        // require explicit unambiguous confirmation; cancel safely on no/ambiguity.
        val pending = _pendingConfirmation.value
        if (pending != null && fromVoice) {
            when (ActionSafetyPolicy.parseVoiceConfirmation(text)) {
                VoiceConfirmDecision.CONFIRM -> {
                    scope.launch {
                        dao.insertMessage(ChatMessageEntity(isFromUser = true, text = text, engineUsed = "Rakib"))
                        confirmPendingAction()
                    }
                    return
                }
                VoiceConfirmDecision.CANCEL -> {
                    scope.launch {
                        dao.insertMessage(ChatMessageEntity(isFromUser = true, text = text, engineUsed = "Rakib"))
                        cancelPendingAction()
                    }
                    return
                }
                VoiceConfirmDecision.AMBIGUOUS -> {
                    _pendingConfirmation.value = null
                    scope.launch {
                        val useBn = settings.value.languageMode != LanguageMode.ENGLISH
                        val safeNotice = if (useBn) {
                            "স্পষ্ট কনফার্মেশন না পাওয়ায় আগের সেন্সিটিভ কাজটি বাতিল করা হয়েছে।"
                        } else {
                            "Unclear confirmation — cancelled the previous sensitive action safely."
                        }
                        dao.insertMessage(ChatMessageEntity(isFromUser = false, text = safeNotice, actionLabel = "Safety Guard", engineUsed = "HUMU Guard"))
                    }
                }
            }
        }

        _pendingConfirmation.value = null
        lastUserPrompt = text
        val turnGen = liveCallGeneration
        activeTurnJob?.cancel()
        activeTurnJob = scope.launch {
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
            val useBn = currentSettings.languageMode != LanguageMode.ENGLISH
            val history = dao.getRecentMessages(10).reversed()
            val memoriesSummary = dao.getRecentMemories(12).joinToString("; ") { it.fact }
            val screenContext = buildString {
                val pkg = activePackage.value
                if (pkg.isNotBlank()) append("Active app: $pkg. ")
                val screenText = HumuAccessibilityBridge.serviceOrNull()?.readRichScreenContext(32).orEmpty()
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

                val firstConfirmIndex = result.actions.indexOfFirst { ActionSafetyPolicy.requiresConfirmation(it) }
                val immediateActions = if (firstConfirmIndex >= 0) {
                    result.actions.take(firstConfirmIndex)
                } else {
                    result.actions
                }
                val gatedActions = if (firstConfirmIndex >= 0) {
                    result.actions.drop(firstConfirmIndex)
                } else {
                    emptyList()
                }

                for ((index, action) in immediateActions.withIndex()) {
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
                    if (index < immediateActions.lastIndex &&
                        action.type in setOf("open_app", "open_website", "tap_text", "scroll_down", "scroll_up")
                    ) {
                        delay(750L)
                    }
                }

                if (gatedActions.isNotEmpty()) {
                    val req = ActionSafetyPolicy.buildConfirmationRequest(
                        id = confirmationSeq.getAndIncrement(),
                        actions = gatedActions
                    )
                    _pendingConfirmation.value = req
                    badges += "Confirm Required"
                    val promptSuffix = if (useBn) {
                        "এটি করার আগে নিচে কনফার্ম করুন বস।"
                    } else {
                        "Please confirm this action below, Boss."
                    }
                    if (finalReply.isBlank()) {
                        finalReply = promptSuffix
                    } else if (!finalReply.contains("কনফার্ম") && !finalReply.contains("confirm", ignoreCase = true)) {
                        finalReply = "$finalReply\n\n$promptSuffix"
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
                trimStorageIfNeeded(currentSettings.chatRetentionLimit)
                _aiTurnState.value = AiTurnState.Idle

                val inLiveCall = fromVoice || _isLiveCallActive.value
                if (currentSettings.autoSpeakReplies || (fromVoice && _isLiveCallActive.value)) {
                    voiceManager.speak(finalReply, currentSettings.languageMode, forLiveCall = inLiveCall) {
                        scheduleAutoRelisten(turnGen)
                    }
                } else {
                    scheduleAutoRelisten(turnGen)
                }
            } catch (e: CancellationException) {
                _aiTurnState.value = AiTurnState.Idle
                throw e
            } catch (e: Exception) {
                val safeLog = SecretSanitizer.redactSecrets(e.message ?: e::class.java.simpleName)
                Log.e(TAG, "AI inference error: $safeLog")
                val userErr = when (e) {
                    is AiProviderException -> e.toLocalizedUserMessage(useBn)
                    else -> if (useBn) {
                        "নেটওয়ার্ক বা সার্ভার সমস্যার কারণে উত্তর আনা যায়নি—আবার চেষ্টা করুন।"
                    } else {
                        "Connection error while reaching AI provider—please retry."
                    }
                }
                _aiTurnState.value = AiTurnState.Error(userErr)
                dao.insertMessage(
                    ChatMessageEntity(
                        isFromUser = false,
                        text = userErr,
                        actionLabel = "Retry",
                        engineUsed = currentSettings.brainEngine.title
                    )
                )
                trimStorageIfNeeded(currentSettings.chatRetentionLimit)
                if (_isLiveCallActive.value && !_isMicMuted.value) {
                    voiceManager.speak(userErr, currentSettings.languageMode, forLiveCall = true) {
                        scheduleAutoRelisten(turnGen, delayMs = 250L)
                    }
                }
            }
        }
    }

    private suspend fun trimStorageIfNeeded(retentionLimit: Int) {
        if (retentionLimit > 0) {
            dao.trimMessagesToLimit(retentionLimit)
        }
        dao.trimCommandLogsToLimit(50)
    }

    fun executeQuickControl(type: String, target: String = "", extra: String = "") {
        scope.launch {
            val action = HumuAction(type, target, extra)
            if (ActionSafetyPolicy.requiresConfirmation(action)) {
                _pendingConfirmation.value = ActionSafetyPolicy.buildConfirmationRequest(
                    id = confirmationSeq.getAndIncrement(),
                    actions = listOf(action)
                )
                return@launch
            }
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
        if (!ActionSafetyPolicy.isAllowedAction(action.type)) {
            return DeviceActionResult(false, if (useBn) "এই অ্যাকশনটি অনুমোদিত নয়।" else "Action blocked by safety policy.")
        }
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
        scope.launch { dao.deleteMemoryById(id) }
    }

    fun clearMemories() {
        scope.launch { dao.clearMemories() }
    }

    fun submitBossCheckIn(mood: String, note: String = "") {
        scope.launch {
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
        scope.launch {
            val next = when (settings.value.themeMode) {
                ThemeMode.DARK -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.DARK
                ThemeMode.SYSTEM -> ThemeMode.LIGHT
            }
            prefsRepo.updateThemeMode(next)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        scope.launch { prefsRepo.updateThemeMode(mode) }
    }

    fun setLanguageMode(mode: LanguageMode) {
        scope.launch { prefsRepo.updateLanguageMode(mode) }
    }

    fun setBrainEngine(engine: BrainEngine) {
        scope.launch { prefsRepo.updateBrainEngine(engine) }
    }

    fun setPersonalityMode(mode: PersonalityMode) {
        scope.launch { prefsRepo.updatePersonality(mode) }
    }

    fun setResponseStyle(style: ResponseStyle) {
        scope.launch { prefsRepo.updateResponseStyle(style) }
    }

    fun saveCustomGemini(apiKey: String, model: String) {
        scope.launch {
            val prev = settings.value
            val cleanKey = SecretSanitizer.sanitizeApiKey(apiKey)
            val cleanModel = ApiModelUpdater.migrateGeminiModelIfDeprecated(model)
            prefsRepo.updateCustomGeminiConfig(cleanKey, cleanModel)
            if (cleanKey.isNotBlank()) {
                if (prev.brainEngine != BrainEngine.CUSTOM_GEMINI) {
                    prefsRepo.updateBrainEngine(BrainEngine.AUTO_HYBRID)
                }
                _keyTestStatus.value = "Brain key saved ($cleanModel) — checking connection..."
                val test = brainRepo.testCustomGeminiKey(cleanKey, cleanModel, timeoutSec = prev.requestTimeoutSec)
                if (test.success && !test.workingModel.isNullOrBlank() && test.workingModel != cleanModel) {
                    prefsRepo.updateCustomGeminiConfig(cleanKey, test.workingModel)
                }
                _providerTestResults.update { it + ("GEMINI" to test) }
                _keyTestStatus.value = test.message
                if (test.success) {
                    refreshGeminiModelsInternal(cleanKey, autoSelectLatest = false)
                    brainRepo.preconnectProviders(hasCustomGemini = true, hasGroq = prev.groqApiKey.isNotBlank(), customBaseUrl = prev.customOpenAiBaseUrl)
                }
            } else {
                _keyTestStatus.value = "Gemini key cleared; using built-in HUMU Cloud."
            }
        }
    }

    fun saveGroq(apiKey: String, model: String) {
        scope.launch {
            val prev = settings.value
            val cleanKey = SecretSanitizer.sanitizeCommaSeparatedKeys(apiKey)
            val cleanModel = ApiModelUpdater.migrateGroqModelIfDeprecated(model)
            prefsRepo.updateGroqConfig(cleanKey, cleanModel)
            if (cleanKey.isNotBlank()) {
                if (prev.brainEngine != BrainEngine.GROQ_FAST) {
                    prefsRepo.updateBrainEngine(BrainEngine.AUTO_HYBRID)
                }
                _keyTestStatus.value = "Voice keys saved ($cleanModel) — checking connection..."
                val test = brainRepo.testGroqKeys(cleanKey, cleanModel, baseUrl = prev.customOpenAiBaseUrl, timeoutSec = prev.requestTimeoutSec)
                if (test.success && !test.workingModel.isNullOrBlank() && test.workingModel != cleanModel) {
                    prefsRepo.updateGroqConfig(cleanKey, test.workingModel)
                }
                _providerTestResults.update { it + ("GROQ" to test) }
                _keyTestStatus.value = test.message
                if (test.success) {
                    refreshGroqModelsInternal(cleanKey, baseUrl = prev.customOpenAiBaseUrl, autoSelectLatest = false)
                    brainRepo.preconnectProviders(hasCustomGemini = prev.customGeminiApiKey.isNotBlank(), hasGroq = true, customBaseUrl = prev.customOpenAiBaseUrl)
                    voiceManager.preconnectVoice()
                }
            } else {
                _keyTestStatus.value = "Groq key cleared."
            }
        }
    }

    fun clearAllApiKeys() {
        scope.launch {
            prefsRepo.clearAllApiKeys()
            _providerTestResults.value = emptyMap()
            _keyTestStatus.value = "All locally saved API keys were cleared."
        }
    }

    fun updateNetworkAndModelParams(
        baseUrl: String,
        timeoutSec: Int,
        temperature: Float,
        maxOutputTokens: Int
    ) {
        scope.launch {
            if (baseUrl.isNotBlank() && SecretSanitizer.validateHttpsBaseUrl(baseUrl) == null) {
                _keyTestStatus.value = "Invalid Base URL: must start with https://"
                return@launch
            }
            prefsRepo.updateNetworkAndModelParams(baseUrl, timeoutSec, temperature, maxOutputTokens)
            _keyTestStatus.value = "Network & generation parameters saved."
        }
    }

    fun updateRetentionLimit(limit: Int) {
        scope.launch {
            prefsRepo.updateRetentionLimit(limit)
            trimStorageIfNeeded(limit)
        }
    }

    fun updateNotificationAllowlist(packages: Set<String>) {
        scope.launch {
            prefsRepo.updateNotificationAllowlist(packages)
        }
    }

    suspend fun buildExportTranscriptText(): String {
        val all = dao.getAllMessagesAsc()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return buildString {
            appendLine("=== HUMU AI Conversation Export ===")
            appendLine("Exported: ${fmt.format(Date())}")
            appendLine()
            for (m in all) {
                val who = if (m.isFromUser) settings.value.bossName else "HUMU (${m.engineUsed})"
                appendLine("[${fmt.format(Date(m.timestamp))}] $who:")
                appendLine(m.text)
                if (!m.actionLabel.isNullOrBlank()) {
                    appendLine("  Action: ${m.actionLabel}")
                }
                appendLine()
            }
        }
    }

    suspend fun buildExportTranscriptJson(): String {
        val all = dao.getAllMessagesAsc()
        val arr = JSONArray()
        for (m in all) {
            arr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("timestamp", m.timestamp)
                    put("sender", if (m.isFromUser) "user" else "assistant")
                    put("engine", m.engineUsed)
                    put("text", m.text)
                    m.actionLabel?.let { put("action", it) }
                }
            )
        }
        return JSONObject().apply {
            put("app", "HUMU AI")
            put("exportedAt", System.currentTimeMillis())
            put("messageCount", all.size)
            put("messages", arr)
        }.toString(2)
    }

    fun refreshGeminiModels(apiKeyOverride: String? = null) {
        scope.launch {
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
        scope.launch {
            val current = settings.value
            val key = (apiKeyOverride ?: current.groqApiKey).trim()
            if (key.isEmpty()) {
                _groqModels.value = ApiModelUpdater.defaultGroqModels
                _keyTestStatus.value = "Latest Groq catalog loaded (${_groqModels.value.size} models). Add a Groq key to sync live."
                return@launch
            }
            refreshGroqModelsInternal(key, baseUrl = current.customOpenAiBaseUrl, autoSelectLatest = true)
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
                _keyTestStatus.value = "Gemini model update failed: ${SecretSanitizer.redactSecrets(err.localizedMessage ?: "Error")}"
            }
        )
        _isRefreshingModels.value = false
    }

    private suspend fun refreshGroqModelsInternal(
        apiKeysCsv: String,
        baseUrl: String = "",
        autoSelectLatest: Boolean = false
    ) {
        _isRefreshingModels.value = true
        ApiModelUpdater.fetchGroqModels(apiKeysCsv, baseUrl).fold(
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
                _keyTestStatus.value = "Groq model update failed: ${SecretSanitizer.redactSecrets(err.localizedMessage ?: "Error")}"
            }
        )
        _isRefreshingModels.value = false
    }

    fun setGeminiVoice(voiceId: String) {
        scope.launch { prefsRepo.updateGeminiVoiceName(voiceId) }
    }

    fun setGeminiVoiceModel(modelId: String) {
        scope.launch { prefsRepo.updateGeminiVoiceModel(modelId) }
    }

    fun setHumanVoiceInChat(enabled: Boolean) {
        scope.launch { prefsRepo.updateHumanVoiceInChat(enabled) }
    }

    fun setAutoListenOnOpen(enabled: Boolean) {
        scope.launch { prefsRepo.updateAutoListenOnOpen(enabled) }
    }

    fun setHeyHumuEnabled(enabled: Boolean) {
        scope.launch {
            prefsRepo.updateHeyHumuEnabled(enabled)
            syncWakeWordStandbyState(enabled)
        }
    }

    private fun syncWakeWordStandbyState(enabled: Boolean) {
        wakeStandbyJob?.cancel()
        if (!enabled) {
            if (!_isLiveCallActive.value) {
                voiceManager.stopListening()
                HumuBackgroundVoiceService.stop(appContext)
            }
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) return
        HumuBackgroundVoiceService.start(appContext)
        if (!_isLiveCallActive.value && !isListening.value && !isSpeaking.value) {
            scheduleWakeWordListen(delayMs = 350L)
        }
    }

    private fun scheduleWakeWordListen(delayMs: Long = 350L) {
        wakeStandbyJob?.cancel()
        wakeStandbyJob = scope.launch {
            delay(delayMs)
            val current = settings.value
            if (!current.heyHumuEnabled || _isLiveCallActive.value || isSpeaking.value || _aiTurnState.value is AiTurnState.Thinking) {
                return@launch
            }
            val hasMic = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return@launch

            voiceManager.startListening(
                languageMode = current.languageMode,
                preferOffline = !brainRepo.isNetworkAvailable(),
                stopCurrentSpeech = false,
                useFastWhisper = false,
                onError = { errorCode, _ ->
                    if (settings.value.heyHumuEnabled && !_isLiveCallActive.value &&
                        errorCode != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    ) {
                        val backoff = if (errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1_200L else 550L
                        scheduleWakeWordListen(backoff)
                    }
                },
                onResult = { transcript ->
                    val (woke, command) = VoiceAudioHelper.extractWakeCommand(transcript)
                    if (woke) {
                        if (command.isNotBlank()) {
                            startLiveCall(initialCommand = command)
                        } else {
                            startLiveCall()
                            val greet = if (current.languageMode == LanguageMode.ENGLISH) {
                                "Yes Boss, I am listening!"
                            } else {
                                "জি বস, শুনছি!"
                            }
                            voiceManager.speak(greet, current.languageMode) {
                                scheduleAutoRelisten(liveCallGeneration)
                            }
                        }
                    } else if (settings.value.heyHumuEnabled && !_isLiveCallActive.value) {
                        scheduleWakeWordListen(250L)
                    }
                }
            )
        }
    }

    fun checkLiveAndNaturalVoiceModels() {
        if (_isCheckingVoiceModels.value) return
        scope.launch {
            _isCheckingVoiceModels.value = true
            _voiceModelCheckStatus.value = "Checking live Gemini, Groq & natural female voice models..."
            val current = settings.value

            val geminiResult = if (current.customGeminiApiKey.isNotBlank()) {
                brainRepo.testCustomGeminiKey(
                    current.customGeminiApiKey,
                    current.customGeminiModel,
                    timeoutSec = current.requestTimeoutSec
                )
            } else {
                brainRepo.testBuiltInGemini()
            }

            val groqResult = if (current.groqApiKey.isNotBlank()) {
                brainRepo.testGroqKeys(
                    current.groqApiKey,
                    current.groqModel,
                    baseUrl = current.customOpenAiBaseUrl,
                    timeoutSec = current.requestTimeoutSec
                )
            } else null

            val (cloudVoiceOk, voiceMsg) = voiceManager.checkCloudFemaleVoiceHealth()

            val summary = buildString {
                append(if (geminiResult.success) "✓ ${geminiResult.message}" else "⚠ ${geminiResult.message}")
                if (groqResult != null) {
                    append("\n")
                    append(if (groqResult.success) "✓ Groq: ${groqResult.message}" else "⚠ Groq: ${groqResult.message}")
                }
                append("\n")
                append(if (cloudVoiceOk) "✓ Voice: $voiceMsg" else "ℹ Voice: $voiceMsg")
            }
            _voiceModelCheckStatus.value = summary
            _isCheckingVoiceModels.value = false

            val firstName = current.bossName.substringBefore(" ").ifBlank { "Rakib" }
            val testLine = if (current.languageMode == LanguageMode.ENGLISH) {
                "Hi $firstName Boss! My live brain and pure female voice are checked and ready."
            } else {
                "হ্যালো $firstName বস! লাইভ ব্রেইন এবং আমার মেয়ে কণ্ঠ চেক করা হয়েছে, সব ঠিক আছে!"
            }
            voiceManager.speak(testLine, current.languageMode)
        }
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
        scope.launch {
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

    fun saveAndTestApiKey(engine: BrainEngine, apiKey: String, model: String) {
        val providerKey = when (engine) {
            BrainEngine.GROQ_FAST -> "GROQ"
            else -> "GEMINI"
        }
        scope.launch {
            val cleanKey = when (engine) {
                BrainEngine.GROQ_FAST -> SecretSanitizer.sanitizeCommaSeparatedKeys(apiKey)
                else -> SecretSanitizer.sanitizeApiKey(apiKey)
            }
            val prev = settings.value
            val initialModel = when (engine) {
                BrainEngine.GROQ_FAST -> ApiModelUpdater.migrateGroqModelIfDeprecated(model)
                else -> ApiModelUpdater.migrateGeminiModelIfDeprecated(model)
            }
            when (engine) {
                BrainEngine.GROQ_FAST -> {
                    prefsRepo.updateGroqConfig(cleanKey, initialModel)
                    if (cleanKey.isNotBlank() && prev.brainEngine != BrainEngine.GROQ_FAST) {
                        prefsRepo.updateBrainEngine(BrainEngine.AUTO_HYBRID)
                    }
                }
                else -> {
                    prefsRepo.updateCustomGeminiConfig(cleanKey, initialModel)
                    if (cleanKey.isNotBlank() && prev.brainEngine != BrainEngine.CUSTOM_GEMINI) {
                        prefsRepo.updateBrainEngine(BrainEngine.AUTO_HYBRID)
                    }
                }
            }
            val current = settings.value
            _testingProvider.value = providerKey
            _keyTestStatus.value = "Saving & testing $providerKey connection..."
            val result = when (engine) {
                BrainEngine.GROQ_FAST -> brainRepo.testGroqKeys(
                    cleanKey,
                    initialModel,
                    baseUrl = current.customOpenAiBaseUrl,
                    timeoutSec = current.requestTimeoutSec
                )
                else -> brainRepo.testCustomGeminiKey(
                    cleanKey,
                    initialModel,
                    timeoutSec = current.requestTimeoutSec
                )
            }
            if (result.success && !result.workingModel.isNullOrBlank()) {
                when (engine) {
                    BrainEngine.GROQ_FAST -> prefsRepo.updateGroqConfig(cleanKey, result.workingModel)
                    else -> prefsRepo.updateCustomGeminiConfig(cleanKey, result.workingModel)
                }
            }
            _providerTestResults.update { it + (providerKey to result) }
            _keyTestStatus.value = result.message
            _testingProvider.value = null

            if (result.success) {
                when {
                    engine == BrainEngine.GROQ_FAST -> {
                        refreshGroqModelsInternal(cleanKey, baseUrl = current.customOpenAiBaseUrl, autoSelectLatest = false)
                        brainRepo.preconnectProviders(hasCustomGemini = current.customGeminiApiKey.isNotBlank(), hasGroq = true, customBaseUrl = current.customOpenAiBaseUrl)
                        voiceManager.preconnectVoice()
                    }
                    cleanKey.isNotBlank() -> {
                        refreshGeminiModelsInternal(cleanKey, autoSelectLatest = false)
                        brainRepo.preconnectProviders(hasCustomGemini = true, hasGroq = current.groqApiKey.isNotBlank(), customBaseUrl = current.customOpenAiBaseUrl)
                    }
                }
            }
        }
    }

    fun testApiKey(engine: BrainEngine, apiKey: String, model: String) {
        val providerKey = when (engine) {
            BrainEngine.GROQ_FAST -> "GROQ"
            else -> "GEMINI"
        }
        val current = settings.value
        scope.launch {
            _testingProvider.value = providerKey
            _keyTestStatus.value = "Testing $providerKey connection..."
            val result = when (engine) {
                BrainEngine.GROQ_FAST -> brainRepo.testGroqKeys(
                    apiKey,
                    model,
                    baseUrl = current.customOpenAiBaseUrl,
                    timeoutSec = current.requestTimeoutSec
                )
                else -> brainRepo.testCustomGeminiKey(
                    apiKey,
                    model,
                    timeoutSec = current.requestTimeoutSec
                )
            }
            _providerTestResults.update { it + (providerKey to result) }
            _keyTestStatus.value = result.message
            _testingProvider.value = null

            if (result.success) {
                when {
                    engine == BrainEngine.GROQ_FAST -> refreshGroqModelsInternal(apiKey, baseUrl = current.customOpenAiBaseUrl)
                    apiKey.isNotBlank() -> refreshGeminiModelsInternal(apiKey)
                }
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
        scope.launch {
            prefsRepo.updateVoiceSettings(pitch, rate, volume, voiceName, autoSpeak, autoListen)
        }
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
        scope.launch {
            prefsRepo.updateBossProfile(name, remindersEnabled)
        }
    }

    fun refreshInstalledApps() {
        scope.launch {
            deviceController.refreshInstalledApps()
        }
    }

    fun clearChatHistory() {
        scope.launch {
            dao.clearMessages()
            lastUserPrompt = ""
            seedWelcomeIfEmpty()
        }
    }

    fun dismissError() {
        _aiTurnState.value = AiTurnState.Idle
        voiceManager.clearError()
    }

    companion object {
        private const val TAG = "HumuLiveRuntime"

        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: HumuLiveAgentRuntime? = null

        fun getInstance(context: Context): HumuLiveAgentRuntime {
            return instance ?: synchronized(this) {
                instance ?: HumuLiveAgentRuntime(context.applicationContext).also { instance = it }
            }
        }
    }
}
