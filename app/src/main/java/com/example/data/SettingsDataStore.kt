package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppPreferences
import com.example.data.model.EnginePreference
import com.example.engine.KeyLabelMapper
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
        val HIDE_POINTER_VIEW_MODE = booleanPreferencesKey("hide_pointer_view_mode")
        val MOUSE_TOGGLE_CODE = intPreferencesKey("mouse_toggle_key_code")
        val MOUSE_TOGGLE_LABEL = stringPreferencesKey("mouse_toggle_key_label")
        val ENABLE_EVDEV_CAPTURE = booleanPreferencesKey("enable_evdev_capture")
        val PREFERRED_KB = stringPreferencesKey("preferred_keyboard_descriptor")
        val PREFERRED_MOUSE = stringPreferencesKey("preferred_mouse_descriptor")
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
            highPollingMode = prefs[Keys.HIGH_POLLING] ?: true,
            hideMousePointerInViewMode = prefs[Keys.HIDE_POINTER_VIEW_MODE] ?: true,
            mouseModeToggleHotkeyCode = prefs[Keys.MOUSE_TOGGLE_CODE] ?: KeyLabelMapper.CODE_MOUSE_MIDDLE,
            mouseModeToggleHotkeyLabel = prefs[Keys.MOUSE_TOGGLE_LABEL] ?: "Mouse-M",
            enableEvdevCapture = prefs[Keys.ENABLE_EVDEV_CAPTURE] ?: true,
            preferredKeyboardDescriptor = prefs[Keys.PREFERRED_KB] ?: "",
            preferredMouseDescriptor = prefs[Keys.PREFERRED_MOUSE] ?: ""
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

    suspend fun setHideMousePointerInViewMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_POINTER_VIEW_MODE] = enabled }
    }

    suspend fun setMouseModeToggleHotkey(code: Int, label: String) {
        context.dataStore.edit {
            it[Keys.MOUSE_TOGGLE_CODE] = code
            it[Keys.MOUSE_TOGGLE_LABEL] = label
        }
    }

    suspend fun setEnableEvdevCapture(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ENABLE_EVDEV_CAPTURE] = enabled }
    }

    suspend fun setPreferredKeyboard(descriptor: String) {
        context.dataStore.edit { it[Keys.PREFERRED_KB] = descriptor }
    }

    suspend fun setPreferredMouse(descriptor: String) {
        context.dataStore.edit { it[Keys.PREFERRED_MOUSE] = descriptor }
    }
}
