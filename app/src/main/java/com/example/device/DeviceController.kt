package com.example.device

import android.Manifest
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.accessibility.HumuAccessibilityBridge
import com.example.accessibility.ScrollDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class InstalledAppInfo(
    val appName: String,
    val packageName: String,
    val isSystemApp: Boolean,
    val icon: Drawable? = null
)

data class DeviceActionResult(
    val success: Boolean,
    val message: String,
    val requiresAccessibility: Boolean = false
)

class DeviceController(private val context: Context) {

    private val packageManager = context.packageManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private val _isTorchOn = MutableStateFlow(false)
    val isTorchOn: StateFlow<Boolean> = _isTorchOn.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            _isTorchOn.value = enabled
        }
    }

    init {
        try {
            cameraManager?.registerTorchCallback(torchCallback, null)
        } catch (e: Exception) {
            Log.w(TAG, "Torch callback registration failed", e)
        }
    }

    fun cleanup() {
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {
        }
    }

    suspend fun refreshInstalledApps() = withContext(Dispatchers.IO) {
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }

        val apps = resolveInfos
            .distinctBy { it.activityInfo.packageName }
            .mapNotNull { info ->
                val pkg = info.activityInfo.packageName
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(packageManager)?.toString()?.trim().orEmpty()
                if (label.isEmpty()) return@mapNotNull null
                val isSys = (info.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                InstalledAppInfo(
                    appName = label,
                    packageName = pkg,
                    isSystemApp = isSys,
                    icon = runCatching { info.loadIcon(packageManager) }.getOrNull()
                )
            }
            .sortedBy { it.appName.lowercase() }

        _installedApps.value = apps
    }

    suspend fun launchAppByName(query: String): DeviceActionResult {
        if (_installedApps.value.isEmpty()) {
            refreshInstalledApps()
        }
        val normalized = normalizeAppAlias(query.trim().lowercase())
        val apps = _installedApps.value

        val tokens = normalized.split(" ").filter { it.length >= 2 }
        val exact = apps.firstOrNull { it.appName.lowercase() == normalized }
        val starts = apps.firstOrNull { it.appName.lowercase().startsWith(normalized) }
        val contains = apps.firstOrNull {
            it.appName.lowercase().contains(normalized) ||
                it.packageName.lowercase().contains(normalized)
        }
        val tokenMatch = if (tokens.isNotEmpty()) {
            apps.firstOrNull { app ->
                val nameLower = app.appName.lowercase()
                tokens.all { t -> nameLower.contains(t) }
            }
        } else null
        val match = exact ?: starts ?: contains ?: tokenMatch

        if (match != null) {
            return launchPackage(match.packageName, match.appName)
        }

        // Special system shortcuts even if not in launcher list
        return when {
            normalized.contains("setting") || normalized.contains("সেটিং") -> openSettingsPanel("main")
            normalized.contains("wifi") || normalized.contains("ওয়াইফাই") -> openSettingsPanel("wifi")
            normalized.contains("bluetooth") || normalized.contains("ব্লুটুথ") -> openSettingsPanel("bluetooth")
            normalized.contains("camera") || normalized.contains("ক্যামেরা") -> openCamera()
            normalized.contains("dialer") || normalized.contains("phone") || normalized.contains("কল") -> openDialer("")
            else -> DeviceActionResult(false, "App '$query' khuje pai ni, Rakib Boss.")
        }
    }

    fun launchPackage(packageName: String, displayName: String = packageName): DeviceActionResult {
        return try {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntent != null) {
                context.startActivity(launchIntent)
                DeviceActionResult(true, "$displayName open kore diyechi.")
            } else {
                DeviceActionResult(false, "$displayName launch kora jacche na.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed launching $packageName", e)
            DeviceActionResult(false, "$displayName open korte problem hoyeche.")
        }
    }

    fun openAppInfo(packageName: String): DeviceActionResult {
        return try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, "App settings open korechi.")
        } catch (e: Exception) {
            DeviceActionResult(false, "App info open kora jay ni.")
        }
    }

    fun requestUninstallApp(packageName: String, appName: String): DeviceActionResult {
        return try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, "$appName uninstall prompt open korechi.")
        } catch (e: Exception) {
            DeviceActionResult(false, "$appName uninstall screen open kora jay ni.")
        }
    }

    fun toggleFlashlight(turnOn: Boolean? = null): DeviceActionResult {
        val manager = cameraManager ?: return DeviceActionResult(false, "Flashlight hardware pawa jay ni.")
        return try {
            val flashIds = manager.cameraIdList.filter { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }.sortedByDescending { id ->
                val facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
                facing == CameraCharacteristics.LENS_FACING_BACK
            }
            if (flashIds.isEmpty()) {
                return DeviceActionResult(false, "Camera flash available na.")
            }

            val nextState = turnOn ?: !_isTorchOn.value
            var switched = false
            for (id in flashIds) {
                val ok = runCatching {
                    manager.setTorchMode(id, nextState)
                    true
                }.getOrDefault(false)
                if (ok) {
                    switched = true
                    break
                }
            }
            if (!switched) {
                return DeviceActionResult(false, "Flashlight control kora jay ni (camera onno app e use hochhe).")
            }
            _isTorchOn.value = nextState
            DeviceActionResult(
                true,
                if (nextState) "Flashlight jwaliye diyechi, Boss." else "Flashlight bondho kore diyechi, Boss."
            )
        } catch (e: Exception) {
            Log.e(TAG, "Torch error", e)
            DeviceActionResult(false, "Flashlight control kora jay ni.")
        }
    }

    fun adjustVolume(action: String): DeviceActionResult {
        return try {
            when (action.lowercase()) {
                "up", "increase", "baraw" -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Volume bariye diyechi.")
                }
                "down", "decrease", "komaw" -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Volume komiye diyechi.")
                }
                "mute", "silent" -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Sound mute kore diyechi.")
                }
                "unmute" -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Sound unmute kore diyechi.")
                }
                else -> DeviceActionResult(false, "Volume command bujhte pari ni.")
            }
        } catch (e: Exception) {
            DeviceActionResult(false, "Volume change kora jay ni.")
        }
    }

    fun dispatchMediaControl(action: String): DeviceActionResult {
        val keyCode = when (action.lowercase()) {
            "play", "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip", "change" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return try {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            val label = when (action.lowercase()) {
                "next", "skip", "change" -> "Poroborti gaan e change korechi."
                "previous", "prev", "back" -> "Ager gaan e phiriye diyechi."
                "pause" -> "Gaan pause korechi."
                else -> "Music play/toggle korechi."
            }
            DeviceActionResult(true, label)
        } catch (e: Exception) {
            DeviceActionResult(false, "Media control kora jay ni.")
        }
    }

    fun playSong(query: String, preferredApp: String = ""): DeviceActionResult {
        val cleanQuery = query.trim()
        val pref = preferredApp.trim().lowercase()
        val wantsYoutubeApp = pref == "youtube" || (pref.contains("youtube") && !pref.contains("music"))

        if (wantsYoutubeApp) {
            return openYouTubeSong(cleanQuery)
        }

        if (cleanQuery.isBlank()) {
            dispatchMediaControl("play")
            val musicPkg = listOf("com.spotify.music", "com.google.android.apps.youtube.music", "com.google.android.youtube")
                .firstOrNull { isPackageInstalled(it) }
            if (musicPkg != null && !audioManager.isMusicActive) {
                return launchPackage(musicPkg, "Music")
            }
            return DeviceActionResult(true, "Gaan play kore diyechi, Boss.")
        }

        val wantsYtMusic = pref.contains("yt music") || pref.contains("youtube music") || pref == "music"
        val mediaSearchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(SearchManager.QUERY, cleanQuery)
            if (pref.contains("spotify") && isPackageInstalled("com.spotify.music")) {
                setPackage("com.spotify.music")
            } else if (wantsYtMusic && isPackageInstalled("com.google.android.apps.youtube.music")) {
                setPackage("com.google.android.apps.youtube.music")
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (mediaSearchIntent.resolveActivity(packageManager) != null) {
            return runCatching {
                context.startActivity(mediaSearchIntent)
                DeviceActionResult(true, "'$cleanQuery' gaan play korchi, Boss.")
            }.getOrElse {
                openYouTubeSong(cleanQuery)
            }
        }
        return openYouTubeSong(cleanQuery)
    }

    private fun openYouTubeSong(query: String): DeviceActionResult {
        if (query.isBlank()) {
            return if (isPackageInstalled("com.google.android.youtube")) {
                launchPackage("com.google.android.youtube", "YouTube")
            } else {
                openWebsite("https://www.youtube.com")
            }
        }

        if (isPackageInstalled("com.google.android.youtube")) {
            val ytSearch = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube")
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (ytSearch.resolveActivity(packageManager) != null) {
                val started = runCatching {
                    context.startActivity(ytSearch)
                    true
                }.getOrDefault(false)
                if (started) {
                    return DeviceActionResult(true, "YouTube e '$query' gaan chalacchi, Boss.")
                }
            }
        }

        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                if (isPackageInstalled("com.google.android.youtube")) {
                    setPackage("com.google.android.youtube")
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
            DeviceActionResult(true, "YouTube e '$query' gaan khule diyechi, Boss.")
        } catch (e: Exception) {
            DeviceActionResult(false, "YouTube e gaan play kora jay ni.")
        }
    }

    fun openSettingsPanel(panel: String): DeviceActionResult {
        val key = panel.trim().lowercase()
        val intentsToTry = mutableListOf<Intent>()
        when (key) {
            "wifi" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    intentsToTry += Intent(Settings.Panel.ACTION_WIFI)
                    intentsToTry += Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                }
                intentsToTry += Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            "data", "mobile_data", "internet", "net" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    intentsToTry += Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                }
                intentsToTry += Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
                intentsToTry += Intent(Settings.ACTION_WIRELESS_SETTINGS)
            }
            "hotspot", "tether" -> {
                intentsToTry += Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings")
                intentsToTry += Intent(Settings.ACTION_WIRELESS_SETTINGS)
            }
            "bluetooth" -> intentsToTry += Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "nfc" -> intentsToTry += Intent(Settings.ACTION_NFC_SETTINGS)
            "airplane" -> intentsToTry += Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            "volume", "sound" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    intentsToTry += Intent(Settings.Panel.ACTION_VOLUME)
                }
                intentsToTry += Intent(Settings.ACTION_SOUND_SETTINGS)
            }
            "display", "brightness" -> intentsToTry += Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "battery" -> intentsToTry += Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
            "location", "gps" -> intentsToTry += Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "accessibility" -> intentsToTry += Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            else -> intentsToTry += Intent(Settings.ACTION_SETTINGS)
        }
        intentsToTry += Intent(Settings.ACTION_SETTINGS)

        for (candidate in intentsToTry) {
            val started = runCatching {
                candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(candidate)
                true
            }.getOrDefault(false)
            if (started) {
                val friendly = when (key) {
                    "wifi" -> "Wi-Fi control panel"
                    "data", "mobile_data", "internet", "net" -> "Mobile Data & Internet panel"
                    "hotspot", "tether" -> "Hotspot settings"
                    "bluetooth" -> "Bluetooth settings"
                    "location", "gps" -> "Location / GPS settings"
                    else -> "${key.replaceFirstChar { it.uppercase() }} settings"
                }
                return DeviceActionResult(true, "$friendly khule diyechi, Boss.")
            }
        }
        return DeviceActionResult(false, "Settings panel open kora jay ni.")
    }

    fun sendMessage(recipient: String, message: String, viaWhatsApp: Boolean = false): DeviceActionResult {
        val resolvedNumber = resolveContactPhone(recipient)
        return try {
            if (viaWhatsApp) {
                val hasWa = isPackageInstalled("com.whatsapp") || isPackageInstalled("com.whatsapp.w4b")
                if (hasWa && !resolvedNumber.isNullOrBlank()) {
                    val digits = resolvedNumber.filter { it.isDigit() || it == '+' }.let {
                        if (it.startsWith("01") && it.length == 11) "88$it" else it.removePrefix("+")
                    }
                    val encoded = URLEncoder.encode(message, "UTF-8")
                    val uri = Uri.parse("https://wa.me/$digits?text=$encoded")
                    val waIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(waIntent)
                    return DeviceActionResult(true, "$recipient er jonno WhatsApp message ready kore diyechi.")
                }
                if (hasWa) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        setPackage(if (isPackageInstalled("com.whatsapp")) "com.whatsapp" else "com.whatsapp.w4b")
                        putExtra(Intent.EXTRA_TEXT, message)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(shareIntent)
                    return DeviceActionResult(true, "WhatsApp e message pathanor jonno share screen khulechi.")
                }
            }

            val smsTarget = resolvedNumber ?: ""
            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$smsTarget")).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(smsIntent)
            val label = if (recipient.isNotBlank()) recipient else "contact"
            DeviceActionResult(true, "$label ke message pathanor jonno Messages open korechi.")
        } catch (e: Exception) {
            Log.e(TAG, "Send message error", e)
            DeviceActionResult(false, "Message app open korte problem hoyeche.")
        }
    }

    fun openDialer(recipientOrNumber: String): DeviceActionResult {
        return try {
            val number = resolveContactPhone(recipientOrNumber) ?: recipientOrNumber.filter { it.isDigit() || it == '+' }
            val uri = if (number.isNotBlank()) Uri.parse("tel:$number") else Uri.parse("tel:")
            val intent = Intent(Intent.ACTION_DIAL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, if (recipientOrNumber.isNotBlank()) "$recipientOrNumber er dialer open korechi." else "Phone dialer khulechi.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Dialer open kora jay ni.")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String, dayOffset: Int = 0): DeviceActionResult {
        val safeHour = hour.coerceIn(0, 23)
        val safeMin = minute.coerceIn(0, 59)
        val cleanLabel = label.trim().ifBlank { "HUMU Task" }

        return try {
            val targetCal = com.example.checkin.CheckInScheduler.nowInBangladesh().apply {
                if (dayOffset > 0) add(java.util.Calendar.DAY_OF_YEAR, dayOffset)
                set(java.util.Calendar.HOUR_OF_DAY, safeHour)
                set(java.util.Calendar.MINUTE, safeMin)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            com.example.checkin.CheckInScheduler.scheduleTaskReminder(
                context = context,
                taskLabel = cleanLabel,
                triggerAtMillis = targetCal.timeInMillis
            )

            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, safeHour)
                putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
                putExtra(AlarmClock.EXTRA_MESSAGE, cleanLabel)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)

            val dayWord = when (dayOffset) {
                0 -> "আজ"
                1 -> "কাল"
                2 -> "পরশু"
                else -> "$dayOffset দিন পর"
            }
            val periodBn = when (safeHour) {
                in 4..5 -> "ভোর"
                in 6..11 -> "সকাল"
                in 12..15 -> "দুপুর"
                in 16..17 -> "বিকেল"
                in 18..19 -> "সন্ধ্যা"
                else -> "রাত"
            }
            val displayHour = when {
                safeHour == 0 -> 12
                safeHour > 12 -> safeHour - 12
                else -> safeHour
            }
            val formatted = String.format(Locale.ENGLISH, "%d:%02d", displayHour, safeMin)
            DeviceActionResult(
                true,
                "$dayWord $periodBn $formatted-টার সময় '$cleanLabel'-এর অ্যালার্ম ও রিমাইন্ডার সেট করে দিচ্ছি, বস।"
            )
        } catch (e: Exception) {
            DeviceActionResult(false, "Alarm set kora jay ni.")
        }
    }

    fun setTimer(seconds: Int, label: String = "HUMU Timer"): DeviceActionResult {
        val safeSec = seconds.coerceIn(5, 86_400)
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, safeSec)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "HUMU Timer" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            val mins = safeSec / 60
            val rem = safeSec % 60
            val durLabel = if (mins > 0 && rem == 0) "$mins minute" else if (mins > 0) "$mins min $rem sec" else "$safeSec sec"
            DeviceActionResult(true, "$durLabel er timer start korar screen khulechi, Boss.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Timer set kora jay ni.")
        }
    }

    fun openMaps(query: String, navigate: Boolean = false): DeviceActionResult {
        val clean = query.trim()
        if (clean.isBlank()) return launchAppByPackageOrFallback("com.google.android.apps.maps", "Google Maps")

        val encoded = URLEncoder.encode(clean, "UTF-8")
        val hasMapsApp = isPackageInstalled("com.google.android.apps.maps")
        val candidates = if (navigate) {
            listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
                    if (hasMapsApp) setPackage("com.google.android.apps.maps")
                },
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$encoded"))
            )
        } else {
            listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                    if (hasMapsApp) setPackage("com.google.android.apps.maps")
                },
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded"))
            )
        }

        for (intent in candidates) {
            val started = runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) {
                return if (navigate) {
                    DeviceActionResult(true, "Google Maps e '$clean' er navigation connect kore diyechi, Boss.")
                } else {
                    DeviceActionResult(true, "Google Maps e '$clean' dekhaacchi, Boss.")
                }
            }
        }
        return DeviceActionResult(false, "Maps open kora jay ni.")
    }

    private fun launchAppByPackageOrFallback(pkg: String, name: String): DeviceActionResult {
        return if (isPackageInstalled(pkg)) launchPackage(pkg, name)
        else DeviceActionResult(false, "$name app khuje pai ni.")
    }

    fun sendEmail(recipient: String, subject: String, body: String): DeviceActionResult {
        return try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${recipient.trim()}")).apply {
                if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
                if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, "Email compose screen ready kore diyechi, Boss.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Email app open kora jay ni.")
        }
    }

    fun addCalendarEvent(title: String, location: String = ""): DeviceActionResult {
        return try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title.ifBlank { "HUMU Reminder" })
                if (location.isNotBlank()) putExtra(CalendarContract.Events.EVENT_LOCATION, location)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, "'${title.ifBlank { "Event" }}' calendar e add korar screen khulechi.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Calendar open kora jay ni.")
        }
    }

    fun copyToClipboard(text: String): DeviceActionResult {
        val clean = text.trim()
        if (clean.isEmpty()) return DeviceActionResult(false, "Copy korar moto kono text nei.")
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("HUMU AI", clean))
            DeviceActionResult(true, "'$clean' clipboard e copy kore rekhechi.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Clipboard e copy kora jay ni.")
        }
    }

    fun readClipboard(): DeviceActionResult {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (clipText.isNotBlank()) {
                DeviceActionResult(true, "Clipboard e lekha ache: $clipText")
            } else {
                DeviceActionResult(false, "Clipboard ekhon khali ache, Boss.")
            }
        } catch (e: Exception) {
            DeviceActionResult(false, "Clipboard pora jay ni.")
        }
    }

    fun getBatteryStatus(useBn: Boolean): DeviceActionResult {
        return try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val statusIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val pct = if (level in 0..100) level else {
                val raw = statusIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = statusIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                if (raw >= 0 && scale > 0) (raw * 100) / scale else -1
            }
            if (pct < 0) return DeviceActionResult(false, "Battery status jana jacche na.")
            val msg = if (useBn) {
                if (isCharging) "বস, ফোনে এখন $pct% চার্জ আছে এবং চার্জ হচ্ছে।"
                else "বস, ফোনে এখন $pct% চার্জ আছে।"
            } else {
                if (isCharging) "Battery is at $pct% and currently charging, Boss."
                else "Battery is currently at $pct%, Boss."
            }
            DeviceActionResult(true, msg)
        } catch (e: Exception) {
            DeviceActionResult(false, "Battery check kora jay ni.")
        }
    }

    fun getTimeDateStatus(useBn: Boolean): DeviceActionResult {
        val bdCal = com.example.checkin.CheckInScheduler.nowInBangladesh()
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.ENGLISH).apply {
            timeZone = com.example.checkin.CheckInScheduler.bdTimeZone
        }
        val dateFmt = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).apply {
            timeZone = com.example.checkin.CheckInScheduler.bdTimeZone
        }
        val timeStr = timeFmt.format(bdCal.time)
        val dateStr = dateFmt.format(bdCal.time)
        val hour = bdCal.get(java.util.Calendar.HOUR_OF_DAY)
        val careHintBn = when (hour) {
            in 4..6 -> "ফজরের নামাজের সময়—দিনটা ভালো কাটুক!"
            in 7..10 -> "সকালের নাস্তা করেছেন তো?"
            in 13..14 -> "যোহর ও দুপুরের খাবারের সময় হয়েছে।"
            in 17..18 -> "মাগরিবের নামাজের সময় হয়ে যাচ্ছে।"
            in 20..21 -> "এশার নামাজ আর রাতের খাবারের সময়!"
            in 22..23, in 0..3 -> "অনেক রাত হয়েছে, বিশ্রাম নেওয়া দরকার!"
            else -> "কাজের ফাঁকে একটু পানি খেয়ে নিন।"
        }
        val msg = if (useBn) {
            "বাংলাদেশে এখন সময় $timeStr এবং আজ $dateStr, বস। $careHintBn"
        } else {
            "It's $timeStr (Bangladesh time) on $dateStr, Boss."
        }
        return DeviceActionResult(true, msg)
    }

    fun openWebsite(rawUrl: String): DeviceActionResult {
        val clean = rawUrl.trim().removeSurrounding("\"").removeSurrounding("'")
        if (clean.isBlank()) return DeviceActionResult(false, "Website er nam bolun, Boss.")
        val normalizedUrl = if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            clean
        } else if (clean.contains(".") && !clean.contains(" ")) {
            "https://$clean"
        } else {
            return searchWeb(clean)
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalizedUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, "$normalizedUrl browser e khule diyechi, Boss.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Website ta open kora jay ni.")
        }
    }

    fun searchWeb(query: String): DeviceActionResult {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, "'$query' Google e search korchi.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Browser open kora jay ni.")
        }
    }

    fun performScreenCommand(command: String, argument: String = "", extra: String = ""): DeviceActionResult {
        val service = HumuAccessibilityBridge.serviceOrNull()
            ?: return DeviceActionResult(
                success = false,
                message = "Screen control er jonno Accessibility permission on korte hobe, Rakib Boss.",
                requiresAccessibility = true
            )

        return when (command.lowercase()) {
            "scroll_down" -> resultFrom(service.performScroll(ScrollDirection.DOWN), "Niche scroll korechi.")
            "scroll_up" -> resultFrom(service.performScroll(ScrollDirection.UP), "Upore scroll korechi.")
            "scroll_left" -> resultFrom(service.performScroll(ScrollDirection.LEFT), "Bame scroll korechi.")
            "scroll_right" -> resultFrom(service.performScroll(ScrollDirection.RIGHT), "Dane scroll korechi.")
            "back" -> resultFrom(service.goBack(), "Back e giyechi.")
            "home" -> resultFrom(service.goHome(), "Home screen e giyechi.")
            "recents" -> resultFrom(service.openRecents(), "Recent apps khulechi.")
            "notifications" -> resultFrom(service.openNotifications(), "Notification panel namiyechi.")
            "quick_settings" -> resultFrom(service.openQuickSettings(), "Quick settings open korechi.")
            "screenshot" -> resultFrom(service.takeScreenshotCompat(), "Screenshot niyechi.")
            "lock_screen" -> resultFrom(service.lockScreenCompat(), "Screen lock korechi.")
            "power_menu" -> resultFrom(service.openPowerDialog(), "Power menu open korechi.")
            "tap_text" -> {
                val ok = service.tapText(argument)
                if (ok) DeviceActionResult(true, "'$argument' e tap korechi.")
                else DeviceActionResult(false, "Screen e '$argument' button khuje pai ni.")
            }
            "type_text" -> {
                val autoSubmit = extra.equals("submit", ignoreCase = true) || extra.equals("send", ignoreCase = true)
                val ok = service.typeIntoFocusedOrEditable(argument, autoSubmit = autoSubmit)
                if (ok) DeviceActionResult(true, "'$argument' likhe diyechi.")
                else DeviceActionResult(false, "Konokichu likhar moto input box active nei.")
            }
            "read_screen" -> {
                val summary = service.readScreenSummary()
                if (summary.isNotBlank()) DeviceActionResult(true, "Screen e ja dekhchi: $summary")
                else DeviceActionResult(false, "Current screen theke kono text pawa jay ni.")
            }
            else -> DeviceActionResult(false, "Unknown screen command")
        }
    }

    private fun openCamera(): DeviceActionResult {
        return try {
            val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, "Camera open korechi.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Camera open kora jay ni.")
        }
    }

    private fun resolveContactPhone(query: String): String? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }) {
            return trimmed.filter { it.isDigit() || it == '+' }
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null

        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$trimmed%"),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(1)?.filter { it.isDigit() || it == '+' }
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun normalizeAppAlias(raw: String): String = when {
        raw == "fb" || raw.contains("ফেসবুক") -> "facebook"
        raw.contains("ইউটিউব") || raw == "yt" -> "youtube"
        raw.contains("হোয়াটসঅ্যাপ") || raw == "wa" -> "whatsapp"
        raw.contains("মেসেঞ্জার") -> "messenger"
        raw.contains("টেলিগ্রাম") -> "telegram"
        raw.contains("ইনস্টাগ্রাম") || raw == "ig" -> "instagram"
        raw.contains("টিকটক") -> "tiktok"
        raw.contains("স্পটিফাই") -> "spotify"
        raw.contains("বিকাশ") -> "bkash"
        raw.contains("নগদ") -> "nagad"
        raw.contains("রকেট") -> "rocket"
        raw.contains("পাঠাও") -> "pathao"
        raw.contains("ফুডপান্ডা") -> "foodpanda"
        raw.contains("ইমো") -> "imo"
        raw.contains("ক্রোম") -> "chrome"
        raw.contains("ম্যাপ") -> "maps"
        raw.contains("প্লে স্টোর") -> "play store"
        raw.contains("গ্যালারি") -> "photos"
        raw.contains("জিমেইল") -> "gmail"
        raw.contains("ক্যালকুলেটর") -> "calculator"
        else -> raw
    }

    private fun resultFrom(ok: Boolean, successMsg: String): DeviceActionResult =
        if (ok) DeviceActionResult(true, successMsg)
        else DeviceActionResult(false, "Action ta execute kora jay ni.")

    companion object {
        private const val TAG = "DeviceController"
    }
}
