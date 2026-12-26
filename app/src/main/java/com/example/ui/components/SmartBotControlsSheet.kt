package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UserSettings
import com.example.data.local.NotificationLogEntity
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartBotControlsSheet(
    isOnline: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    hasNotificationPermission: Boolean,
    cacheSizeLabel: String,
    settings: UserSettings,
    notificationLogs: List<NotificationLogEntity>,
    onDismiss: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onHome: () -> Unit,
    onShare: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onSaveOffline: () -> Unit,
    onClearCache: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onToggleWebAlerts: (Boolean) -> Unit,
    onToggleOnlineSyncAlerts: (Boolean) -> Unit,
    onToggleReminders: (Boolean) -> Unit,
    onSelectReminderInterval: (Int) -> Unit,
    onSendTestNotification: () -> Unit,
    onClearHistory: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colorScheme = MaterialTheme.colorScheme

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colorScheme.surface,
        contentColor = colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header with live online/offline status
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.controls_title),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = stringResource(R.string.controls_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = if (isOnline) StatusOnline.copy(alpha = 0.14f) else StatusOffline.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isOnline) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = if (isOnline) StatusOnline else StatusOffline,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isOnline) {
                                stringResource(R.string.controls_status_online)
                            } else {
                                stringResource(R.string.controls_status_offline)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isOnline) StatusOnline else StatusOffline
                        )
                    }
                }
            }

            // Navigation row
            Surface(
                color = colorScheme.surfaceVariant,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.section_quick_nav),
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        NavActionButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            label = stringResource(R.string.action_back),
                            enabled = canGoBack,
                            tag = "nav_back_button",
                            onClick = { onBack(); onDismiss() }
                        )
                        NavActionButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForward,
                            label = stringResource(R.string.action_forward),
                            enabled = canGoForward,
                            tag = "nav_forward_button",
                            onClick = { onForward(); onDismiss() }
                        )
                        NavActionButton(
                            icon = Icons.Rounded.Refresh,
                            label = stringResource(R.string.action_reload),
                            enabled = true,
                            tag = "nav_reload_button",
                            onClick = { onReload(); onDismiss() }
                        )
                        NavActionButton(
                            icon = Icons.Rounded.Home,
                            label = stringResource(R.string.action_home),
                            enabled = true,
                            tag = "nav_home_button",
                            onClick = { onHome(); onDismiss() }
                        )
                        NavActionButton(
                            icon = Icons.Rounded.Share,
                            label = stringResource(R.string.action_share),
                            enabled = true,
                            tag = "nav_share_button",
                            onClick = onShare
                        )
                        NavActionButton(
                            icon = Icons.Rounded.OpenInBrowser,
                            label = stringResource(R.string.action_open_browser),
                            enabled = true,
                            tag = "nav_browser_button",
                            onClick = onOpenInBrowser
                        )
                    }
                }
            }

            // Push Notifications section
            Surface(
                color = colorScheme.surfaceVariant,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (hasNotificationPermission) {
                                    Icons.Rounded.NotificationsActive
                                } else {
                                    Icons.Rounded.NotificationsOff
                                },
                                contentDescription = null,
                                tint = if (hasNotificationPermission) colorScheme.primary else StatusOffline
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.section_notifications),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (hasNotificationPermission) {
                                        stringResource(R.string.notif_status_enabled)
                                    } else {
                                        stringResource(R.string.notif_status_disabled)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasNotificationPermission) StatusOnline else StatusOffline
                                )
                            }
                        }

                        if (!hasNotificationPermission) {
                            TextButton(
                                onClick = onRequestNotificationPermission,
                                modifier = Modifier.testTag("grant_notif_permission_button")
                            ) {
                                Text(stringResource(R.string.notif_permission_allow))
                            }
                        } else {
                            IconButton(
                                onClick = onOpenSystemSettings,
                                modifier = Modifier.testTag("open_notif_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = stringResource(R.string.notif_permission_settings)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.4f))

                    ToggleRow(
                        title = stringResource(R.string.toggle_web_alerts),
                        subtitle = stringResource(R.string.toggle_web_alerts_desc),
                        checked = settings.webAlertsEnabled,
                        tag = "toggle_web_alerts",
                        onCheckedChange = onToggleWebAlerts
                    )

                    ToggleRow(
                        title = stringResource(R.string.toggle_online_sync),
                        subtitle = stringResource(R.string.toggle_online_sync_desc),
                        checked = settings.onlineSyncAlertsEnabled,
                        tag = "toggle_online_sync",
                        onCheckedChange = onToggleOnlineSyncAlerts
                    )

                    ToggleRow(
                        title = stringResource(R.string.toggle_reminders),
                        subtitle = stringResource(R.string.toggle_reminders_desc),
                        checked = settings.remindersEnabled,
                        tag = "toggle_reminders",
                        onCheckedChange = onToggleReminders
                    )

                    if (settings.remindersEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.reminder_interval_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val options = listOf(
                                    6 to stringResource(R.string.interval_6h),
                                    12 to stringResource(R.string.interval_12h),
                                    24 to stringResource(R.string.interval_24h)
                                )
                                options.forEach { (hours, label) ->
                                    FilterChip(
                                        selected = settings.reminderIntervalHours == hours,
                                        onClick = { onSelectReminderInterval(hours) },
                                        label = {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag("interval_chip_$hours")
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onSendTestNotification,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("send_test_notification_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_send_test_notif))
                    }
                }
            }

            // Offline Storage section
            Surface(
                color = colorScheme.surfaceVariant,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.section_offline),
                        style = MaterialTheme.typography.titleMedium
                    )
                    val syncedLabel = if (settings.lastSyncedAtMillis > 0L) {
                        val formatted = DateFormat.getDateTimeInstance(
                            DateFormat.SHORT,
                            DateFormat.SHORT
                        ).format(Date(settings.lastSyncedAtMillis))
                        stringResource(R.string.controls_last_synced, formatted)
                    } else {
                        stringResource(R.string.controls_never_synced)
                    }
                    Text(
                        text = "$syncedLabel · ${stringResource(R.string.controls_cache_size, cacheSizeLabel)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSaveOffline,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_offline_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DownloadForOffline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_save_offline),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onClearCache,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("clear_cache_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.action_clear_cache),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Recent Notification History (Room-backed)
            Surface(
                color = colorScheme.surfaceVariant,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_notif_history),
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (notificationLogs.isNotEmpty()) {
                            TextButton(
                                onClick = onClearHistory,
                                modifier = Modifier.testTag("clear_notif_history_button")
                            ) {
                                Text(stringResource(R.string.action_clear_history))
                            }
                        }
                    }

                    if (notificationLogs.isEmpty()) {
                        Text(
                            text = stringResource(R.string.notif_history_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    } else {
                        notificationLogs.take(5).forEachIndexed { index, item ->
                            if (index > 0) {
                                HorizontalDivider(color = colorScheme.outline.copy(alpha = 0.25f))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 5.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(colorScheme.primary)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val timeText = DateFormat.getTimeInstance(DateFormat.SHORT)
                                    .format(Date(item.createdAt))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = timeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = item.source,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavActionButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(tag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
