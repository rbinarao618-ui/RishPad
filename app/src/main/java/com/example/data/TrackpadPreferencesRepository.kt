package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.uhid.InputSizePreset
import com.example.uhid.UhidBusType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.trackpadDataStore: DataStore<Preferences> by preferencesDataStore(name = "rishpad_prefs")

data class TrackpadSettings(
    val sensitivity: Float = 1.4f,
    val accelerationEnabled: Boolean = true,
    val naturalScroll: Boolean = false,
    val busType: UhidBusType = UhidBusType.BUS_VIRTUAL,
    val sizePreset: InputSizePreset = InputSizePreset.NORMAL_NATIVE,
    val syncNativeApiConfig: Boolean = true,
    val trackpadLongPressEnabled: Boolean = true,
    val twoClickSwipeEnabled: Boolean = true,
    val multiTouchModeEnabled: Boolean = false
)

class TrackpadPreferencesRepository(private val context: Context) {

    private object Keys {
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val ACCELERATION = booleanPreferencesKey("acceleration")
        val NATURAL_SCROLL = booleanPreferencesKey("natural_scroll")
        val BUS_TYPE = stringPreferencesKey("bus_type")
        val SIZE_PRESET = stringPreferencesKey("size_preset")
        val SYNC_NATIVE_API = booleanPreferencesKey("sync_native_api")
        val TRACKPAD_LONG_PRESS = booleanPreferencesKey("trackpad_long_press")
        val TWO_CLICK_SWIPE = booleanPreferencesKey("two_click_swipe")
        val MULTI_TOUCH_MODE = booleanPreferencesKey("multi_touch_mode")
    }

    val settingsFlow: Flow<TrackpadSettings> = context.trackpadDataStore.data.map { prefs ->
        val busName = prefs[Keys.BUS_TYPE] ?: UhidBusType.BUS_VIRTUAL.name
        val bus = runCatching { UhidBusType.valueOf(busName) }.getOrDefault(UhidBusType.BUS_VIRTUAL)
        val presetName = prefs[Keys.SIZE_PRESET] ?: InputSizePreset.NORMAL_NATIVE.name
        val preset = runCatching { InputSizePreset.valueOf(presetName) }.getOrDefault(InputSizePreset.NORMAL_NATIVE)
        TrackpadSettings(
            sensitivity = prefs[Keys.SENSITIVITY] ?: 1.4f,
            accelerationEnabled = prefs[Keys.ACCELERATION] ?: true,
            naturalScroll = prefs[Keys.NATURAL_SCROLL] ?: false,
            busType = bus,
            sizePreset = preset,
            syncNativeApiConfig = prefs[Keys.SYNC_NATIVE_API] ?: true,
            trackpadLongPressEnabled = prefs[Keys.TRACKPAD_LONG_PRESS] ?: true,
            twoClickSwipeEnabled = prefs[Keys.TWO_CLICK_SWIPE] ?: true,
            multiTouchModeEnabled = prefs[Keys.MULTI_TOUCH_MODE] ?: false
        )
    }

    suspend fun setSensitivity(value: Float) {
        context.trackpadDataStore.edit { it[Keys.SENSITIVITY] = value }
    }

    suspend fun setAcceleration(enabled: Boolean) {
        context.trackpadDataStore.edit { it[Keys.ACCELERATION] = enabled }
    }

    suspend fun setNaturalScroll(enabled: Boolean) {
        context.trackpadDataStore.edit { it[Keys.NATURAL_SCROLL] = enabled }
    }

    suspend fun setBusType(busType: UhidBusType) {
        context.trackpadDataStore.edit { it[Keys.BUS_TYPE] = busType.name }
    }

    suspend fun setSizePreset(preset: InputSizePreset) {
        context.trackpadDataStore.edit { it[Keys.SIZE_PRESET] = preset.name }
    }

    suspend fun setSyncNativeApiConfig(sync: Boolean) {
        context.trackpadDataStore.edit { it[Keys.SYNC_NATIVE_API] = sync }
    }

    suspend fun setTrackpadLongPressEnabled(enabled: Boolean) {
        context.trackpadDataStore.edit { it[Keys.TRACKPAD_LONG_PRESS] = enabled }
    }

    suspend fun setTwoClickSwipeEnabled(enabled: Boolean) {
        context.trackpadDataStore.edit { it[Keys.TWO_CLICK_SWIPE] = enabled }
    }

    suspend fun setMultiTouchModeEnabled(enabled: Boolean) {
        context.trackpadDataStore.edit { it[Keys.MULTI_TOUCH_MODE] = enabled }
    }
}
