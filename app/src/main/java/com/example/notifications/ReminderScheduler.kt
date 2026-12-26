package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.AppConfig

object ReminderScheduler {
    private const val REMINDER_REQUEST_CODE = 9001

    fun schedule(context: Context, intervalHours: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val safeHours = intervalHours.coerceIn(6, 72)
        val intervalMillis = safeHours * 60L * 60L * 1000L
        val triggerAtMillis = System.currentTimeMillis() + intervalMillis

        val pendingIntent = buildPendingIntent(context)
        alarmManager.cancel(pendingIntent)
        runCatching {
            alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                intervalMillis,
                pendingIntent
            )
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(buildPendingIntent(context))
    }

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, NotificationReceiver::class.java).apply {
            action = AppConfig.ACTION_REMINDER_TRIGGER
        }
        return PendingIntent.getBroadcast(
            context,
            REMINDER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
