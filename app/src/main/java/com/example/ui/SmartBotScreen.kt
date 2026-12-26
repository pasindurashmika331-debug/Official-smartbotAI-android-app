package com.example.ui

import android.Manifest
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Environment
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.AppConfig
import com.example.R
import com.example.SmartBotApplication
import com.example.notifications.NotificationHelper
import com.example.ui.components.DraggableControlsHandle
import com.example.ui.components.LaunchSplashOverlay
import com.example.ui.components.NativeJsDialog
import com.example.ui.components.NotificationPermissionDialog
import com.example.ui.components.OfflineScreen
import com.example.ui.components.OfflineStatusPill
import com.example.ui.components.SmartBotControlsSheet
import com.example.ui.components.SslErrorDialog
import com.example.webview.SmartBotWebBridge
import com.example.webview.WebViewConfigurator

@Composable
fun SmartBotScreen(
    viewModel: SmartBotViewModel,
    reloadSignal: Int
) {
    val context = LocalContext.current
    val app = context.applicationContext as SmartBotApplication
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val notificationLogs by viewModel.notificationLogs.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val bgColorArgb = MaterialTheme.colorScheme.background.toArgb()

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var popupWebView by remember { mutableStateOf<WebView?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }

    // Zero-permission SAF document/media picker for AI chat file/image uploads.
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(
            if (uris.isNullOrEmpty()) null else uris.toTypedArray()
        )
        pendingFileCallback = null
    }

    // Runtime notification permission launcher (Android 13+).
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionResult(granted)
        if (!granted) {
            viewModel.showSnackbar(context.getString(R.string.notif_status_disabled))
        }
    }

    // Runtime microphone permission launcher (only triggered if the web app requests voice input).
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val request = pendingPermissionRequest
        pendingPermissionRequest = null
        if (request != null) {
            if (granted) {
                request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
            } else {
                request.deny()
            }
        }
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val enabled = NotificationHelper.hasNotificationPermission(context)
            if (!enabled) {
                NotificationHelper.openSystemNotificationSettings(context)
            }
            viewModel.onPermissionResult(enabled)
        }
    }

    fun loadHomeUrl() {
        val wv = webViewRef ?: return
        viewModel.clearSslError()
        WebViewConfigurator.updateCacheMode(wv, isOnline)
        wv.loadUrl(AppConfig.APP_URL)
    }

    fun openExternalUri(uri: Uri) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    // Keep WebView cache mode synced and auto-reload when recovering from offline fallback.
    LaunchedEffect(isOnline) {
        webViewRef?.let { wv ->
            WebViewConfigurator.updateCacheMode(wv, isOnline)
            if (isOnline && uiState.showOfflineFallback) {
                wv.loadUrl(AppConfig.APP_URL)
            }
        }
    }

    // Respond to launcher shortcut reload signal.
    LaunchedEffect(reloadSignal) {
        if (reloadSignal > 0) {
            webViewRef?.reload()
        }
    }

    // Display transient snackbar messages.
    LaunchedEffect(uiState.statusSnackbar) {
        val message = uiState.statusSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearSnackbar()
    }

    // Sync lifecycle events (pause/resume WebView, flush cookies, refresh notification permission).
    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    webViewRef?.onResume()
                    viewModel.refreshPermissionState()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    runCatching { CookieManager.getInstance().flush() }
                    webViewRef?.onPause()
                }
                Lifecycle.Event.ON_STOP -> {
                    runCatching { CookieManager.getInstance().flush() }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Handle Android back button/gesture cleanly across popup, sheet, and WebView history.
    BackHandler(
        enabled = popupWebView != null || uiState.showControlsSheet || (webViewRef?.canGoBack() == true)
    ) {
        when {
            popupWebView != null -> {
                popupWebView?.destroy()
                popupWebView = null
            }
            uiState.showControlsSheet -> {
                viewModel.setControlsSheetVisible(false)
            }
            webViewRef?.canGoBack() == true -> {
                webViewRef?.goBack()
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Unchanged full-fidelity WebView displaying https://official-smartbot-ai.lovable.app/
            key(webViewGeneration) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setBackgroundColor(bgColorArgb)
                            WebViewConfigurator.configure(this, app.container.networkMonitor.isOnline.value)

                            val bridge = SmartBotWebBridge(
                                context = ctx.applicationContext,
                                networkMonitor = app.container.networkMonitor,
                                scope = scope,
                                getCurrentUrl = { this.url },
                                isWebAlertsEnabled = { viewModel.settings.value.webAlertsEnabled }
                            )
                        addJavascriptInterface(bridge, AppConfig.BRIDGE_NAME)

                        setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                            runCatching {
                                if (url.startsWith("http://") || url.startsWith("https://")) {
                                    val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                                    val request = DownloadManager.Request(Uri.parse(url)).apply {
                                        setMimeType(mimetype)
                                        addRequestHeader("User-Agent", userAgent)
                                        CookieManager.getInstance().getCookie(url)?.let { cookie ->
                                            addRequestHeader("Cookie", cookie)
                                        }
                                        setNotificationVisibility(
                                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                                        )
                                        setDestinationInExternalPublicDir(
                                            Environment.DIRECTORY_DOWNLOADS,
                                            fileName
                                        )
                                    }
                                    val dm = ctx.getSystemService(DownloadManager::class.java)
                                    dm?.enqueue(request)
                                    viewModel.showSnackbar(ctx.getString(R.string.download_started))
                                } else {
                                    openExternalUri(Uri.parse(url))
                                }
                            }.onFailure {
                                viewModel.showSnackbar(ctx.getString(R.string.download_failed))
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val uri = request?.url ?: return false
                                val urlString = uri.toString()
                                val scheme = uri.scheme?.lowercase() ?: return false

                                if (scheme in listOf("tel", "mailto", "sms", "whatsapp", "tg", "market", "intent")) {
                                    openExternalUri(uri)
                                    return true
                                }

                                if (WebViewConfigurator.isLocalSnapshotUri(urlString)) {
                                    return false
                                }

                                if (AppConfig.isAllowedWebViewUrl(urlString)) {
                                    return false
                                }

                                openExternalUri(uri)
                                return true
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                if (AppConfig.isTrustedBridgeOrigin(url)) {
                                    view?.evaluateJavascript(SmartBotWebBridge.NOTIFICATION_POLYFILL_JS, null)
                                }
                                viewModel.onPageStarted(
                                    url = url,
                                    canGoBack = view?.canGoBack() == true,
                                    canGoForward = view?.canGoForward() == true
                                )
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (AppConfig.isTrustedBridgeOrigin(url)) {
                                    view?.evaluateJavascript(SmartBotWebBridge.NOTIFICATION_POLYFILL_JS, null)
                                }
                                runCatching { CookieManager.getInstance().flush() }
                                viewModel.onPageFinished(
                                    url = url,
                                    title = view?.title,
                                    canGoBack = view?.canGoBack() == true,
                                    canGoForward = view?.canGoForward() == true
                                )
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                super.onReceivedError(view, request, error)
                                if (request?.isForMainFrame != true) return
                                val description = error?.description?.toString().orEmpty()
                                if (description.contains("ERR_ABORTED", ignoreCase = true)) return
                                viewModel.onMainFrameError(hasLoadedContent = uiState.isPageLoadedOnce)
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: WebResourceResponse?
                            ) {
                                super.onReceivedHttpError(view, request, errorResponse)
                                if (request?.isForMainFrame != true) return
                                val status = errorResponse?.statusCode ?: return
                                if (status >= 500) {
                                    viewModel.onMainFrameError(hasLoadedContent = uiState.isPageLoadedOnce)
                                }
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?
                            ) {
                                // Never bypass SSL errors.
                                handler?.cancel()
                                viewModel.onSslError(ctx.getString(R.string.ssl_error_body))
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                popupWebView?.destroy()
                                popupWebView = null
                                webViewRef?.destroy()
                                webViewRef = null
                                webViewGeneration += 1
                                return true
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                super.onProgressChanged(view, newProgress)
                                viewModel.onProgressChanged(newProgress)
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                pendingFileCallback?.onReceiveValue(null)
                                pendingFileCallback = filePathCallback
                                val acceptTypes = fileChooserParams?.acceptTypes
                                    ?.filter { it.isNotBlank() }
                                    ?.ifEmpty { listOf("*/*") }
                                    ?: listOf("*/*")
                                runCatching {
                                    fileChooserLauncher.launch(acceptTypes.toTypedArray())
                                }.onFailure {
                                    pendingFileCallback?.onReceiveValue(null)
                                    pendingFileCallback = null
                                }
                                return true
                            }

                            override fun onPermissionRequest(request: PermissionRequest?) {
                                if (request == null) return
                                val wantsAudio = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                                if (!wantsAudio) {
                                    request.deny()
                                    return
                                }
                                val granted = ContextCompat.checkSelfPermission(
                                    ctx,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                                } else {
                                    pendingPermissionRequest = request
                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }

                            override fun onJsAlert(
                                view: WebView?,
                                url: String?,
                                message: String?,
                                result: JsResult?
                            ): Boolean {
                                viewModel.showJsDialog(
                                    JsDialogRequest(
                                        type = JsDialogRequest.Type.ALERT,
                                        message = message.orEmpty(),
                                        onConfirm = { result?.confirm() },
                                        onCancel = { result?.cancel() }
                                    )
                                )
                                return true
                            }

                            override fun onJsConfirm(
                                view: WebView?,
                                url: String?,
                                message: String?,
                                result: JsResult?
                            ): Boolean {
                                viewModel.showJsDialog(
                                    JsDialogRequest(
                                        type = JsDialogRequest.Type.CONFIRM,
                                        message = message.orEmpty(),
                                        onConfirm = { result?.confirm() },
                                        onCancel = { result?.cancel() }
                                    )
                                )
                                return true
                            }

                            override fun onJsPrompt(
                                view: WebView?,
                                url: String?,
                                message: String?,
                                defaultValue: String?,
                                result: JsPromptResult?
                            ): Boolean {
                                viewModel.showJsDialog(
                                    JsDialogRequest(
                                        type = JsDialogRequest.Type.PROMPT,
                                        message = message.orEmpty(),
                                        defaultPromptValue = defaultValue.orEmpty(),
                                        onConfirm = { value -> result?.confirm(value ?: "") },
                                        onCancel = { result?.cancel() }
                                    )
                                )
                                return true
                            }

                            override fun onCreateWindow(
                                view: WebView?,
                                isDialog: Boolean,
                                isUserGesture: Boolean,
                                resultMsg: Message?
                            ): Boolean {
                                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                val child = WebView(ctx).apply {
                                    WebViewConfigurator.configure(this, isOnline)
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            childView: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val uri = request?.url ?: return false
                                            return if (AppConfig.isAllowedWebViewUrl(uri.toString())) {
                                                false
                                            } else {
                                                openExternalUri(uri)
                                                popupWebView?.destroy()
                                                popupWebView = null
                                                true
                                            }
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onCloseWindow(window: WebView?) {
                                            popupWebView?.destroy()
                                            popupWebView = null
                                        }
                                    }
                                }
                                popupWebView = child
                                transport.webView = child
                                resultMsg.sendToTarget()
                                return true
                            }

                            override fun onCloseWindow(window: WebView?) {
                                popupWebView?.destroy()
                                popupWebView = null
                            }
                        }

                        webViewRef = this
                        loadUrl(AppConfig.APP_URL)
                    }
                },
                update = { view ->
                    WebViewConfigurator.updateCacheMode(view, isOnline)
                }
            )
            }

            // Subtle top loading progress line during in-app navigation (never blocks UI)
            AnimatedVisibility(
                visible = !uiState.isInitialLoading && uiState.loadProgress in 1..99 && !uiState.showOfflineFallback,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                LinearProgressIndicator(
                    progress = { uiState.loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.25f)
                )
            }

            // Sleek offline status pill when cached page is visible
            OfflineStatusPill(
                visible = (!isOnline || uiState.isViewingSnapshot) && !uiState.showOfflineFallback && !uiState.isInitialLoading,
                onRetry = { loadHomeUrl() },
                modifier = Modifier.align(Alignment.TopCenter)
            )

            // Native Offline Fallback (only shown when offline AND no cached copy is loaded yet)
            AnimatedVisibility(
                visible = uiState.showOfflineFallback,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                OfflineScreen(
                    hasSavedSnapshot = viewModel.hasSavedSnapshot(),
                    hasNotificationPermission = uiState.hasNotificationPermission,
                    onRetry = { loadHomeUrl() },
                    onOpenSnapshot = {
                        val file = viewModel.getSnapshotFile()
                        if (file.exists()) {
                            webViewRef?.loadUrl("file://${file.absolutePath}")
                        }
                    },
                    onRequestNotifications = { requestNotifications() }
                )
            }

            // Smooth branded launch splash overlay while initial page renders
            LaunchSplashOverlay(
                visible = uiState.isInitialLoading && !uiState.showOfflineFallback,
                progress = uiState.loadProgress
            )

            // Unobtrusive draggable edge-docked quick-control handle (48dp touch target)
            if (!uiState.isInitialLoading) {
                DraggableControlsHandle(
                    isOnline = isOnline,
                    onClick = { viewModel.setControlsSheetVisible(true) }
                )
            }
        }
    }

    // Popup WebView modal dialog (e.g., for OAuth sign-in / target="_blank" windows)
    popupWebView?.let { childView ->
        Dialog(
            onDismissRequest = {
                childView.destroy()
                popupWebView = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.popup_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(
                            onClick = {
                                childView.destroy()
                                popupWebView = null
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.dialog_close)
                            )
                        }
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { childView }
                    )
                }
            }
        }
    }

    // Native Controls & Notification Settings Modal Bottom Sheet
    if (uiState.showControlsSheet) {
        SmartBotControlsSheet(
            isOnline = isOnline,
            canGoBack = uiState.canGoBack,
            canGoForward = uiState.canGoForward,
            hasNotificationPermission = uiState.hasNotificationPermission,
            cacheSizeLabel = uiState.cacheSizeLabel,
            settings = settings,
            notificationLogs = notificationLogs,
            onDismiss = { viewModel.setControlsSheetVisible(false) },
            onBack = { webViewRef?.goBack() },
            onForward = { webViewRef?.goForward() },
            onReload = { webViewRef?.reload() },
            onHome = { loadHomeUrl() },
            onShare = {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, uiState.pageTitle)
                    putExtra(Intent.EXTRA_TEXT, AppConfig.APP_URL)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(shareIntent, uiState.pageTitle))
                }
            },
            onOpenInBrowser = { openExternalUri(Uri.parse(AppConfig.APP_URL)) },
            onSaveOffline = {
                val wv = webViewRef ?: return@SmartBotControlsSheet
                val targetFile = viewModel.getSnapshotFile()
                wv.saveWebArchive(targetFile.absolutePath, false) { savedPath ->
                    if (!savedPath.isNullOrBlank()) {
                        viewModel.onSnapshotSaved(savedPath, uiState.pageTitle)
                    }
                }
            },
            onClearCache = {
                webViewRef?.clearCache(true)
                viewModel.onCacheCleared()
            },
            onRequestNotificationPermission = { requestNotifications() },
            onOpenSystemSettings = { NotificationHelper.openSystemNotificationSettings(context) },
            onToggleWebAlerts = { viewModel.toggleWebAlerts(it) },
            onToggleOnlineSyncAlerts = { viewModel.toggleOnlineSyncAlerts(it) },
            onToggleReminders = { viewModel.toggleReminders(it) },
            onSelectReminderInterval = { viewModel.updateReminderInterval(it) },
            onSendTestNotification = {
                if (!uiState.hasNotificationPermission) {
                    requestNotifications()
                } else {
                    viewModel.sendTestNotification()
                }
            },
            onClearHistory = { viewModel.clearNotificationHistory() }
        )
    }

    // One-time Notification Permission prompt dialog
    if (uiState.showPermissionDialog) {
        NotificationPermissionDialog(
            onAllow = { requestNotifications() },
            onLater = { viewModel.dismissPermissionDialog() }
        )
    }

    // SSL security warning dialog (never silently ignores invalid certificates)
    if (uiState.sslErrorMessage != null) {
        SslErrorDialog(
            onRetry = {
                viewModel.clearSslError()
                webViewRef?.reload()
            },
            onGoHome = { loadHomeUrl() }
        )
    }

    // Native JavaScript alert/confirm/prompt dialogs
    uiState.activeJsDialog?.let { dialogRequest ->
        NativeJsDialog(
            request = dialogRequest,
            onDismiss = { viewModel.dismissJsDialog() }
        )
    }
}
