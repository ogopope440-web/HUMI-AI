package com.example.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MonitoredNotification(
    val packageName: String,
    val title: String,
    val text: String,
    val timestampMs: Long
)

class HumuNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val item = sbn ?: return
        if (item.packageName == packageName) return
        val allowed = _allowedPackages.value
        if (allowed.isEmpty() || item.packageName !in allowed) return
        val extras = item.notification?.extras ?: return
        val title = extras.getCharSequence("android.title")?.toString()?.trim()?.take(80).orEmpty()
        val text = extras.getCharSequence("android.text")?.toString()?.trim()?.take(180).orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val entry = MonitoredNotification(
            packageName = item.packageName,
            title = title,
            text = text,
            timestampMs = item.postTime
        )
        _recentNotifications.value = (listOf(entry) + _recentNotifications.value).take(12)
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _allowedPackages = MutableStateFlow<Set<String>>(emptySet())

        private val _recentNotifications = MutableStateFlow<List<MonitoredNotification>>(emptyList())
        val recentNotifications: StateFlow<List<MonitoredNotification>> = _recentNotifications.asStateFlow()

        fun updateAllowlist(packages: Set<String>) {
            _allowedPackages.value = packages
            if (packages.isEmpty()) {
                _recentNotifications.value = emptyList()
            } else {
                _recentNotifications.value = _recentNotifications.value.filter { it.packageName in packages }
            }
        }

        fun clearRecentNotifications() {
            _recentNotifications.value = emptyList()
        }

        fun isEnabled(context: Context): Boolean {
            if (_isConnected.value) return true
            val expected = ComponentName(context, HumuNotificationListenerService::class.java)
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(flat)
            while (splitter.hasNext()) {
                val component = ComponentName.unflattenFromString(splitter.next())
                if (component == expected) return true
            }
            return false
        }

        fun openSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }
}
