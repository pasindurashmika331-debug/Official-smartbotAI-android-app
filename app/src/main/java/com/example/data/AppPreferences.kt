package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.smartBotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "smartbot_preferences"
)

data class UserSettings(
    val webAlertsEnabled: Boolean = true,
    val onlineSyncAlertsEnabled: Boolean = true,
    val remindersEnabled: Boolean = true,
    val reminderIntervalHours: Int = 24,
    val permissionPromptShown: Boolean = false,
    val lastSyncedAtMillis: Long = 0L,
    val lastSnapshotPath: String = "",
    val lastSnapshotTitle: String = ""
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val WEB_ALERTS_ENABLED = booleanPreferencesKey("web_alerts_enabled")
        val ONLINE_SYNC_ALERTS_ENABLED = booleanPreferencesKey("online_sync_alerts_enabled")
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val REMINDER_INTERVAL_HOURS = intPreferencesKey("reminder_interval_hours")
        val PERMISSION_PROMPT_SHOWN = booleanPreferencesKey("permission_prompt_shown")
        val LAST_SYNCED_AT_MILLIS = longPreferencesKey("last_synced_at_millis")
        val LAST_SNAPSHOT_PATH = stringPreferencesKey("last_snapshot_path")
        val LAST_SNAPSHOT_TITLE = stringPreferencesKey("last_snapshot_title")
    }

    val settingsFlow: Flow<UserSettings> = context.smartBotDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserSettings(
                webAlertsEnabled = prefs[Keys.WEB_ALERTS_ENABLED] ?: true,
                onlineSyncAlertsEnabled = prefs[Keys.ONLINE_SYNC_ALERTS_ENABLED] ?: true,
                remindersEnabled = prefs[Keys.REMINDERS_ENABLED] ?: true,
                reminderIntervalHours = prefs[Keys.REMINDER_INTERVAL_HOURS] ?: 24,
                permissionPromptShown = prefs[Keys.PERMISSION_PROMPT_SHOWN] ?: false,
                lastSyncedAtMillis = prefs[Keys.LAST_SYNCED_AT_MILLIS] ?: 0L,
                lastSnapshotPath = prefs[Keys.LAST_SNAPSHOT_PATH] ?: "",
                lastSnapshotTitle = prefs[Keys.LAST_SNAPSHOT_TITLE] ?: ""
            )
        }

    suspend fun getSettings(): UserSettings = settingsFlow.first()

    suspend fun setWebAlertsEnabled(enabled: Boolean) {
        context.smartBotDataStore.edit { it[Keys.WEB_ALERTS_ENABLED] = enabled }
    }

    suspend fun setOnlineSyncAlertsEnabled(enabled: Boolean) {
        context.smartBotDataStore.edit { it[Keys.ONLINE_SYNC_ALERTS_ENABLED] = enabled }
    }

    suspend fun setRemindersEnabled(enabled: Boolean) {
        context.smartBotDataStore.edit { it[Keys.REMINDERS_ENABLED] = enabled }
    }

    suspend fun setReminderIntervalHours(hours: Int) {
        context.smartBotDataStore.edit { it[Keys.REMINDER_INTERVAL_HOURS] = hours }
    }

    suspend fun markPermissionPromptShown() {
        context.smartBotDataStore.edit { it[Keys.PERMISSION_PROMPT_SHOWN] = true }
    }

    suspend fun recordSync(timestampMillis: Long) {
        context.smartBotDataStore.edit { it[Keys.LAST_SYNCED_AT_MILLIS] = timestampMillis }
    }

    suspend fun recordSnapshot(path: String, title: String, timestampMillis: Long) {
        context.smartBotDataStore.edit {
            it[Keys.LAST_SNAPSHOT_PATH] = path
            it[Keys.LAST_SNAPSHOT_TITLE] = title
            it[Keys.LAST_SYNCED_AT_MILLIS] = timestampMillis
        }
    }

    suspend fun clearSnapshotMetadata() {
        context.smartBotDataStore.edit {
            it[Keys.LAST_SNAPSHOT_PATH] = ""
            it[Keys.LAST_SNAPSHOT_TITLE] = ""
            it[Keys.LAST_SYNCED_AT_MILLIS] = 0L
        }
    }
}
