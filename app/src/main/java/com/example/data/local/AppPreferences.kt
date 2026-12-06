package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.MouseInputMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.winDroidDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "windroid11_preferences",
)

data class UserSettings(
    val darkMode: Boolean = true,
    val activeVmId: Long = 1L,
    val mouseInputMode: MouseInputMode = MouseInputMode.TOUCHPAD,
    val keyboardOpacity: Float = 0.92f,
    val keyboardScale: Float = 1.0f,
    val autoLandscapeDisplay: Boolean = true,
    val firstRunSetupPrompted: Boolean = false,
    val qemuFirmwareVersion: String = "",
    val signInSkipped: Boolean = false,
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val ACTIVE_VM_ID = longPreferencesKey("active_vm_id")
        val MOUSE_MODE = stringPreferencesKey("mouse_input_mode")
        val KEYBOARD_OPACITY = floatPreferencesKey("keyboard_opacity")
        val KEYBOARD_SCALE = floatPreferencesKey("keyboard_scale")
        val AUTO_LANDSCAPE = booleanPreferencesKey("auto_landscape_display")
        val FIRST_RUN_SETUP_PROMPTED = booleanPreferencesKey("first_run_setup_prompted")
        val QEMU_FIRMWARE_VERSION = stringPreferencesKey("qemu_firmware_version")
        val SIGN_IN_SKIPPED = booleanPreferencesKey("sign_in_skipped")
    }

    val settingsFlow: Flow<UserSettings> = context.winDroidDataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs ->
            val modeName = prefs[Keys.MOUSE_MODE] ?: MouseInputMode.TOUCHPAD.name
            val mouseMode = runCatching { MouseInputMode.valueOf(modeName) }
                .getOrDefault(MouseInputMode.TOUCHPAD)
            UserSettings(
                darkMode = prefs[Keys.DARK_MODE] ?: true,
                activeVmId = prefs[Keys.ACTIVE_VM_ID] ?: 1L,
                mouseInputMode = mouseMode,
                keyboardOpacity = (prefs[Keys.KEYBOARD_OPACITY] ?: 0.92f).coerceIn(0.45f, 1.0f),
                keyboardScale = (prefs[Keys.KEYBOARD_SCALE] ?: 1.0f).coerceIn(0.75f, 1.25f),
                autoLandscapeDisplay = prefs[Keys.AUTO_LANDSCAPE] ?: true,
                firstRunSetupPrompted = prefs[Keys.FIRST_RUN_SETUP_PROMPTED] ?: false,
                qemuFirmwareVersion = prefs[Keys.QEMU_FIRMWARE_VERSION] ?: "",
                signInSkipped = prefs[Keys.SIGN_IN_SKIPPED] ?: false,
            )
        }

    suspend fun setDarkMode(enabled: Boolean) {
        context.winDroidDataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setActiveVmId(id: Long) {
        context.winDroidDataStore.edit { it[Keys.ACTIVE_VM_ID] = id }
    }

    suspend fun setMouseInputMode(mode: MouseInputMode) {
        context.winDroidDataStore.edit { it[Keys.MOUSE_MODE] = mode.name }
    }

    suspend fun setKeyboardOpacity(opacity: Float) {
        context.winDroidDataStore.edit { it[Keys.KEYBOARD_OPACITY] = opacity.coerceIn(0.45f, 1.0f) }
    }

    suspend fun setKeyboardScale(scale: Float) {
        context.winDroidDataStore.edit { it[Keys.KEYBOARD_SCALE] = scale.coerceIn(0.75f, 1.25f) }
    }

    suspend fun setAutoLandscapeDisplay(enabled: Boolean) {
        context.winDroidDataStore.edit { it[Keys.AUTO_LANDSCAPE] = enabled }
    }

    suspend fun setFirstRunSetupPrompted(prompted: Boolean) {
        context.winDroidDataStore.edit { it[Keys.FIRST_RUN_SETUP_PROMPTED] = prompted }
    }

    suspend fun setQemuFirmwareVersion(version: String) {
        context.winDroidDataStore.edit { it[Keys.QEMU_FIRMWARE_VERSION] = version }
    }

    suspend fun setSignInSkipped(skipped: Boolean) {
        context.winDroidDataStore.edit { it[Keys.SIGN_IN_SKIPPED] = skipped }
    }
}
