package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.data.prefs.LanguageMode
import com.example.ui.components.HumuFloatingBottomBar
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ControlCenterScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VoiceOrbScreen
import com.example.ui.theme.HumuAiTheme
import com.example.ui.viewmodel.HumuViewModel

enum class HumuTab(
    val titleEn: String,
    val titleBn: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    HOME("Home", "হোম", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    CHAT("Chat", "চ্যাট", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chat"),
    CONTROL("Control", "কন্ট্রোল", Icons.Filled.Tune, Icons.Outlined.Tune, "nav_control"),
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
    val config = LocalConfiguration.current
    val isWideScreen = config.screenWidthDp >= 640

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val commandLogs by viewModel.commandLogs.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsLevel.collectAsStateWithLifecycle()
    val aiTurnState by viewModel.aiTurnState.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val isTorchOn by viewModel.isTorchOn.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val keyTestStatus by viewModel.keyTestStatus.collectAsStateWithLifecycle()
    val geminiModels by viewModel.geminiModels.collectAsStateWithLifecycle()
    val groqModels by viewModel.groqModels.collectAsStateWithLifecycle()
    val elevenLabsModels by viewModel.elevenLabsModels.collectAsStateWithLifecycle()
    val elevenRemoteVoices by viewModel.elevenRemoteVoices.collectAsStateWithLifecycle()
    val isRefreshingModels by viewModel.isRefreshingModels.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(HumuTab.HOME) }
    var showLiveOrbScreen by remember { mutableStateOf(false) }
    val useBn = settings.languageMode != LanguageMode.ENGLISH

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showLiveOrbScreen = true
            viewModel.startVoiceCapture()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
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
                viewModel.startVoiceCapture()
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
                viewModel.startVoiceCapture()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            onLaunchVoiceHandled()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshConnectivityAndAccessibility()
                viewModel.refreshInstalledApps()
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
            viewModel.toggleSpeechOrMic(hasMicPermission = true) {}
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val nextLanguageAction: () -> Unit = {
        val modes = LanguageMode.entries
        val next = modes[(modes.indexOf(settings.languageMode) + 1) % modes.size]
        viewModel.setLanguageMode(next)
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
                                latestAssistantMessage = messages.lastOrNull { !it.isFromUser },
                                isListening = isListening,
                                isSpeaking = isSpeaking,
                                partialTranscript = partialTranscript,
                                rmsLevel = rmsLevel,
                                aiTurnState = aiTurnState,
                                voiceError = voiceError,
                                isAccessibilityConnected = isAccessibilityConnected,
                                isOnline = isOnline,
                                bossGreeting = viewModel.buildBossGreeting(settings),
                                onTapOrb = openVoiceOrbAndListen,
                                onSendCommand = viewModel::sendUserMessage,
                                onBossCheckIn = { mood -> viewModel.submitBossCheckIn(mood) },
                                onToggleTheme = viewModel::toggleThemeQuick,
                                onCycleLanguage = nextLanguageAction,
                                onOpenChatTab = { currentTab = HumuTab.CHAT },
                                onOpenControlsTab = { currentTab = HumuTab.CONTROL },
                                onOpenSettingsTab = { currentTab = HumuTab.SETTINGS },
                                onDismissError = viewModel::dismissError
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
                                modifier = Modifier.padding(bottom = if (isWideScreen) 0.dp else 84.dp)
                            )
                            HumuTab.CONTROL -> ControlCenterScreen(
                                settings = settings,
                                isAccessibilityConnected = isAccessibilityConnected,
                                isTorchOn = isTorchOn,
                                installedApps = installedApps,
                                commandLogs = commandLogs,
                                deviceController = viewModel.deviceController,
                                onQuickControl = viewModel::executeQuickControl,
                                onRefreshApps = viewModel::refreshInstalledApps,
                                modifier = Modifier.padding(bottom = if (isWideScreen) 0.dp else 84.dp)
                            )
                            HumuTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                savedChatsCount = messages.size,
                                isAccessibilityConnected = isAccessibilityConnected,
                                availableVoices = availableVoices,
                                geminiModels = geminiModels,
                                groqModels = groqModels,
                                elevenLabsModels = elevenLabsModels,
                                elevenRemoteVoices = elevenRemoteVoices,
                                isRefreshingModels = isRefreshingModels,
                                keyTestStatus = keyTestStatus,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetLanguageMode = viewModel::setLanguageMode,
                                onSetBrainEngine = viewModel::setBrainEngine,
                                onSetPersonality = viewModel::setPersonalityMode,
                                onSetResponseStyle = viewModel::setResponseStyle,
                                onSaveCustomGemini = viewModel::saveCustomGemini,
                                onSaveGroq = viewModel::saveGroq,
                                onSaveElevenLabs = viewModel::saveElevenLabs,
                                onRefreshGeminiModels = viewModel::refreshGeminiModels,
                                onRefreshGroqModels = viewModel::refreshGroqModels,
                                onRefreshElevenLabsCatalog = viewModel::refreshElevenLabsCatalog,
                                onSetElevenLabsVoice = viewModel::setElevenLabsVoice,
                                onSetElevenLabsModel = viewModel::setElevenLabsModel,
                                onApplyFemalePreset = viewModel::applyFemaleVoicePreset,
                                onRefreshDeviceVoices = viewModel::refreshDeviceVoices,
                                onPreviewSpecificVoice = viewModel::previewSpecificVoice,
                                onTestApiKey = viewModel::testApiKey,
                                onClearKeyStatus = viewModel::clearKeyTestStatus,
                                onUpdateVoice = viewModel::updateVoiceSettings,
                                onPreviewVoice = viewModel::previewFemaleVoice,
                                onUpdateBossProfile = viewModel::updateBossProfile,
                                onClearChatHistory = viewModel::clearChatHistory,
                                onOpenControlsTab = { currentTab = HumuTab.CONTROL },
                                modifier = Modifier.padding(bottom = if (isWideScreen) 0.dp else 84.dp)
                            )
                        }
                    }
                }

                if (!isWideScreen) {
                    HumuFloatingBottomBar(
                        currentTab = currentTab,
                        useBn = useBn,
                        onSelectTab = { currentTab = it },
                        onCenterOrbClick = openVoiceOrbAndListen,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }

        // Full-Screen Cosmic 3D Planet Orb Overlay (Screenshot 1)
        AnimatedVisibility(
            visible = showLiveOrbScreen,
            enter = fadeIn() + slideInVertically { it / 4 },
            exit = fadeOut() + slideOutVertically { it / 4 }
        ) {
            VoiceOrbScreen(
                settings = settings,
                isListening = isListening,
                isSpeaking = isSpeaking,
                partialTranscript = partialTranscript,
                latestReply = messages.lastOrNull { !it.isFromUser }?.text.orEmpty(),
                rmsLevel = rmsLevel,
                aiTurnState = aiTurnState,
                onTapOrb = openVoiceOrbAndListen,
                onMuteToggle = openVoiceOrbAndListen,
                onEndSession = {
                    viewModel.stopVoiceCapture()
                    viewModel.voiceManager.stopSpeaking()
                    showLiveOrbScreen = false
                },
                onMinimize = { showLiveOrbScreen = false }
            )
        }
    }
}
