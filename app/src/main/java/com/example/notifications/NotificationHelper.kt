package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.AppConfig
import com.example.MainActivity
import com.example.R
import com.example.data.local.NotificationLogEntity
import com.example.data.local.SmartBotDatabase
import java.util.concurrent.atomic.AtomicInteger

object NotificationHelper {
    private val nextNotificationId = AtomicInteger(2000)

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val alertsChannel = NotificationChannel(
            AppConfig.CHANNEL_ALERTS,
            context.getString(R.string.channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_alerts_desc)
            enableVibration(true)
            setShowBadge(true)
        }

        val updatesChannel = NotificationChannel(
            AppConfig.CHANNEL_UPDATES,
            context.getString(R.string.channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_updates_desc)
            setShowBadge(true)
        }

        val statusChannel = NotificationChannel(
            AppConfig.CHANNEL_STATUS,
            context.getString(R.string.channel_status_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_status_desc)
            setShowBadge(false)
        }

        manager.createNotificationChannels(listOf(alertsChannel, updatesChannel, statusChannel))
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val systemEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!systemEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun openSystemNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    suspend fun showAndLog(
        context: Context,
        title: String,
        body: String,
        channelId: String = AppConfig.CHANNEL_ALERTS,
        source: String = AppConfig.SOURCE_WEB_BRIDGE,
        targetUrl: String? = AppConfig.APP_URL,
        forceShowWhenOffline: Boolean = true
    ): Boolean {
        val safeTitle = title.trim().ifEmpty { context.getString(R.string.app_name) }.take(120)
        val safeBody = body.trim().take(500)
        if (!forceShowWhenOffline && safeBody.isEmpty()) return false

        createChannels(context)

        val db = SmartBotDatabase.getInstance(context)
        db.notificationLogDao().insert(
            NotificationLogEntity(
                title = safeTitle,
                body = safeBody.ifEmpty { context.getString(R.string.app_name) },
                source = source,
                channelId = channelId,
                targetUrl = targetUrl
            )
        )
        db.notificationLogDao().trimOldEntries()

        if (!hasNotificationPermission(context)) {
            return false
        }

        val notificationId = nextNotificationId.incrementAndGet()
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!targetUrl.isNullOrBlank()) {
                data = Uri.parse(targetUrl)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = when (channelId) {
            AppConfig.CHANNEL_ALERTS -> NotificationCompat.PRIORITY_HIGH
            AppConfig.CHANNEL_STATUS -> NotificationCompat.PRIORITY_LOW
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_smartbot)
            .setColor(ContextCompat.getColor(context, R.color.smartbot_cyan))
            .setContentTitle(safeTitle)
            .setContentText(safeBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        }.getOrDefault(false)
    }
}
