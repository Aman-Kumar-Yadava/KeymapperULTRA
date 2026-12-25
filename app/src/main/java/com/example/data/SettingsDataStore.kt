package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppPreferences
import com.example.data.model.EnginePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "keyforge_prefs")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val ENGINE_PREFERENCE = stringPreferencesKey("engine_preference")
        val DEFAULT_OPACITY = floatPreferencesKey("default_opacity")
        val BUBBLE_SIZE = floatPreferencesKey("bubble_size_dp")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val TOUCH_RIPPLES = booleanPreferencesKey("show_touch_ripples")
        val AUTO_START_OVERLAY = booleanPreferencesKey("auto_start_overlay")
        val HIGH_POLLING = booleanPreferencesKey("high_polling_mode")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { prefs ->
        AppPreferences(
            setupCompleted = prefs[Keys.SETUP_COMPLETED] ?: false,
            enginePreference = runCatching {
                EnginePreference.valueOf(prefs[Keys.ENGINE_PREFERENCE] ?: EnginePreference.AUTO.name)
            }.getOrDefault(EnginePreference.AUTO),
            defaultOverlayOpacity = prefs[Keys.DEFAULT_OPACITY] ?: 0.72f,
            bubbleSizeDp = prefs[Keys.BUBBLE_SIZE] ?: 48f,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            showTouchRipples = prefs[Keys.TOUCH_RIPPLES] ?: true,
            autoStartOverlayOnLaunch = prefs[Keys.AUTO_START_OVERLAY] ?: true,
            highPollingMode = prefs[Keys.HIGH_POLLING] ?: true
        )
    }

    suspend fun setSetupCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.SETUP_COMPLETED] = completed }
    }

    suspend fun setEnginePreference(pref: EnginePreference) {
        context.dataStore.edit { it[Keys.ENGINE_PREFERENCE] = pref.name }
    }

    suspend fun setDefaultOpacity(opacity: Float) {
        context.dataStore.edit { it[Keys.DEFAULT_OPACITY] = opacity.coerceIn(0.15f, 1f) }
    }

    suspend fun setBubbleSize(sizeDp: Float) {
        context.dataStore.edit { it[Keys.BUBBLE_SIZE] = sizeDp.coerceIn(48f, 68f) }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setShowTouchRipples(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TOUCH_RIPPLES] = enabled }
    }

    suspend fun setAutoStartOverlay(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_START_OVERLAY] = enabled }
    }

    suspend fun setHighPollingMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HIGH_POLLING] = enabled }
    }
}
