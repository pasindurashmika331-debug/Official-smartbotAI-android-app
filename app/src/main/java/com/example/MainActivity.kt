package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.example.ui.SmartBotScreen
import com.example.ui.SmartBotViewModel
import com.example.ui.theme.SmartBotTheme

class MainActivity : ComponentActivity() {
    private val viewModel: SmartBotViewModel by viewModels {
        val app = application as SmartBotApplication
        SmartBotViewModel.Factory(app, app.container)
    }

    private var reloadSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        handleShortcutIntent(intent)

        setContent {
            SmartBotTheme(darkTheme = true) {
                SmartBotScreen(
                    viewModel = viewModel,
                    reloadSignal = reloadSignal
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        when (intent?.action) {
            AppConfig.ACTION_OPEN_CONTROLS -> viewModel.setControlsSheetVisible(true)
            AppConfig.ACTION_RELOAD -> reloadSignal += 1
        }
    }
}
