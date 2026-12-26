package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.JsDialogRequest

@Composable
fun NotificationPermissionDialog(
    onAllow: () -> Unit,
    onLater: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onLater,
        icon = {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.notif_permission_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(R.string.notif_permission_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onAllow,
                modifier = Modifier.testTag("dialog_allow_notifications_button")
            ) {
                Text(stringResource(R.string.notif_permission_allow))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onLater,
                modifier = Modifier.testTag("dialog_later_notifications_button")
            ) {
                Text(stringResource(R.string.notif_permission_later))
            }
        }
    )
}

@Composable
fun SslErrorDialog(
    onRetry: () -> Unit,
    onGoHome: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onGoHome,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.ssl_error_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(R.string.ssl_error_body),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onGoHome,
                modifier = Modifier.testTag("ssl_go_home_button")
            ) {
                Text(stringResource(R.string.ssl_error_go_home))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onRetry,
                modifier = Modifier.testTag("ssl_retry_button")
            ) {
                Text(stringResource(R.string.ssl_error_retry))
            }
        }
    )
}

@Composable
fun NativeJsDialog(
    request: JsDialogRequest,
    onDismiss: () -> Unit
) {
    var inputText by remember(request) { mutableStateOf(request.defaultPromptValue) }

    AlertDialog(
        onDismissRequest = {
            request.onCancel()
            onDismiss()
        },
        title = {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = request.message,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (request.type == JsDialogRequest.Type.PROMPT) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("js_prompt_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = if (request.type == JsDialogRequest.Type.PROMPT) inputText else null
                    request.onConfirm(value)
                    onDismiss()
                },
                modifier = Modifier.testTag("js_dialog_ok_button")
            ) {
                Text(stringResource(R.string.dialog_ok))
            }
        },
        dismissButton = if (request.type != JsDialogRequest.Type.ALERT) {
            {
                TextButton(
                    onClick = {
                        request.onCancel()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("js_dialog_cancel_button")
                ) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        } else {
            null
        }
    )
}
