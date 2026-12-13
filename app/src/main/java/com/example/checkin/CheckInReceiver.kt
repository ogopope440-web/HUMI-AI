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

        val prompts = listOf(
            "কেমন আছেন রাকিব বস? আজকে সময়মতো খাওয়া-দাওয়া করেছেন তো?",
            "হ্যালো বস! কাজের ফাঁকে একটু পানি খেয়ে নিন। আমি হুমু সাথেই আছি।",
            "রাকিব বস, সব ঠিকঠাক চলছে তো? কিছু দরকার হলে আমাকে বলুন!"
        )
        val body = prompts[(System.currentTimeMillis() % prompts.size).toInt()]

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_START_VOICE, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            4402,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CheckInScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("HUMU AI • রাকিব বসের খোঁজখবর")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(4403, notification)
    }
}
