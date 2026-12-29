package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppConfig
import com.example.AppContainer
import com.example.R
import com.example.data.UserSettings
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ConversationEntity
import com.example.data.local.NotificationLogEntity
import com.example.notifications.NotificationHelper
import com.example.notifications.ReminderScheduler
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "SmartBotViewModel"

enum class AppDestination {
    CHAT,
    STUDIO,
    SETTINGS,
    ABOUT
}

data class ChatErrorState(
    val message: String,
    val lastUserPrompt: String,
    val lastImagePath: String?
)

data class MainUiState(
    val destination: AppDestination = AppDestination.CHAT,
    val activeConversationId: Long? = null,
    val composerText: String = "",
    val attachedImagePath: String? = null,
    val isPreparingImage: Boolean = false,
    val isGenerating: Boolean = false,
    val isSyncingCloud: Boolean = false,
    val streamingReply: String = "",
    val searchQuery: String = "",
    val chatError: ChatErrorState? = null,
    val showPermissionDialog: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val snackbarMessage: String? = null,
    val autoSpeakEvent: Pair<Long, String>? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class SmartBotViewModel(
    private val application: Application,
    private val container: AppContainer,
    private val currentUser: FirebaseUser
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MainUiState(hasNotificationPermission = NotificationHelper.hasNotificationPermission(application))
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val activeConversationIdFlow = MutableStateFlow<Long?>(null)

    val isOnline: StateFlow<Boolean> = container.networkMonitor.isOnline

    val settings: StateFlow<UserSettings> = container.preferences.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserSettings()
        )

    val conversations: StateFlow<List<ConversationEntity>> =
        container.conversationDao.observeAll()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    val totalConversationCount: StateFlow<Int> =
        container.conversationDao.observeCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalMessageCount: StateFlow<Int> =
        container.chatMessageDao.observeTotalCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val messages: StateFlow<List<ChatMessageEntity>> =
        activeConversationIdFlow.flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else container.chatMessageDao.observeByConversation(id)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val notificationLogs: StateFlow<List<NotificationLogEntity>> =
        container.notificationLogDao.observeRecent()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = emptyList()
            )

    private var generationJob: Job? = null
    private var syncJob: Job? = null
    private var wasPreviouslyOffline: Boolean = !container.networkMonitor.isOnline.value

    init {
        observeNetworkTransitions()
        maybePromptNotificationPermission()
        initializeAccountAndCloudSync()
    }

    private fun initializeAccountAndCloudSync() {
        syncJob?.cancel()
        syncJob = viewModelScope.launch(Dispatchers.IO) {
            val uid = currentUser.uid
            val lastUid = container.preferences.getLastSignedInUid()
            if (lastUid != null && lastUid != uid) {
                // Prevent local chat leakage across different signed-in accounts on a shared device.
                container.conversationDao.clearAll()
                ImageUtils.deleteAllAttachments(application)
            }
            container.preferences.setLastSignedInUid(uid)

            if (!isOnline.value) return@launch

            container.cloudSyncRepository.upsertUserProfile(currentUser)
            val localConversations = container.conversationDao.getAll()
            if (localConversations.isEmpty()) {
                val restoredResult = container.cloudSyncRepository.fetchCloudConversations()
                val restored = restoredResult.getOrNull().orEmpty()
                if (restored.isNotEmpty()) {
                    for (conv in restored) {
                        val newLocalId = container.conversationDao.insert(
                            ConversationEntity(
                                title = conv.title,
                                preview = conv.preview,
                                isPinned = conv.pinned,
                                createdAt = conv.createdAtMillis,
                                updatedAt = conv.updatedAtMillis
                            )
                        )
                        for (msg in conv.messages) {
                            container.chatMessageDao.insert(
                                ChatMessageEntity(
                                    conversationId = newLocalId,
                                    role = msg.role,
                                    text = msg.text,
                                    createdAt = msg.createdAtMillis
                                )
                            )
                        }
                    }
                    withContext(Dispatchers.Main) {
                        showSnackbar(application.getString(R.string.cloud_restored_msg, restored.size))
                    }
                }
            }
        }
    }

    fun cancelActiveJobsForSignOut() {
        generationJob?.cancel()
        generationJob = null
        syncJob?.cancel()
        syncJob = null
    }

    private fun syncConversationInBackground(conversationId: Long) {
        if (!isOnline.value) return
        viewModelScope.launch(Dispatchers.IO) {
            val conv = container.conversationDao.getById(conversationId) ?: return@launch
            val msgs = container.chatMessageDao.getByConversation(conversationId)
            container.cloudSyncRepository.syncConversation(conv, msgs)
        }
    }

    fun syncAllChatsNow() {
        if (!isOnline.value) {
            showSnackbar(application.getString(R.string.sync_offline))
            return
        }
        if (_uiState.value.isSyncingCloud) return
        _uiState.update { it.copy(isSyncingCloud = true) }
        syncJob?.cancel()
        syncJob = viewModelScope.launch(Dispatchers.IO) {
            val profileResult = container.cloudSyncRepository.upsertUserProfile(currentUser)
            val allConvs = container.conversationDao.getAll()
            var hadError = profileResult.isFailure
            for (conv in allConvs) {
                val msgs = container.chatMessageDao.getByConversation(conv.id)
                val res = container.cloudSyncRepository.syncConversation(conv, msgs)
                if (res.isFailure) hadError = true
            }
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(isSyncingCloud = false) }
                showSnackbar(
                    if (hadError) application.getString(R.string.sync_failed)
                    else application.getString(R.string.sync_done)
                )
            }
        }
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
                            source = AppConfig.SOURCE_SYNC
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

    fun navigateTo(destination: AppDestination) {
        _uiState.update { it.copy(destination = destination) }
    }

    fun startNewChat() {
        generationJob?.cancel()
        generationJob = null
        activeConversationIdFlow.value = null
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT,
                activeConversationId = null,
                composerText = "",
                attachedImagePath = null,
                isGenerating = false,
                streamingReply = "",
                chatError = null
            )
        }
    }

    fun openConversation(conversationId: Long) {
        generationJob?.cancel()
        generationJob = null
        activeConversationIdFlow.value = conversationId
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT,
                activeConversationId = conversationId,
                isGenerating = false,
                streamingReply = "",
                chatError = null
            )
        }
    }

    fun applyPromptTemplate(prompt: String) {
        generationJob?.cancel()
        generationJob = null
        activeConversationIdFlow.value = null
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT,
                activeConversationId = null,
                composerText = prompt,
                isGenerating = false,
                streamingReply = "",
                chatError = null
            )
        }
    }

    fun updateComposerText(text: String) {
        _uiState.update { it.copy(composerText = text) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPreparingImage = true) }
            val localPath = ImageUtils.copyUriToLocalAttachment(application, uri)
            _uiState.update {
                it.copy(
                    attachedImagePath = localPath ?: it.attachedImagePath,
                    isPreparingImage = false
                )
            }
        }
    }

    fun clearAttachedImage() {
        _uiState.update { it.copy(attachedImagePath = null) }
    }

    fun sendCurrentMessage() {
        val text = _uiState.value.composerText.trim()
        val imagePath = _uiState.value.attachedImagePath
        if ((text.isEmpty() && imagePath == null) || _uiState.value.isGenerating) return

        _uiState.update {
            it.copy(
                composerText = "",
                attachedImagePath = null,
                chatError = null
            )
        }
        sendMessageInternal(text = text, imagePath = imagePath, persistUserMessage = true)
    }

    fun retryLastError() {
        val error = _uiState.value.chatError ?: return
        _uiState.update { it.copy(chatError = null) }
        sendMessageInternal(
            text = error.lastUserPrompt,
            imagePath = error.lastImagePath,
            persistUserMessage = false
        )
    }

    fun regenerateLastReply() {
        if (_uiState.value.isGenerating) return
        val currentMessages = messages.value
        val lastUser = currentMessages.lastOrNull { it.role == ChatMessageEntity.ROLE_USER } ?: return
        val lastAssistant = currentMessages.lastOrNull()
        viewModelScope.launch(Dispatchers.IO) {
            if (lastAssistant != null && lastAssistant.role == ChatMessageEntity.ROLE_ASSISTANT) {
                container.chatMessageDao.deleteById(lastAssistant.id)
            }
            withContext(Dispatchers.Main) {
                sendMessageInternal(
                    text = lastUser.text,
                    imagePath = lastUser.imagePath,
                    persistUserMessage = false
                )
            }
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        val partial = _uiState.value.streamingReply.trim()
        val convId = _uiState.value.activeConversationId
        _uiState.update { it.copy(isGenerating = false, streamingReply = "") }
        if (partial.isNotEmpty() && convId != null) {
            viewModelScope.launch(Dispatchers.IO) {
                container.chatMessageDao.insert(
                    ChatMessageEntity(
                        conversationId = convId,
                        role = ChatMessageEntity.ROLE_ASSISTANT,
                        text = partial
                    )
                )
                container.conversationDao.updatePreview(
                    id = convId,
                    preview = partial.take(90),
                    updatedAt = System.currentTimeMillis()
                )
            }
        }
    }

    private fun sendMessageInternal(
        text: String,
        imagePath: String?,
        persistUserMessage: Boolean
    ) {
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            var conversationId = _uiState.value.activeConversationId
            val displayText = text.ifBlank { "Describe this photo" }

            if (conversationId == null) {
                val newTitle = displayText.replace("\n", " ").take(42)
                conversationId = withContext(Dispatchers.IO) {
                    container.conversationDao.insert(
                        ConversationEntity(
                            title = newTitle,
                            preview = displayText.take(90)
                        )
                    )
                }
                activeConversationIdFlow.value = conversationId
                _uiState.update { it.copy(activeConversationId = conversationId) }
            }

            if (persistUserMessage) {
                withContext(Dispatchers.IO) {
                    container.chatMessageDao.insert(
                        ChatMessageEntity(
                            conversationId = conversationId,
                            role = ChatMessageEntity.ROLE_USER,
                            text = displayText,
                            imagePath = imagePath
                        )
                    )
                    container.conversationDao.updatePreview(
                        id = conversationId,
                        preview = displayText.take(90),
                        updatedAt = System.currentTimeMillis()
                    )
                }
            }

            if (!isOnline.value) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        streamingReply = "",
                        chatError = ChatErrorState(
                            message = application.getString(R.string.offline_send_error),
                            lastUserPrompt = displayText,
                            lastImagePath = imagePath
                        )
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(isGenerating = true, streamingReply = "", chatError = null) }

            try {
                val priorHistory = withContext(Dispatchers.IO) {
                    container.chatMessageDao.getByConversation(conversationId)
                        .dropLastWhile { msg ->
                            persistUserMessage &&
                                msg.role == ChatMessageEntity.ROLE_USER &&
                                msg.text == displayText
                        }
                }
                val bitmap = ImageUtils.loadBitmapFromPath(imagePath)

                val fullReply = container.aiRepository.streamReply(
                    historyMessages = priorHistory,
                    userText = displayText,
                    attachedBitmap = bitmap,
                    onDelta = { partial ->
                        _uiState.update { state ->
                            state.copy(streamingReply = partial)
                        }
                    }
                ).trim()

                if (fullReply.isBlank()) {
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            streamingReply = "",
                            chatError = ChatErrorState(
                                message = application.getString(R.string.msg_error_empty),
                                lastUserPrompt = displayText,
                                lastImagePath = imagePath
                            )
                        )
                    }
                    return@launch
                }

                withContext(Dispatchers.IO) {
                    container.chatMessageDao.insert(
                        ChatMessageEntity(
                            conversationId = conversationId,
                            role = ChatMessageEntity.ROLE_ASSISTANT,
                            text = fullReply
                        )
                    )
                    container.conversationDao.updatePreview(
                        id = conversationId,
                        preview = fullReply.replace("\n", " ").take(90),
                        updatedAt = System.currentTimeMillis()
                    )
                }
                syncConversationInBackground(conversationId)

                val shouldSpeak = settings.value.autoReadAloud
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        streamingReply = "",
                        autoSpeakEvent = if (shouldSpeak) System.currentTimeMillis() to fullReply else it.autoSpeakEvent
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI reply timed out", e)
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        streamingReply = "",
                        chatError = ChatErrorState(
                            message = application.getString(R.string.msg_error_timeout),
                            lastUserPrompt = displayText,
                            lastImagePath = imagePath
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI reply failed", e)
                val rawMessage = e.localizedMessage.orEmpty()
                val userMessage = when {
                    rawMessage.contains("app check", ignoreCase = true) ||
                        rawMessage.contains("attestation", ignoreCase = true) ||
                        rawMessage.contains("recaptcha", ignoreCase = true) -> {
                        application.getString(R.string.msg_error_verification)
                    }
                    rawMessage.isBlank() ||
                        rawMessage.contains("gemini", ignoreCase = true) ||
                        rawMessage.contains("firebase", ignoreCase = true) -> {
                        application.getString(R.string.msg_error_generic)
                    }
                    else -> rawMessage
                }
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        streamingReply = "",
                        chatError = ChatErrorState(
                            message = userMessage,
                            lastUserPrompt = displayText,
                            lastImagePath = imagePath
                        )
                    )
                }
            }
        }
    }

    fun consumeAutoSpeakEvent() {
        _uiState.update { it.copy(autoSpeakEvent = null) }
    }

    fun togglePinConversation(conversation: ConversationEntity) {
        val nextPinned = !conversation.isPinned
        viewModelScope.launch(Dispatchers.IO) {
            container.conversationDao.setPinned(conversation.id, nextPinned)
            if (isOnline.value) {
                container.cloudSyncRepository.syncConversationPin(conversation.id, nextPinned)
            }
        }
    }

    fun deleteConversation(conversationId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            container.conversationDao.deleteById(conversationId)
            if (isOnline.value) {
                container.cloudSyncRepository.deleteCloudConversation(conversationId)
            }
            withContext(Dispatchers.Main) {
                if (_uiState.value.activeConversationId == conversationId) {
                    startNewChat()
                }
            }
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch(Dispatchers.IO) {
            container.conversationDao.clearAll()
            ImageUtils.deleteAllAttachments(application)
            if (isOnline.value) {
                container.cloudSyncRepository.clearAllCloudConversations()
            }
            withContext(Dispatchers.Main) {
                startNewChat()
                showSnackbar(application.getString(R.string.clear_chats_done))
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
        viewModelScope.launch { container.preferences.markPermissionPromptShown() }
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
            if (granted && container.preferences.getSettings().remindersEnabled) {
                ReminderScheduler.schedule(application, container.preferences.getSettings().reminderIntervalHours)
            }
        }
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

    fun toggleAutoReadAloud(enabled: Boolean) {
        viewModelScope.launch { container.preferences.setAutoReadAloud(enabled) }
    }

    fun sendTestNotification() {
        viewModelScope.launch(Dispatchers.IO) {
            val shown = NotificationHelper.showAndLog(
                context = application,
                title = application.getString(R.string.test_notif_title),
                body = application.getString(R.string.test_notif_body),
                channelId = AppConfig.CHANNEL_ALERTS,
                source = AppConfig.SOURCE_TEST
            )
            withContext(Dispatchers.Main) {
                showSnackbar(
                    if (shown) application.getString(R.string.action_test_notif_sent)
                    else application.getString(R.string.notif_status_disabled)
                )
            }
        }
    }

    fun clearNotificationHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            container.notificationLogDao.clearAll()
        }
    }

    fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    class Factory(
        private val application: Application,
        private val container: AppContainer,
        private val currentUser: FirebaseUser
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SmartBotViewModel(application, container, currentUser) as T
        }
    }
}
