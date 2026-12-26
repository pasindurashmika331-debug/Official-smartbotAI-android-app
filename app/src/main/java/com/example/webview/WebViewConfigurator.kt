package com.example.webview

import android.content.Context
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.ServiceWorkerController
import android.webkit.WebSettings
import android.webkit.WebView
import java.io.File

object WebViewConfigurator {
    fun ensureCacheDirs(context: Context) {
        runCatching {
            val codeCache = File(context.cacheDir, "WebView/Default/HTTP Cache/Code Cache")
            File(codeCache, "js").mkdirs()
            File(codeCache, "wasm").mkdirs()
        }
    }

    fun configure(webView: WebView, isOnline: Boolean) {
        ensureCacheDirs(webView.context)
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowContentAccess = true
        settings.allowFileAccess = true
        settings.allowFileAccessFromFileURLs = false
        settings.allowUniversalAccessFromFileURLs = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.textZoom = 100
        settings.cacheMode = if (isOnline) {
            WebSettings.LOAD_DEFAULT
        } else {
            WebSettings.LOAD_CACHE_ELSE_NETWORK
        }

        // Keep standard mobile Chromium UA while removing WebView marker for better OAuth/site compatibility.
        val defaultUa = WebSettings.getDefaultUserAgent(webView.context)
        if (!defaultUa.isNullOrBlank()) {
            settings.userAgentString = defaultUa.replace("; wv", "")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.safeBrowsingEnabled = true
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        runCatching {
            val swController = ServiceWorkerController.getInstance()
            swController.serviceWorkerWebSettings.apply {
                allowContentAccess = true
                allowFileAccess = false
                cacheMode = if (isOnline) {
                    WebSettings.LOAD_DEFAULT
                } else {
                    WebSettings.LOAD_CACHE_ELSE_NETWORK
                }
            }
        }
    }

    fun updateCacheMode(webView: WebView, isOnline: Boolean) {
        val mode = if (isOnline) {
            WebSettings.LOAD_DEFAULT
        } else {
            WebSettings.LOAD_CACHE_ELSE_NETWORK
        }
        webView.settings.cacheMode = mode
        runCatching {
            ServiceWorkerController.getInstance().serviceWorkerWebSettings.cacheMode = mode
        }
    }

    fun calculateCacheSizeBytes(context: Context): Long {
        val dirs = listOfNotNull(
            context.cacheDir,
            File(context.filesDir, "smartbot_offline_snapshot.mht").takeIf { it.exists() },
            File(context.dataDir, "app_webview").takeIf { it.exists() }
        )
        return dirs.sumOf { fileOrDirSize(it) }
    }

    private fun fileOrDirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { fileOrDirSize(it) } ?: 0L
    }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun isLocalSnapshotUri(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return runCatching { Uri.parse(url).scheme == "file" }.getOrDefault(false)
    }
}
