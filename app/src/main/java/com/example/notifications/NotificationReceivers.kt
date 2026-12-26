package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.AppConfig
import com.example.R
import com.example.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != AppConfig.ACTION_REMINDER_TRIGGER) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = AppPreferences(appContext).getSettings()
                if (settings.remindersEnabled) {
                    NotificationHelper.showAndLog(
                        context = appContext,
                        title = appContext.getString(R.string.reminder_notif_title),
                        body = appContext.getString(R.string.reminder_notif_body),
                        channelId = AppConfig.CHANNEL_UPDATES,
                        source = AppConfig.SOURCE_REMINDER,
                        targetUrl = AppConfig.APP_URL
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = AppPreferences(appContext).getSettings()
                if (settings.remindersEnabled) {
                    ReminderScheduler.schedule(appContext, settings.reminderIntervalHours)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
