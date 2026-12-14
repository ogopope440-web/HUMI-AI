package com.example.checkin

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class CheckInReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        CheckInScheduler.ensureChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val isTaskReminder = intent?.getBooleanExtra(CheckInScheduler.EXTRA_IS_TASK_REMINDER, false) == true
        val taskLabel = intent?.getStringExtra(CheckInScheduler.EXTRA_TASK_LABEL).orEmpty()

        val title = if (isTaskReminder) {
            "HUMU AI • রিমাইন্ডার"
        } else {
            "HUMU AI • রাকিব বসের খোঁজখবর"
        }

        val body = if (isTaskReminder) {
            "বস রাকিব, এখন আপনার '$taskLabel'-এর সময় হয়েছে!"
        } else {
            CheckInScheduler.buildBangladeshTimeCareMessage(bossFirstName = "রাকিব", useBn = true)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_VOICE, true)
        }
        val reqId = if (isTaskReminder) (System.currentTimeMillis() % 10000).toInt() + 4500 else 4402
        val pendingIntent = PendingIntent.getActivity(
            context,
            reqId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CheckInScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(if (isTaskReminder) reqId else 4403, notification)
    }
}
