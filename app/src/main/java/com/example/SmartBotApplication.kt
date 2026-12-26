package com.example

import android.app.Application
import com.example.data.AppPreferences
import com.example.data.local.SmartBotDatabase
import com.example.network.NetworkMonitor
import com.example.notifications.NotificationHelper
import com.example.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val preferences = AppPreferences(application)
    val database = SmartBotDatabase.getInstance(application)
    val notificationLogDao = database.notificationLogDao()
    val networkMonitor = NetworkMonitor(application)
}

class SmartBotApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        ensureWebViewCacheDirectories()
        NotificationHelper.createChannels(this)
        container = AppContainer(this)
        container.networkMonitor.start()

        appScope.launch {
            val settings = container.preferences.getSettings()
            if (settings.remindersEnabled) {
                ReminderScheduler.schedule(this@SmartBotApplication, settings.reminderIntervalHours)
            }
        }
    }

    private fun ensureWebViewCacheDirectories() {
        runCatching {
            val codeCacheBase = java.io.File(cacheDir, "WebView/Default/HTTP Cache/Code Cache")
            java.io.File(codeCacheBase, "js").mkdirs()
            java.io.File(codeCacheBase, "wasm").mkdirs()
        }
    }
}
