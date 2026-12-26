package com.example

import android.net.Uri

object AppConfig {
    const val APP_URL = "https://official-smartbot-ai.lovable.app/"
    const val APP_HOST = "official-smartbot-ai.lovable.app"
    const val BRIDGE_NAME = "SmartBotAndroid"
    const val SNAPSHOT_FILE_NAME = "smartbot_offline_snapshot.mht"

    const val ACTION_OPEN_CONTROLS = "com.aistudio.smartbotai.ACTION_OPEN_CONTROLS"
    const val ACTION_RELOAD = "com.aistudio.smartbotai.ACTION_RELOAD"
    const val ACTION_REMINDER_TRIGGER = "com.aistudio.smartbotai.ACTION_REMINDER_TRIGGER"
    const val EXTRA_OPEN_CONTROLS = "extra_open_controls"

    const val CHANNEL_ALERTS = "smartbot_alerts"
    const val CHANNEL_UPDATES = "smartbot_updates"
    const val CHANNEL_STATUS = "smartbot_status"

    const val SOURCE_WEB_BRIDGE = "Web App"
    const val SOURCE_REMINDER = "Reminder"
    const val SOURCE_SYNC = "Offline Sync"
    const val SOURCE_TEST = "Test"

    private val internalAuthHostSuffixes = listOf(
        "lovable.app",
        "lovableproject.com",
        "lovable.dev",
        "supabase.co",
        "supabase.in",
        "firebaseapp.com",
        "web.app",
        "clerk.accounts.dev",
        "auth0.com"
    )

    fun isAllowedWebViewUrl(urlString: String?): Boolean {
        if (urlString.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(urlString) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme == "about" || scheme == "data" || scheme == "blob") return true
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase() ?: return false
        if (host == APP_HOST || host.endsWith(".$APP_HOST")) return true
        return internalAuthHostSuffixes.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }

    fun isTrustedBridgeOrigin(urlString: String?): Boolean {
        if (urlString.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(urlString) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == APP_HOST || host.endsWith(".$APP_HOST")
    }
}
