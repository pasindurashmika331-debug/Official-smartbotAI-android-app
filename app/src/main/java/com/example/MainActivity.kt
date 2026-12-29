package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.auth.signOutUser
import com.example.ui.AppDestination
import com.example.ui.PrSmartbotApp
import com.example.ui.SmartBotViewModel
import com.example.ui.components.AuthScreen
import com.example.ui.components.SplashScreen
import com.example.ui.theme.SmartBotTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var pendingShortcutAction by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI, ViewModel, or AI operation.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        pendingShortcutAction = intent?.action

        val app = application as SmartBotApplication

        setContent {
            SmartBotTheme(darkTheme = true) {
                val scope = rememberCoroutineScope()
                val isOnline by app.container.networkMonitor.isOnline.collectAsStateWithLifecycle()
                var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }
                var skipAutoSignIn by remember { mutableStateOf(false) }
                var showSplash by rememberSaveable { mutableStateOf(true) }

                DisposableEffect(Unit) {
                    val auth = Firebase.auth
                    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                        currentUser = firebaseAuth.currentUser
                    }
                    auth.addAuthStateListener(listener)
                    onDispose { auth.removeAuthStateListener(listener) }
                }

                Crossfade(
                    targetState = showSplash,
                    label = "launch_splash"
                ) { splashing ->
                    if (splashing) {
                        SplashScreen(onFinished = { showSplash = false })
                    } else {
                        val activeUser = currentUser
                        if (activeUser == null) {
                            AuthScreen(
                                isOnline = isOnline,
                                skipAutoSignIn = skipAutoSignIn,
                                onSignedIn = { user ->
                                    skipAutoSignIn = false
                                    currentUser = user
                                }
                            )
                        } else {
                            key(activeUser.uid) {
                                val vm: SmartBotViewModel = viewModel(
                                    key = activeUser.uid,
                                    factory = SmartBotViewModel.Factory(app, app.container, activeUser)
                                )

                                LaunchedEffect(pendingShortcutAction) {
                                    when (pendingShortcutAction) {
                                        AppConfig.ACTION_NEW_CHAT -> vm.startNewChat()
                                        AppConfig.ACTION_OPEN_STUDIO -> vm.navigateTo(AppDestination.STUDIO)
                                        AppConfig.ACTION_OPEN_SETTINGS -> vm.navigateTo(AppDestination.SETTINGS)
                                    }
                                    if (pendingShortcutAction != null) {
                                        pendingShortcutAction = null
                                    }
                                }

                                PrSmartbotApp(
                                    viewModel = vm,
                                    userDisplayName = activeUser.displayName.orEmpty(),
                                    userEmail = activeUser.email.orEmpty(),
                                    userPhotoUrl = activeUser.photoUrl?.toString(),
                                    onSignOut = {
                                        skipAutoSignIn = true
                                        scope.launch {
                                            signOutUser(
                                                context = this@MainActivity,
                                                onBeforeSignOut = { vm.cancelActiveJobsForSignOut() }
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingShortcutAction = intent.action
    }
}
