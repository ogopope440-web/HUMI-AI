package com.example.device

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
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
            val targetId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return DeviceActionResult(false, "Camera flash available na.")

            val nextState = turnOn ?: !_isTorchOn.value
            manager.setTorchMode(targetId, nextState)
            _isTorchOn.value = nextState
            DeviceActionResult(
                true,
                if (nextState) "Flashlight on kore diyechi." else "Flashlight off kore diyechi."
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
        if (cleanQuery.isBlank()) {
            // Try toggling media or launching Spotify/YT Music
            dispatchMediaControl("play")
            val musicPkg = listOf("com.spotify.music", "com.google.android.apps.youtube.music", "com.google.android.youtube")
                .firstOrNull { isPackageInstalled(it) }
            if (musicPkg != null && !audioManager.isMusicActive) {
                return launchPackage(musicPkg, "Music")
            }
            return DeviceActionResult(true, "Gaan play kore diyechi, Boss.")
        }

        // Try direct Android Media Play From Search (works with Spotify, YT Music, etc.)
        val mediaSearchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(SearchManager.QUERY, cleanQuery)
            if (preferredApp.contains("spotify", ignoreCase = true) && isPackageInstalled("com.spotify.music")) {
                setPackage("com.spotify.music")
            } else if (preferredApp.contains("music", ignoreCase = true) && isPackageInstalled("com.google.android.apps.youtube.music")) {
                setPackage("com.google.android.apps.youtube.music")
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val canHandleMedia = mediaSearchIntent.resolveActivity(packageManager) != null
        if (canHandleMedia) {
            return runCatching {
                context.startActivity(mediaSearchIntent)
                DeviceActionResult(true, "'$cleanQuery' gaan play korchi, Boss.")
            }.getOrElse {
                openYoutubeSongSearch(cleanQuery)
            }
        }
        return openYoutubeSongSearch(cleanQuery)
    }

    private fun openYoutubeSongSearch(query: String): DeviceActionResult {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, "YouTube e '$query' gaan khule diyechi, Boss.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Gaan play kora jay ni.")
        }
    }

    fun openSettingsPanel(panel: String): DeviceActionResult {
        return try {
            val intent = when (panel.lowercase()) {
                "wifi", "internet" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                    } else {
                        Intent(Settings.ACTION_WIFI_SETTINGS)
                    }
                }
                "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                "volume", "sound" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_VOLUME)
                    } else {
                        Intent(Settings.ACTION_SOUND_SETTINGS)
                    }
                }
                "display", "brightness" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
                "battery" -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
                "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                else -> Intent(Settings.ACTION_SETTINGS)
            }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

            context.startActivity(intent)
            DeviceActionResult(true, "${panel.replaceFirstChar { it.uppercase() }} settings khule diyechi.")
        } catch (e: Exception) {
            DeviceActionResult(false, "Settings panel open kora jay ni.")
        }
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

    fun setAlarm(hour: Int, minute: Int, label: String): DeviceActionResult {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            DeviceActionResult(true, String.format("%02d:%02d er alarm set korar screen open korechi.", hour, minute))
        } catch (e: Exception) {
            DeviceActionResult(false, "Alarm set kora jay ni.")
        }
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
