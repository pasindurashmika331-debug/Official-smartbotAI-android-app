package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.smartBotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pr_smartbot_preferences"
)

data class UserSettings(
    val onlineSyncAlertsEnabled: Boolean = true,
    val remindersEnabled: Boolean = true,
    val reminderIntervalHours: Int = 24,
    val autoReadAloud: Boolean = false,
    val permissionPromptShown: Boolean = false
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val ONLINE_SYNC_ALERTS_ENABLED = booleanPreferencesKey("online_sync_alerts_enabled")
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val REMINDER_INTERVAL_HOURS = intPreferencesKey("reminder_interval_hours")
        val AUTO_READ_ALOUD = booleanPreferencesKey("auto_read_aloud")
        val PERMISSION_PROMPT_SHOWN = booleanPreferencesKey("permission_prompt_shown")
        val LAST_SIGNED_IN_UID = stringPreferencesKey("last_signed_in_uid")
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
                onlineSyncAlertsEnabled = prefs[Keys.ONLINE_SYNC_ALERTS_ENABLED] ?: true,
                remindersEnabled = prefs[Keys.REMINDERS_ENABLED] ?: true,
                reminderIntervalHours = prefs[Keys.REMINDER_INTERVAL_HOURS] ?: 24,
                autoReadAloud = prefs[Keys.AUTO_READ_ALOUD] ?: false,
                permissionPromptShown = prefs[Keys.PERMISSION_PROMPT_SHOWN] ?: false
            )
        }

    suspend fun getSettings(): UserSettings = settingsFlow.first()

    suspend fun getLastSignedInUid(): String? =
        context.smartBotDataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .first()[Keys.LAST_SIGNED_IN_UID]

    suspend fun setLastSignedInUid(uid: String) {
        context.smartBotDataStore.edit { it[Keys.LAST_SIGNED_IN_UID] = uid }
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

    suspend fun setAutoReadAloud(enabled: Boolean) {
        context.smartBotDataStore.edit { it[Keys.AUTO_READ_ALOUD] = enabled }
    }

    suspend fun markPermissionPromptShown() {
        context.smartBotDataStore.edit { it[Keys.PERMISSION_PROMPT_SHOWN] = true }
    }
}
