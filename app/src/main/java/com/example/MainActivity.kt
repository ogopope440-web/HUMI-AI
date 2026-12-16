package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.accessibility.HumuAccessibilityBridge
import com.example.ai.PendingActionConfirmation
import com.example.ai.configureAppCheck
import com.example.data.prefs.LanguageMode
import com.example.service.HumuNotificationListenerService
import com.example.ui.components.HumuFloatingBottomBar
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceOrbScreen
import com.example.ui.theme.HumuAiTheme
import com.example.ui.viewmodel.HumuViewModel
import kotlinx.coroutines.launch

enum class HumuTab(
    val titleEn: String,
    val titleBn: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    HOME("Home", "হোম", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    CHAT("Chat", "চ্যাট", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chat"),
    HISTORY("History", "হিস্টোরি", Icons.Filled.History, Icons.Outlined.History, "nav_history"),
    SETTINGS("Settings", "সেটিংস", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

class MainActivity : ComponentActivity() {

    private var launchVoiceRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // STEP 1: Mandatory Firebase App Check wiring before any UI or ViewModel
        configureAppCheck(this, intent)

        launchVoiceRequested = intent?.getBooleanExtra(EXTRA_START_VOICE, false) == true

        enableEdgeToEdge()
        setContent {
            val viewModel: HumuViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            HumuAiTheme(themeMode = settings.themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HumuMainShell(
                        viewModel = viewModel,
                        launchVoiceRequested = launchVoiceRequested,
                        onLaunchVoiceHandled = { launchVoiceRequested = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_START_VOICE, false)) {
            launchVoiceRequested = true
        }
    }

    companion object {
        const val EXTRA_START_VOICE = "extra_start_voice"
    }
}

@Composable
fun HumuMainShell(
    viewModel: HumuViewModel,
    launchVoiceRequested: Boolean,
    onLaunchVoiceHandled: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val isWideScreen = config.screenWidthDp >= 640

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val commandLogs by viewModel.commandLogs.collectAsStateWithLifecycle()
    val agentMemories by viewModel.agentMemories.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isLiveCallActive by viewModel.isLiveCallActive.collectAsStateWithLifecycle()
    val isMicMuted by viewModel.isMicMuted.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val isVoicePaused by viewModel.isVoicePaused.collectAsStateWithLifecycle()
    val canReplayVoice by viewModel.canReplayVoice.collectAsStateWithLifecycle()
    val activeSpokenText by viewModel.activeSpokenText.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val draftTranscript by viewModel.draftTranscript.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsLevel.collectAsStateWithLifecycle()
    val aiTurnState by viewModel.aiTurnState.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val activeVoiceStatus by viewModel.activeVoiceStatus.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val isTorchOn by viewModel.isTorchOn.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val testingProvider by viewModel.testingProvider.collectAsStateWithLifecycle()
    val providerTestResults by viewModel.providerTestResults.collectAsStateWithLifecycle()
    val keyTestStatus by viewModel.keyTestStatus.collectAsStateWithLifecycle()
    val geminiModels by viewModel.geminiModels.collectAsStateWithLifecycle()
    val groqModels by viewModel.groqModels.collectAsStateWithLifecycle()
    val isRefreshingModels by viewModel.isRefreshingModels.collectAsStateWithLifecycle()
    val isCheckingVoiceModels by viewModel.isCheckingVoiceModels.collectAsStateWithLifecycle()
    val voiceModelCheckStatus by viewModel.voiceModelCheckStatus.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(HumuTab.HOME) }
    var showLiveOrbScreen by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    val useBn = settings.languageMode != LanguageMode.ENGLISH

    fun checkPhonePermissionsGranted(): Boolean {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        return hasMic && hasContacts
    }

    var hasPhonePermissions by remember { mutableStateOf(checkPhonePermissionsGranted()) }
    var isNotificationAccessEnabled by remember {
        mutableStateOf(HumuNotificationListenerService.isEnabled(context))
    }
    var isSystemWriteEnabled by remember {
        mutableStateOf(Settings.System.canWrite(context))
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPhonePermissions = checkPhonePermissionsGranted()
        if (granted) {
            showLiveOrbScreen = true
            viewModel.startLiveCall()
        }
    }

    val draftMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPhonePermissions = checkPhonePermissionsGranted()
        if (granted) {
            viewModel.startVoiceDraftCapture()
        }
    }

    val allPhonePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        hasPhonePermissions = checkPhonePermissionsGranted()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        hasPhonePermissions = checkPhonePermissionsGranted()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (settings.autoListenOnOpen && !launchVoiceRequested) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                showLiveOrbScreen = true
                viewModel.startLiveCall()
            }
        }
    }

    LaunchedEffect(launchVoiceRequested) {
        if (launchVoiceRequested) {
            currentTab = HumuTab.HOME
            showLiveOrbScreen = true
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                viewModel.startLiveCall()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            onLaunchVoiceHandled()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.setAppInForeground(true)
                }
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.setAppInForeground(true)
                    hasPhonePermissions = checkPhonePermissionsGranted()
                    isNotificationAccessEnabled = HumuNotificationListenerService.isEnabled(context)
                    isSystemWriteEnabled = Settings.System.canWrite(context)
                    viewModel.refreshConnectivityAndAccessibility()
                    viewModel.refreshInstalledApps()
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.setAppInForeground(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = !showLiveOrbScreen && currentTab != HumuTab.HOME) {
        currentTab = HumuTab.HOME
    }

    val openVoiceOrbAndListen: () -> Unit = {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            showLiveOrbScreen = true
            if (!isLiveCallActive) {
                viewModel.startLiveCall()
            }
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val captureEditableDraftMic: () -> Unit = {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            viewModel.startVoiceDraftCapture()
        } else {
            draftMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val nextLanguageAction: () -> Unit = {
        val modes = LanguageMode.entries
        val next = modes[(modes.indexOf(settings.languageMode) + 1) % modes.size]
        viewModel.setLanguageMode(next)
    }

    fun shareExportPayload(payload: String, mimeType: String, subject: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, payload)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, subject))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (isWideScreen) {
                        NavigationRail {
                            HumuTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.titleEn
                                        )
                                    },
                                    label = { Text(if (useBn) tab.titleBn else tab.titleEn) },
                                    modifier = Modifier.testTag(tab.tag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (currentTab) {
                            HumuTab.HOME -> HomeScreen(
                                settings = settings,
                                isLiveCallActive = isLiveCallActive,
                                isListening = isListening,
                                isSpeaking = isSpeaking,
                                activeSpokenText = activeSpokenText,
                                partialTranscript = partialTranscript,
                                rmsLevel = rmsLevel,
                                aiTurnState = aiTurnState,
                                voiceError = voiceError,
                                isAccessibilityConnected = isAccessibilityConnected,
                                hasPhonePermissions = hasPhonePermissions,
                                isOnline = isOnline,
                                onTapOrb = openVoiceOrbAndListen,
                                onRequestPhonePermissions = {
                                    val perms = buildList {
                                        add(Manifest.permission.RECORD_AUDIO)
                                        add(Manifest.permission.READ_CONTACTS)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            add(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    }.toTypedArray()
                                    allPhonePermissionsLauncher.launch(perms)
                                },
                                onSendCommand = viewModel::sendUserMessage,
                                onBossCheckIn = { mood -> viewModel.submitBossCheckIn(mood) },
                                onToggleTheme = viewModel::toggleThemeQuick,
                                onCycleLanguage = nextLanguageAction,
                                onOpenChatTab = { currentTab = HumuTab.CHAT },
                                onOpenHistoryTab = { currentTab = HumuTab.HISTORY },
                                onOpenSettingsTab = { currentTab = HumuTab.SETTINGS },
                                onDismissError = viewModel::dismissError,
                                isVoicePaused = isVoicePaused,
                                onPauseVoice = viewModel::pauseVoice,
                                onResumeVoice = viewModel::resumeVoice,
                                onStopVoice = viewModel::stopVoicePlayback,
                                onRetryLast = viewModel::regenerateLastReply
                            )
                            HumuTab.CHAT -> ChatScreen(
                                settings = settings,
                                messages = messages,
                                isListening = isListening,
                                isSpeaking = isSpeaking,
                                aiTurnState = aiTurnState,
                                onSendMessage = viewModel::sendUserMessage,
                                onTapMic = openVoiceOrbAndListen,
                                onSpeakText = { text -> viewModel.voiceManager.speak(text, settings.languageMode) },
                                onClearChat = viewModel::clearChatHistory,
                                modifier = Modifier.padding(bottom = if (isWideScreen) 0.dp else 84.dp),
                                isVoicePaused = isVoicePaused,
                                canReplayVoice = canReplayVoice,
                                partialTranscript = partialTranscript,
                                draftTranscript = draftTranscript,
                                voiceError = voiceError,
                                onConsumeDraft = viewModel::clearDraftTranscript,
                                onTapDraftMic = captureEditableDraftMic,
                                onStopGeneration = viewModel::cancelGeneration,
                                onRegenerateLast = viewModel::regenerateLastReply,
                                onPauseVoice = viewModel::pauseVoice,
                                onResumeVoice = viewModel::resumeVoice,
                                onStopVoice = viewModel::stopVoicePlayback,
                                onReplayVoice = viewModel::replayLastVoice,
                                onExportChat = { showExportDialog = true }
                            )
                            HumuTab.HISTORY -> HistoryScreen(
                                settings = settings,
                                messages = messages,
                                commandLogs = commandLogs,
                                agentMemories = agentMemories,
                                isAccessibilityConnected = isAccessibilityConnected,
                                onOpenChatTab = { currentTab = HumuTab.CHAT },
                                onDeleteMemory = viewModel::deleteMemory,
                                onClearHistory = viewModel::clearChatHistory,
                                modifier = Modifier.padding(bottom = if (isWideScreen) 0.dp else 84.dp),
                                onExportHistory = { showExportDialog = true }
                            )
                            HumuTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                savedChatsCount = messages.size,
                                savedMemoriesCount = agentMemories.size,
                                isAccessibilityConnected = isAccessibilityConnected,
                                isNotificationAccessEnabled = isNotificationAccessEnabled,
                                isSystemWriteEnabled = isSystemWriteEnabled,
                                hasPhonePermissions = hasPhonePermissions,
                                availableVoices = availableVoices,
                                geminiModels = geminiModels,
                                groqModels = groqModels,
                                isRefreshingModels = isRefreshingModels,
                                testingProvider = testingProvider,
                                providerTestResults = providerTestResults,
                                keyTestStatus = keyTestStatus,
                                activeVoiceStatus = activeVoiceStatus,
                                isCheckingVoiceModels = isCheckingVoiceModels,
                                voiceModelCheckStatus = voiceModelCheckStatus,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetLanguageMode = viewModel::setLanguageMode,
                                onSetBrainEngine = viewModel::setBrainEngine,
                                onSetPersonality = viewModel::setPersonalityMode,
                                onSetResponseStyle = viewModel::setResponseStyle,
                                onSaveCustomGemini = viewModel::saveCustomGemini,
                                onSaveGroq = viewModel::saveGroq,
                                onRefreshGeminiModels = viewModel::refreshGeminiModels,
                                onRefreshGroqModels = viewModel::refreshGroqModels,
                                onSetGeminiVoice = viewModel::setGeminiVoice,
                                onSetGeminiVoiceModel = viewModel::setGeminiVoiceModel,
                                onSetHumanVoiceInChat = viewModel::setHumanVoiceInChat,
                                onSetAutoListenOnOpen = viewModel::setAutoListenOnOpen,
                                onSetHeyHumuEnabled = viewModel::setHeyHumuEnabled,
                                onCheckLiveAndNaturalVoiceModels = viewModel::checkLiveAndNaturalVoiceModels,
                                onPreviewGeminiVoice = viewModel::previewGeminiVoice,
                                onApplyFemalePreset = viewModel::applyFemaleVoicePreset,
                                onRefreshDeviceVoices = viewModel::refreshDeviceVoices,
                                onPreviewSpecificVoice = viewModel::previewSpecificVoice,
                                onTestApiKey = viewModel::testApiKey,
                                onClearKeyStatus = viewModel::clearKeyTestStatus,
                                onUpdateVoice = viewModel::updateVoiceSettings,
                                onUpdateBossProfile = viewModel::updateBossProfile,
                                onClearChatHistory = viewModel::clearChatHistory,
                                onClearMemories = viewModel::clearMemories,
                                onRequestPhonePermissions = {
                                    val perms = buildList {
                                        add(Manifest.permission.RECORD_AUDIO)
                                        add(Manifest.permission.READ_CONTACTS)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            add(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    }.toTypedArray()
                                    allPhonePermissionsLauncher.launch(perms)
                                },
                                modifier = Modifier.padding(bottom = if (isWideScreen) 0.dp else 84.dp),
                                installedApps = installedApps,
                                onClearAllApiKeys = viewModel::clearAllApiKeys,
                                onUpdateNetworkParams = viewModel::updateNetworkAndModelParams,
                                onUpdateRetentionLimit = viewModel::updateRetentionLimit,
                                onUpdateNotificationAllowlist = viewModel::updateNotificationAllowlist,
                                onExportChat = { showExportDialog = true },
                                onSaveAndTestApiKey = viewModel::saveAndTestApiKey
                            )
                        }
                    }
                }

                if (!isWideScreen) {
                    HumuFloatingBottomBar(
                        currentTab = currentTab,
                        useBn = useBn,
                        isLiveCallActive = isLiveCallActive,
                        onSelectTab = { currentTab = it },
                        onCenterOrbClick = openVoiceOrbAndListen,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }

        // Full-Screen Cosmic 3D Planet Orb Overlay
        AnimatedVisibility(
            visible = showLiveOrbScreen,
            enter = fadeIn() + slideInVertically { it / 4 },
            exit = fadeOut() + slideOutVertically { it / 4 }
        ) {
            VoiceOrbScreen(
                settings = settings,
                isLiveCallActive = isLiveCallActive,
                isMicMuted = isMicMuted,
                isListening = isListening,
                isSpeaking = isSpeaking,
                isAccessibilityConnected = isAccessibilityConnected,
                partialTranscript = partialTranscript,
                latestReply = messages.lastOrNull { !it.isFromUser }?.text.orEmpty(),
                rmsLevel = rmsLevel,
                aiTurnState = aiTurnState,
                voiceError = voiceError,
                onTapOrb = viewModel::onLiveOrbTapped,
                onMuteToggle = viewModel::toggleLiveMute,
                onEndSession = {
                    viewModel.endLiveCall()
                    showLiveOrbScreen = false
                },
                onMinimize = {
                    showLiveOrbScreen = false
                    if (isLiveCallActive && isAccessibilityConnected) {
                        (context as? ComponentActivity)?.moveTaskToBack(true)
                    }
                },
                onOpenAccessibility = { HumuAccessibilityBridge.openAccessibilitySettings(context) },
                isVoicePaused = isVoicePaused,
                pendingConfirmation = pendingConfirmation,
                onPauseVoice = viewModel::pauseVoice,
                onResumeVoice = viewModel::resumeVoice,
                onStopVoice = viewModel::stopVoicePlayback,
                onConfirmAction = viewModel::confirmPendingAction,
                onCancelAction = viewModel::cancelPendingAction
            )
        }

        // Global Confirmation Gate for Sensitive Actions (when VoiceOrbScreen is closed)
        val pending = pendingConfirmation
        if (pending != null && !showLiveOrbScreen) {
            PendingActionConfirmDialog(
                confirmation = pending,
                useBn = useBn,
                onConfirm = viewModel::confirmPendingAction,
                onCancel = viewModel::cancelPendingAction
            )
        }

        if (showExportDialog) {
            AlertDialog(
                onDismissRequest = { showExportDialog = false },
                title = { Text(if (useBn) "কথোপকথন এক্সপোর্ট করুন" else "Export Conversation") },
                text = {
                    Text(
                        if (useBn) {
                            "কোন ফরম্যাটে শেয়ার বা সংরক্ষণ করতে চান?"
                        } else {
                            "Choose a format to share or save via Android Share Sheet:"
                        }
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        showExportDialog = false
                        scope.launch {
                            val txt = viewModel.buildExportTranscriptText()
                            shareExportPayload(txt, "text/plain", "HUMU AI Conversation Transcript")
                        }
                    }) {
                        Text("Text (.txt)")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            showExportDialog = false
                            scope.launch {
                                val json = viewModel.buildExportTranscriptJson()
                                shareExportPayload(json, "application/json", "HUMU AI Conversation JSON")
                            }
                        }) {
                            Text("JSON")
                        }
                        TextButton(onClick = { showExportDialog = false }) {
                            Text(if (useBn) "বাতিল" else "Cancel")
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun PendingActionConfirmDialog(
    confirmation: PendingActionConfirmation,
    useBn: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                text = if (useBn) confirmation.titleBn else confirmation.titleEn,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (useBn) confirmation.summaryBn else confirmation.summaryEn,
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = confirmation.previewDetail,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_sensitive_action_btn")
            ) {
                Text(if (useBn) "কনফার্ম করুন" else "Confirm")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_sensitive_action_btn")
            ) {
                Text(if (useBn) "বাতিল করুন" else "Cancel")
            }
        },
        modifier = Modifier.testTag("pending_action_confirm_dialog")
    )
}
