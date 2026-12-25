package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.config.AppConfig
import com.example.model.AppLanguage
import com.example.model.AppSettings
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "giti_app_settings"
)

class SettingsStore(private val context: Context) {

    private val keyLanguage = stringPreferencesKey("language")
    private val keyThemeMode = stringPreferencesKey("theme_mode")
    private val keyOAuthProxyUrl = stringPreferencesKey("oauth_proxy_url")

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val lang = when (prefs[keyLanguage]) {
            AppLanguage.EN.code -> AppLanguage.EN
            else -> AppLanguage.AR
        }
        val theme = when (prefs[keyThemeMode]) {
            ThemeMode.LIGHT.code -> ThemeMode.LIGHT
            ThemeMode.SYSTEM.code -> ThemeMode.SYSTEM
            else -> ThemeMode.DARK
        }
        val proxy = prefs[keyOAuthProxyUrl]?.takeIf { it.isNotBlank() }
            ?: AppConfig.DEFAULT_OAUTH_PROXY_URL
        AppSettings(
            language = lang,
            themeMode = theme,
            oauthProxyUrl = proxy
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { it[keyLanguage] = language.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[keyThemeMode] = mode.code }
    }

    suspend fun setOAuthProxyUrl(url: String) {
        context.settingsDataStore.edit { it[keyOAuthProxyUrl] = url.trim() }
    }
}
