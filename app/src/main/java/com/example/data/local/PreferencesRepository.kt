package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vpnPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "pao_tm_vpn_prefs")

class PreferencesRepository(private val context: Context) {

  private object Keys {
    val SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
    val LAST_SYNC_TIMESTAMP = longPreferencesKey("last_sync_timestamp")
  }

  val selectedServerId: Flow<String?> =
    context.vpnPrefsDataStore.data.map { prefs -> prefs[Keys.SELECTED_SERVER_ID] }

  val lastSyncTimestamp: Flow<Long?> =
    context.vpnPrefsDataStore.data.map { prefs -> prefs[Keys.LAST_SYNC_TIMESTAMP] }

  suspend fun setSelectedServerId(serverId: String?) {
    context.vpnPrefsDataStore.edit { prefs ->
      if (serverId == null) {
        prefs.remove(Keys.SELECTED_SERVER_ID)
      } else {
        prefs[Keys.SELECTED_SERVER_ID] = serverId
      }
    }
  }

  suspend fun setLastSyncTimestamp(timestamp: Long) {
    context.vpnPrefsDataStore.edit { prefs ->
      prefs[Keys.LAST_SYNC_TIMESTAMP] = timestamp
    }
  }
}
