package com.example.checkin

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object CheckInScheduler {
    const val CHANNEL_ID = "humu_boss_checkin_channel"
    private const val REQUEST_CODE = 4401

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "HUMU Boss Check-ins",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Periodic caring check-ins from HUMU AI for Rakib Mahmud"
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun scheduleCheckIns(context: Context, enabled: Boolean) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, CheckInReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (!enabled) {
            alarmManager.cancel(pendingIntent)
            return
        }

        val intervalMs = AlarmManager.INTERVAL_HALF_DAY
        val firstTrigger = System.currentTimeMillis() + 4 * 60 * 60 * 1000L
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            firstTrigger,
            intervalMs,
            pendingIntent
        )
    }
}
