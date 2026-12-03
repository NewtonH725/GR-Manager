package com.grmanager.storage

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "gr_manager_prefs")

data class UserSettings(
    val wifiSsid: String = "RICOH_GR",
    val wifiPassphrase: String = "",
    val highIsoThreshold: Int = 3200, // 0 = Off
    val safTreeUri: String? = null,
    val activeGpxName: String? = null,
    val cameraClockOffsetMinutes: Int = 0
)

class CredentialsStore(private val context: Context) {

    private object Keys {
        val SSID = stringPreferencesKey("wifi_ssid")
        val PASSPHRASE = stringPreferencesKey("wifi_passphrase")
        val HIGH_ISO_THRESHOLD = intPreferencesKey("high_iso_threshold")
        val SAF_TREE_URI = stringPreferencesKey("saf_tree_uri")
        val ACTIVE_GPX_NAME = stringPreferencesKey("active_gpx_name")
        val CAMERA_CLOCK_OFFSET_MIN = intPreferencesKey("camera_clock_offset_min")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            wifiSsid = prefs[Keys.SSID] ?: "RICOH_GR",
            wifiPassphrase = prefs[Keys.PASSPHRASE] ?: "",
            highIsoThreshold = prefs[Keys.HIGH_ISO_THRESHOLD] ?: 3200,
            safTreeUri = prefs[Keys.SAF_TREE_URI],
            activeGpxName = prefs[Keys.ACTIVE_GPX_NAME],
            cameraClockOffsetMinutes = prefs[Keys.CAMERA_CLOCK_OFFSET_MIN] ?: 0
        )
    }

    suspend fun saveWifiCredentials(ssid: String, passphrase: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SSID] = ssid.trim()
            prefs[Keys.PASSPHRASE] = passphrase
        }
    }

    suspend fun saveHighIsoThreshold(threshold: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.HIGH_ISO_THRESHOLD] = threshold
        }
    }

    suspend fun saveSafTreeUri(uriString: String?) {
        context.dataStore.edit { prefs ->
            if (uriString == null) prefs.remove(Keys.SAF_TREE_URI)
            else prefs[Keys.SAF_TREE_URI] = uriString
        }
    }

    suspend fun saveActiveGpxName(name: String?) {
        context.dataStore.edit { prefs ->
            if (name == null) prefs.remove(Keys.ACTIVE_GPX_NAME)
            else prefs[Keys.ACTIVE_GPX_NAME] = name
        }
    }

    suspend fun saveCameraClockOffsetMinutes(minutes: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CAMERA_CLOCK_OFFSET_MIN] = minutes
        }
    }
}
