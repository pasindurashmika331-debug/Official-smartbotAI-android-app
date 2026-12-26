package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppConfig
import com.example.AppContainer
import com.example.R
import com.example.data.UserSettings
import com.example.data.local.NotificationLogEntity
import com.example.notifications.NotificationHelper
import com.example.notifications.ReminderScheduler
import com.example.webview.WebViewConfigurator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class JsDialogRequest(
    val type: Type,
    val message: String,
    val defaultPromptValue: String = "",
    val onConfirm: (String?) -> Unit,
    val onCancel: () -> Unit
) {
    enum class Type { ALERT, CONFIRM, PROMPT }
}

data class MainUiState(
    val currentUrl: String = AppConfig.APP_URL,
    val pageTitle: String = "SmartBot AI",
    val loadProgress: Int = 0,
    val isInitialLoading: Boolean = true,
    val isPageLoadedOnce: Boolean = false,
    val isViewingSnapshot: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val showOfflineFallback: Boolean = false,
    val sslErrorMessage: String? = null,
    val showControlsSheet: Boolean = false,
    val showPermissionDialog: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val cacheSizeLabel: String = "0 B",
    val activeJsDialog: JsDialogRequest? = null,
    val statusSnackbar: String? = null
)

class SmartBotViewModel(
    private val application: Application,
    private val container: AppContainer
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MainUiState(hasNotificationPermission = NotificationHelper.hasNotificationPermission(application))
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val isOnline: StateFlow<Boolean> = container.networkMonitor.isOnline

    val settings: StateFlow<UserSettings> = container.preferences.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserSettings()
        )

    val notificationLogs: StateFlow<List<NotificationLogEntity>> =
        container.notificationLogDao.observeRecent()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    private var wasPreviouslyOffline: Boolean = !container.networkMonitor.isOnline.value

    init {
        observeNetworkTransitions()
        maybePromptNotificationPermission()
    }

    private fun observeNetworkTransitions() {
        viewModelScope.launch {
            container.networkMonitor.isOnline.collect { online ->
                if (online && wasPreviouslyOffline) {
                    val currentSettings = container.preferences.getSettings()
                    if (currentSettings.onlineSyncAlertsEnabled && _uiState.value.hasNotificationPermission) {
                        NotificationHelper.showAndLog(
                            context = application,
                            title = application.getString(R.string.online_notif_title),
                            body = application.getString(R.string.online_notif_body),
                            channelId = AppConfig.CHANNEL_STATUS,
                            source = AppConfig.SOURCE_SYNC,
                            targetUrl = AppConfig.APP_URL
                        )
                    }
                }
                wasPreviouslyOffline = !online
            }
        }
    }

    private fun maybePromptNotificationPermission() {
        viewModelScope.launch {
            val currentSettings = container.preferences.getSettings()
            val hasPerm = NotificationHelper.hasNotificationPermission(application)
            _uiState.update {
                it.copy(
                    hasNotificationPermission = hasPerm,
                    showPermissionDialog = !hasPerm && !currentSettings.permissionPromptShown
                )
            }
        }
    }

    fun refreshPermissionState() {
        _uiState.update {
            it.copy(hasNotificationPermission = NotificationHelper.hasNotificationPermission(application))
        }
    }

    fun dismissPermissionDialog() {
        _uiState.update { it.copy(showPermissionDialog = false) }
        viewModelScope.launch {
            container.preferences.markPermissionPromptShown()
        }
    }

    fun onPermissionResult(granted: Boolean) {
        _uiState.update {
            it.copy(
                hasNotificationPermission = granted,
                showPermissionDialog = false
            )
        }
        viewModelScope.launch {
            container.preferences.markPermissionPromptShown()
            if (granted) {
                val currentSettings = container.preferences.getSettings()
                if (currentSettings.remindersEnabled) {
                    ReminderScheduler.schedule(application, currentSettings.reminderIntervalHours)
                }
            }
        }
    }

    fun onProgressChanged(progress: Int) {
        _uiState.update {
            it.copy(
                loadProgress = progress,
                isInitialLoading = if (progress >= 80) false else it.isInitialLoading
            )
        }
    }

    fun onPageStarted(url: String?, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update {
            it.copy(
                currentUrl = url ?: it.currentUrl,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                isViewingSnapshot = WebViewConfigurator.isLocalSnapshotUri(url),
                sslErrorMessage = null
            )
        }
    }

    fun onPageFinished(url: String?, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        val isSnapshot = WebViewConfigurator.isLocalSnapshotUri(url)
        _uiState.update {
            it.copy(
                currentUrl = url ?: it.currentUrl,
                pageTitle = title?.takeIf { t -> t.isNotBlank() } ?: it.pageTitle,
                canGoBack = canGoBack,
                canGoForward = canGoForward,
                isInitialLoading = false,
                isPageLoadedOnce = true,
                isViewingSnapshot = isSnapshot,
                showOfflineFallback = false,
                loadProgress = 100
            )
        }
        if (isOnline.value && !isSnapshot && AppConfig.isAllowedWebViewUrl(url)) {
            viewModelScope.launch {
                container.preferences.recordSync(System.currentTimeMillis())
                refreshCacheSize()
            }
        }
    }

    fun onMainFrameError(hasLoadedContent: Boolean) {
        _uiState.update {
            it.copy(
                isInitialLoading = false,
                showOfflineFallback = !hasLoadedContent,
                loadProgress = 100
            )
        }
    }

    fun onSslError(message: String) {
        _uiState.update {
            it.copy(
                isInitialLoading = false,
                sslErrorMessage = message,
                loadProgress = 100
            )
        }
    }

    fun clearSslError() {
        _uiState.update { it.copy(sslErrorMessage = null) }
    }

    fun setControlsSheetVisible(visible: Boolean) {
        if (visible) {
            refreshCacheSize()
            refreshPermissionState()
        }
        _uiState.update { it.copy(showControlsSheet = visible) }
    }

    fun showJsDialog(request: JsDialogRequest) {
        _uiState.update { it.copy(activeJsDialog = request) }
    }

    fun dismissJsDialog() {
        _uiState.update { it.copy(activeJsDialog = null) }
    }

    fun showSnackbar(message: String) {
        _uiState.update { it.copy(statusSnackbar = message) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(statusSnackbar = null) }
    }

    fun toggleWebAlerts(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setWebAlertsEnabled(enabled) }
    }

    fun toggleOnlineSyncAlerts(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setOnlineSyncAlertsEnabled(enabled) }
    }

    fun toggleReminders(enabled: Boolean) {
        viewModelScope.launch {
            container.preferences.setRemindersEnabled(enabled)
            val interval = container.preferences.getSettings().reminderIntervalHours
            if (enabled) {
                ReminderScheduler.schedule(application, interval)
            } else {
                ReminderScheduler.cancel(application)
            }
        }
    }

    fun updateReminderInterval(hours: Int) {
        viewModelScope.launch {
            container.preferences.setReminderIntervalHours(hours)
            if (container.preferences.getSettings().remindersEnabled) {
                ReminderScheduler.schedule(application, hours)
            }
        }
    }

    fun sendTestNotification() {
        viewModelScope.launch(Dispatchers.IO) {
            val shown = NotificationHelper.showAndLog(
                context = application,
                title = application.getString(R.string.test_notif_title),
                body = application.getString(R.string.test_notif_body),
                channelId = AppConfig.CHANNEL_ALERTS,
                source = AppConfig.SOURCE_TEST,
                targetUrl = AppConfig.APP_URL
            )
            withContext(Dispatchers.Main) {
                val message = if (shown) {
                    application.getString(R.string.action_test_notif_sent)
                } else {
                    application.getString(R.string.notif_status_disabled)
                }
                showSnackbar(message)
            }
        }
    }

    fun clearNotificationHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            container.notificationLogDao.clearAll()
        }
    }

    fun getSnapshotFile(): File = File(application.filesDir, AppConfig.SNAPSHOT_FILE_NAME)

    fun hasSavedSnapshot(): Boolean = getSnapshotFile().exists()

    fun onSnapshotSaved(path: String, title: String) {
        viewModelScope.launch {
            container.preferences.recordSnapshot(
                path = path,
                title = title.ifBlank { application.getString(R.string.app_name) },
                timestampMillis = System.currentTimeMillis()
            )
            refreshCacheSize()
            showSnackbar(application.getString(R.string.action_save_offline_success))
        }
    }

    fun onCacheCleared() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { getSnapshotFile().delete() }
            container.preferences.clearSnapshotMetadata()
            refreshCacheSize()
            withContext(Dispatchers.Main) {
                showSnackbar(application.getString(R.string.action_clear_cache_done))
            }
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val sizeBytes = WebViewConfigurator.calculateCacheSizeBytes(application)
            val label = WebViewConfigurator.formatBytes(sizeBytes)
            _uiState.update { it.copy(cacheSizeLabel = label) }
        }
    }

    class Factory(
        private val application: Application,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SmartBotViewModel(application, container) as T
        }
    }
}
