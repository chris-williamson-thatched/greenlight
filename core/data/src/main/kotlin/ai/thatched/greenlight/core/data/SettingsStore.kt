package ai.thatched.greenlight.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Small user settings: dark theme and the last opened model. */
class SettingsStore(private val prefs: DataStore<Preferences>) {
    val darkTheme: Flow<Boolean> = prefs.data.map { it[DARK] ?: true }
    val lastAsset: Flow<String?> = prefs.data.map { it[LAST_ASSET] }

    suspend fun setDarkTheme(dark: Boolean) {
        prefs.edit { it[DARK] = dark }
    }

    suspend fun setLastAsset(path: String) {
        prefs.edit { it[LAST_ASSET] = path }
    }

    private companion object {
        val DARK = booleanPreferencesKey("dark_theme")
        val LAST_ASSET = stringPreferencesKey("last_asset")
    }
}
