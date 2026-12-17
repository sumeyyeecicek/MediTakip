package com.example.meditakip.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Calendar
import java.util.Locale

object DoseAlarmScheduler {
    const val CHANNEL_ID = "dose_alarm_channel"
    const val EXTRA_PROFILE_NAME = "extra_profile_name"
    const val EXTRA_MED_NAME = "extra_med_name"
    const val EXTRA_DOSE = "extra_dose"
    const val EXTRA_TIME = "extra_time"
    const val EXTRA_ALARM_ID = "extra_alarm_id"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "İlaç Hatırlatma Alarmları",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Profil bazlı doz hatırlatma bildirimleri"
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun scheduleDailyAlarm(
        context: Context,
        alarmId: Int,
        profileName: String,
        medName: String,
        dose: String,
        hourOfDay: Int,
        minute: Int
    ) {
        if (hourOfDay !in 0..23 || minute !in 0..59) return

        ensureChannel(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val formattedTime = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minute)

        val intent = Intent(context, DoseAlarmReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_PROFILE_NAME, profileName)
            putExtra(EXTRA_MED_NAME, medName)
            putExtra(EXTRA_DOSE, dose)
            putExtra(EXTRA_TIME, formattedTime)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarmId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pendingIntent)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pendingIntent)
            }
        }
    }

    fun cancelDailyAlarm(context: Context, alarmId: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, DoseAlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarmId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            am.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}

class DoseAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DoseAlarmScheduler.ensureChannel(context)
        val alarmId = intent.getIntExtra(DoseAlarmScheduler.EXTRA_ALARM_ID, 1001)
        val profile = intent.getStringExtra(DoseAlarmScheduler.EXTRA_PROFILE_NAME).orEmpty()
        val med = intent.getStringExtra(DoseAlarmScheduler.EXTRA_MED_NAME).orEmpty()
        val dose = intent.getStringExtra(DoseAlarmScheduler.EXTRA_DOSE).orEmpty()
        val time = intent.getStringExtra(DoseAlarmScheduler.EXTRA_TIME).orEmpty()

        val hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED

        if (hasNotificationPermission) {
            val medLabel = med.ifBlank { "İlaç" }
            val title = when {
                profile.isNotBlank() && time.isNotBlank() -> "$profile: $medLabel ($time)"
                time.isNotBlank() -> "$medLabel ($time)"
                else -> medLabel
            }
            val text = if (dose.isNotBlank()) {
                "Doz: $dose — İlaç saati geldi."
            } else {
                "İlaç saati geldi."
            }

            val notif = NotificationCompat.Builder(context, DoseAlarmScheduler.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()

            runCatching {
                NotificationManagerCompat.from(context).notify(alarmId, notif)
            }
        }

        val parts = time.replace(".", ":").split(":")
        val h = parts.getOrNull(0)?.trim()?.toIntOrNull()
        val m = parts.getOrNull(1)?.trim()?.toIntOrNull()
        if (h != null && m != null) {
            DoseAlarmScheduler.scheduleDailyAlarm(context, alarmId, profile, med, dose, h, m)
        }
    }
}
