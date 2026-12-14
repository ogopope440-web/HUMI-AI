package com.example.checkin

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object CheckInScheduler {
    const val CHANNEL_ID = "humu_boss_checkin_channel"
    const val EXTRA_TASK_LABEL = "extra_task_label"
    const val EXTRA_IS_TASK_REMINDER = "extra_is_task_reminder"
    private const val CHECKIN_REQUEST_CODE = 4401

    val bdTimeZone: TimeZone = TimeZone.getTimeZone("Asia/Dhaka")

    fun nowInBangladesh(): Calendar = Calendar.getInstance(bdTimeZone)

    fun formatBangladeshContext(cal: Calendar = nowInBangladesh()): String {
        val dateFmt = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).apply {
            timeZone = bdTimeZone
        }
        val timeFmt = SimpleDateFormat("hh:mm a (HH:mm)", Locale.ENGLISH).apply {
            timeZone = bdTimeZone
        }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val periodLabel = when (hour) {
            in 4..5 -> "Fajr / Dawn (ভোর)"
            in 6..11 -> "Morning (সকাল)"
            in 12..14 -> "Noon / Dhuhr (দুপুর)"
            in 15..16 -> "Afternoon / Asr (বিকেল)"
            in 17..18 -> "Evening / Maghrib (সন্ধ্যা)"
            in 19..21 -> "Night / Isha & Dinner (রাত)"
            else -> "Late Night / Sleep time (গভীর রাত)"
        }
        return "${dateFmt.format(cal.time)}, ${timeFmt.format(cal.time)} [Bangladesh Time • $periodLabel]"
    }

    fun buildBangladeshTimeCareMessage(
        bossFirstName: String = "রাকিব",
        cal: Calendar = nowInBangladesh(),
        useBn: Boolean = true
    ): String {
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        if (!useBn) {
            return when (hour) {
                in 4..6 -> "Good morning $bossFirstName Boss! Dawn is here—have you prayed Fajr and had water?"
                in 7..10 -> "Good morning $bossFirstName Boss! Have you had breakfast and checked your main tasks today?"
                in 11..12 -> "$bossFirstName Boss, remember to stay hydrated. Dhuhr and lunch are coming up soon!"
                in 13..14 -> "$bossFirstName Boss, it's afternoon—have you prayed Dhuhr and had lunch on time?"
                in 15..16 -> "Afternoon check-in, $bossFirstName Boss! Don't miss Asr prayer and take a short breather."
                in 17..19 -> "Good evening $bossFirstName Boss! Have you prayed Maghrib and wrapped up your important tasks?"
                in 20..21 -> "$bossFirstName Boss, it's evening—time for Isha prayer and a warm dinner!"
                else -> "It's late night in Bangladesh, $bossFirstName Boss. Wrap up and get some good sleep soon!"
            }
        }
        return when (hour) {
            in 4..6 -> "শুভ সকাল $bossFirstName বস! ভোর হয়ে গেছে—ফজরের নামাজটা পড়ে একটু পানি খেয়ে নিন। দিনটা সুন্দর কাটুক!"
            in 7..10 -> "শুভ সকাল $bossFirstName বস! সকালের নাস্তা করেছেন তো? আজকের গুরুত্বপূর্ণ কাজগুলো মনে করে গুছিয়ে নিন!"
            in 11..12 -> "$bossFirstName বস, কাজের ফাঁকে একটু পানি খেয়ে নিন। আর কিছুক্ষণ পর যোহরের নামাজ ও দুপুরের খাবারের সময় হবে।"
            in 13..14 -> "$bossFirstName বস, দুপুর হয়ে গেছে—যোহরের নামাজ পড়ে সময়মতো দুপুরের খাবার খেয়ে নিন!"
            in 15..16 -> "বস, বিকেল গড়িয়ে যাচ্ছে—আসরের নামাজ পড়ে একটু চা বা বিশ্রাম নিয়ে নিন।"
            in 17..19 -> "শুভ সন্ধ্যা $bossFirstName বস! মাগরিবের নামাজ পড়েছেন তো? সন্ধ্যার জরুরি কাজগুলো একবার দেখে নিন।"
            in 20..21 -> "$bossFirstName বস, রাত হয়ে গেছে—এশার নামাজ আর রাতের খাবার খেয়ে নিয়েছেন তো?"
            in 22..23 -> "অনেক রাত হয়েছে $bossFirstName বস! জরুরি কাজ শেষ করে এবার ঘুমিয়ে পড়ুন, নিজের খেয়াল রাখবেন।"
            else -> "$bossFirstName বস, বাংলাদেশে এখন গভীর রাত! আর জেগে না থেকে তাড়াতাড়ি ঘুমিয়ে পড়ুন, শুভ রাত্রি।"
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "HUMU Boss Check-ins & Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Bangladesh-time care check-ins (meals, prayer, sleep) and scheduled task reminders from HUMU AI"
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
            CHECKIN_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (!enabled) {
            alarmManager.cancel(pendingIntent)
            return
        }

        val intervalMs = 3 * 60 * 60 * 1000L // Every 3 hours aligned to daily Bangladesh routine
        val firstTrigger = System.currentTimeMillis() + 90 * 60 * 1000L
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            firstTrigger,
            intervalMs,
            pendingIntent
        )
    }

    fun scheduleTaskReminder(context: Context, taskLabel: String, triggerAtMillis: Long) {
        if (triggerAtMillis <= System.currentTimeMillis()) return
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val reqCode = ((triggerAtMillis / 1000L) % 50_000L).toInt() + 5000
        val intent = Intent(context, CheckInReceiver::class.java).apply {
            putExtra(EXTRA_IS_TASK_REMINDER, true)
            putExtra(EXTRA_TASK_LABEL, taskLabel.ifBlank { "গুরুত্বপূর্ণ কাজ" })
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }
}
