package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.accessibility.HumuAccessibilityBridge
import com.example.data.db.CommandLogEntity
import com.example.data.prefs.HumuSettings
import com.example.data.prefs.LanguageMode
import com.example.device.DeviceController
import com.example.device.InstalledAppInfo

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlCenterScreen(
    settings: HumuSettings,
    isAccessibilityConnected: Boolean,
    isTorchOn: Boolean,
    installedApps: List<InstalledAppInfo>,
    commandLogs: List<CommandLogEntity>,
    deviceController: DeviceController,
    onQuickControl: (String, String, String) -> Unit,
    onRefreshApps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val useBn = settings.languageMode != LanguageMode.ENGLISH
    var appQuery by remember { mutableStateOf("") }

    val filteredApps = remember(installedApps, appQuery) {
        val q = appQuery.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = if (useBn) "অ্যাপ ও সিস্টেম কন্ট্রোল" else "Apps & Full System Control",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // Accessibility Card
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isAccessibilityConnected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
                        }
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AccessibilityNew, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isAccessibilityConnected) {
                                        if (useBn) "অ্যাক্সেসিবিলিটি সার্ভিস চালু আছে" else "Accessibility Control Active"
                                    } else {
                                        if (useBn) "অ্যাক্সেসিবিলিটি সার্ভিস বন্ধ আছে" else "Accessibility Service Inactive"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = if (useBn) {
                                    "স্ক্রল, ব্যাক, হোম, ট্যাপ এবং স্ক্রিন পড়ার জন্য চালু রাখুন।"
                                } else {
                                    "Required for gestures, scrolling, tapping, and reading screens."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = { HumuAccessibilityBridge.openAccessibilitySettings(context) },
                            modifier = Modifier.testTag("control_accessibility_btn")
                        ) {
                            Text(if (isAccessibilityConnected) "Settings" else "Enable")
                        }
                    }
                }
            }

            // Screen & Hardware Grid
            item {
                OutlinedCard(shape = MaterialTheme.shapes.medium) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (useBn) "স্ক্রিন ও হার্ডওয়্যার কন্ট্রোল" else "Screen & Hardware Controls",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ControlPill(Icons.Rounded.ArrowDownward, "Scroll Down") { onQuickControl("scroll_down", "", "") }
                            ControlPill(Icons.Rounded.ArrowUpward, "Scroll Up") { onQuickControl("scroll_up", "", "") }
                            ControlPill(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { onQuickControl("back", "", "") }
                            ControlPill(Icons.Rounded.Home, "Home") { onQuickControl("home", "", "") }
                            ControlPill(Icons.Rounded.ViewCarousel, "Recents") { onQuickControl("recents", "", "") }
                            ControlPill(Icons.Rounded.Notifications, "Notifs") { onQuickControl("notifications", "", "") }
                            ControlPill(Icons.Rounded.Screenshot, "Screenshot") { onQuickControl("screenshot", "", "") }
                            ControlPill(Icons.Rounded.Visibility, "Read Screen") { onQuickControl("read_screen", "", "") }
                            ControlPill(Icons.Rounded.Lock, "Lock") { onQuickControl("lock_screen", "", "") }
                            ControlPill(
                                if (isTorchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                if (isTorchOn) "Torch ON" else "Torch OFF"
                            ) { onQuickControl(if (isTorchOn) "torch_off" else "torch_on", "", "") }
                            ControlPill(Icons.AutoMirrored.Rounded.VolumeUp, "Vol +") { onQuickControl("volume_up", "", "") }
                            ControlPill(Icons.AutoMirrored.Rounded.VolumeDown, "Vol -") { onQuickControl("volume_down", "", "") }
                            ControlPill(Icons.AutoMirrored.Rounded.VolumeOff, "Mute") { onQuickControl("volume_mute", "", "") }
                            ControlPill(Icons.Rounded.Wifi, "Wi-Fi") { onQuickControl("settings_panel", "wifi", "") }
                            ControlPill(Icons.Rounded.Bluetooth, "Bluetooth") { onQuickControl("settings_panel", "bluetooth", "") }
                        }
                    }
                }
            }

            // Recent Command Logs
            if (commandLogs.isNotEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (useBn) "সাম্প্রতিক অ্যাকশন" else "Recent Executed Actions",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            commandLogs.take(3).forEach { log ->
                                Text(
                                    text = "• ${log.summary}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Installed Apps Manager Header + Search
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (useBn) "ইনস্টল করা অ্যাপস (${filteredApps.size})" else "Installed Apps (${filteredApps.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(onClick = onRefreshApps) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Installed Apps")
                        }
                    }

                    OutlinedTextField(
                        value = appQuery,
                        onValueChange = { appQuery = it },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        placeholder = { Text(if (useBn) "অ্যাপ খুঁজুন..." else "Search installed apps...") },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apps_search_field")
                    )
                }
            }

            items(filteredApps.take(60), key = { it.packageName }) { app ->
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.appName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row {
                            IconButton(onClick = { deviceController.launchPackage(app.packageName, app.appName) }) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Launch ${app.appName}", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { deviceController.openAppInfo(app.packageName) }) {
                                Icon(Icons.Rounded.Info, contentDescription = "App Info ${app.appName}")
                            }
                            if (!app.isSystemApp) {
                                IconButton(onClick = { deviceController.requestUninstallApp(app.packageName, app.appName) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Uninstall ${app.appName}", tint = MaterialTheme.colorScheme.tertiary)
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ControlPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier.height(48.dp)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}
