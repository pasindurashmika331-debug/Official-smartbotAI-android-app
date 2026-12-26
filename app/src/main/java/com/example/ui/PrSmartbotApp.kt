package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.notifications.NotificationHelper
import com.example.ui.components.AboutScreen
import com.example.ui.components.AppDrawerContent
import com.example.ui.components.ChatScreen
import com.example.ui.components.PromptStudioScreen
import com.example.ui.components.SettingsScreen
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun PrSmartbotApp(
    viewModel: SmartBotViewModel,
    userDisplayName: String,
    userEmail: String,
    userPhotoUrl: String?,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val notificationLogs by viewModel.notificationLogs.collectAsStateWithLifecycle()
    val totalConversationCount by viewModel.totalConversationCount.collectAsStateWithLifecycle()
    val totalMessageCount by viewModel.totalMessageCount.collectAsStateWithLifecycle()

    var speakingMessageId by remember { mutableStateOf<Long?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }

    // On-device Text-to-Speech setup
    DisposableEffect(context) {
        val tts = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                speakingMessageId = null
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                speakingMessageId = null
            }
        })
        ttsEngine = tts
        onDispose {
            tts.stop()
            tts.shutdown()
            ttsEngine = null
        }
    }

    fun speakText(messageId: Long, text: String) {
        val tts = ttsEngine ?: return
        if (!ttsReady) return
        if (speakingMessageId == messageId) {
            tts.stop()
            speakingMessageId = null
            return
        }
        tts.stop()
        tts.language = Locale.getDefault()
        speakingMessageId = messageId
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "msg_$messageId")
    }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachImage(uri)
        }
    }

    // Zero-permission system voice dictation launcher
    val voiceInputLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val combined = if (uiState.composerText.isBlank()) {
                    spoken
                } else {
                    "${uiState.composerText.trimEnd()} $spoken"
                }
                viewModel.updateComposerText(combined)
            }
        }
    }

    // Runtime notification permission launcher (Android 13+)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionResult(granted)
        if (!granted) {
            viewModel.showSnackbar(context.getString(R.string.notif_status_disabled))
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

    LaunchedEffect(uiState.autoSpeakEvent) {
        val event = uiState.autoSpeakEvent ?: return@LaunchedEffect
        speakText(event.first, event.second)
        viewModel.consumeAutoSpeakEvent()
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = drawerState.isOpen || uiState.destination != AppDestination.CHAT) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            viewModel.navigateTo(AppDestination.CHAT)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AppDrawerContent(
                currentDestination = uiState.destination,
                activeConversationId = uiState.activeConversationId,
                conversations = conversations,
                searchQuery = uiState.searchQuery,
                isOnline = isOnline,
                onSearchChange = { viewModel.updateSearchQuery(it) },
                onNewChat = {
                    viewModel.startNewChat()
                    scope.launch { drawerState.close() }
                },
                onOpenConversation = { id ->
                    viewModel.openConversation(id)
                    scope.launch { drawerState.close() }
                },
                onTogglePin = { viewModel.togglePinConversation(it) },
                onDeleteConversation = { viewModel.deleteConversation(it) },
                onNavigate = { destination ->
                    viewModel.navigateTo(destination)
                    scope.launch { drawerState.close() }
                },
                userDisplayName = userDisplayName,
                userEmail = userEmail,
                userPhotoUrl = userPhotoUrl,
                onSignOut = {
                    scope.launch { drawerState.close() }
                    onSignOut()
                }
            )
        }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
                Crossfade(
                    targetState = uiState.destination,
                    label = "screen_transition"
                ) { destination ->
                    when (destination) {
                        AppDestination.CHAT -> {
                            ChatScreen(
                                messages = messages,
                                composerText = uiState.composerText,
                                attachedImagePath = uiState.attachedImagePath,
                                isPreparingImage = uiState.isPreparingImage,
                                isGenerating = uiState.isGenerating,
                                streamingReply = uiState.streamingReply,
                                isOnline = isOnline,
                                chatError = uiState.chatError,
                                speakingMessageId = speakingMessageId,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onNewChat = { viewModel.startNewChat() },
                                onComposerTextChange = { viewModel.updateComposerText(it) },
                                onPickImage = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onRemoveImage = { viewModel.clearAttachedImage() },
                                onVoiceInput = {
                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(
                                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                        )
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                                    }
                                    runCatching {
                                        voiceInputLauncher.launch(intent)
                                    }.onFailure {
                                        viewModel.showSnackbar(context.getString(R.string.voice_unavailable))
                                    }
                                },
                                onSend = { viewModel.sendCurrentMessage() },
                                onStop = { viewModel.stopGeneration() },
                                onRetry = { viewModel.retryLastError() },
                                onRegenerate = { viewModel.regenerateLastReply() },
                                onSelectStarter = { prompt -> viewModel.updateComposerText(prompt) },
                                onCopyMessage = { text ->
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("PR Smartbot AI", text))
                                    viewModel.showSnackbar(context.getString(R.string.msg_copied))
                                },
                                onShareMessage = { text ->
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.app_name)))
                                    }
                                },
                                onToggleSpeak = { id, text -> speakText(id, text) }
                            )
                        }

                        AppDestination.STUDIO -> {
                            PromptStudioScreen(
                                onBack = { viewModel.navigateTo(AppDestination.CHAT) },
                                onSelectPrompt = { prompt -> viewModel.applyPromptTemplate(prompt) }
                            )
                        }

                        AppDestination.SETTINGS -> {
                            SettingsScreen(
                                settings = settings,
                                hasNotificationPermission = uiState.hasNotificationPermission,
                                conversationCount = totalConversationCount,
                                messageCount = totalMessageCount,
                                notificationLogs = notificationLogs,
                                onBack = { viewModel.navigateTo(AppDestination.CHAT) },
                                onRequestNotificationPermission = { requestNotifications() },
                                onOpenSystemSettings = { NotificationHelper.openSystemNotificationSettings(context) },
                                onToggleOnlineSyncAlerts = { viewModel.toggleOnlineSyncAlerts(it) },
                                onToggleReminders = { viewModel.toggleReminders(it) },
                                onSelectReminderInterval = { viewModel.updateReminderInterval(it) },
                                onToggleAutoReadAloud = { viewModel.toggleAutoReadAloud(it) },
                                onSendTestNotification = {
                                    if (!uiState.hasNotificationPermission) {
                                        requestNotifications()
                                    } else {
                                        viewModel.sendTestNotification()
                                    }
                                },
                                onClearAllChats = { viewModel.clearAllConversations() },
                                onClearNotificationHistory = { viewModel.clearNotificationHistory() },
                                userDisplayName = userDisplayName,
                                userEmail = userEmail,
                                userPhotoUrl = userPhotoUrl,
                                isSyncingCloud = uiState.isSyncingCloud,
                                onSyncNow = { viewModel.syncAllChatsNow() },
                                onSignOut = onSignOut
                            )
                        }

                        AppDestination.ABOUT -> {
                            AboutScreen(
                                onBack = { viewModel.navigateTo(AppDestination.CHAT) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissPermissionDialog() },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = { Text(stringResource(R.string.notif_permission_title)) },
            text = { Text(stringResource(R.string.notif_permission_body)) },
            confirmButton = {
                Button(
                    onClick = { requestNotifications() },
                    modifier = Modifier.testTag("dialog_allow_notifications_button")
                ) {
                    Text(stringResource(R.string.notif_permission_allow))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissPermissionDialog() },
                    modifier = Modifier.testTag("dialog_later_notifications_button")
                ) {
                    Text(stringResource(R.string.notif_permission_later))
                }
            }
        )
    }
}
