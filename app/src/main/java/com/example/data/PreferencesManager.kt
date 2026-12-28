package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cifraPrefsDataStore by preferencesDataStore(name = "cifrachat_ui_prefs")

class PreferencesManager(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")

    val themeMode: Flow<String> = context.applicationContext.cifraPrefsDataStore.data
        .map { prefs -> prefs[themeKey] ?: "system" }

    suspend fun setThemeMode(mode: String) {
        context.applicationContext.cifraPrefsDataStore.edit { prefs ->
            prefs[themeKey] = mode
        }
    }
}
