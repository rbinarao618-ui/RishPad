package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.uhid.UhidBusType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.trackpadDataStore: DataStore<Preferences> by preferencesDataStore(name = "rishpad_prefs")

data class TrackpadSettings(
    val sensitivity: Float = 1.4f,
    val accelerationEnabled: Boolean = true,
    val naturalScroll: Boolean = false,
    val busType: UhidBusType = UhidBusType.BUS_VIRTUAL
)

class TrackpadPreferencesRepository(private val context: Context) {

    private object Keys {
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val ACCELERATION = booleanPreferencesKey("acceleration")
        val NATURAL_SCROLL = booleanPreferencesKey("natural_scroll")
        val BUS_TYPE = stringPreferencesKey("bus_type")
    }

    val settingsFlow: Flow<TrackpadSettings> = context.trackpadDataStore.data.map { prefs ->
        val busName = prefs[Keys.BUS_TYPE] ?: UhidBusType.BUS_VIRTUAL.name
        val bus = runCatching { UhidBusType.valueOf(busName) }.getOrDefault(UhidBusType.BUS_VIRTUAL)
        TrackpadSettings(
            sensitivity = prefs[Keys.SENSITIVITY] ?: 1.4f,
            accelerationEnabled = prefs[Keys.ACCELERATION] ?: true,
            naturalScroll = prefs[Keys.NATURAL_SCROLL] ?: false,
            busType = bus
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
}
