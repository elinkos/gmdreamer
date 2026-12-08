package com.example.platform.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "pocketforge_prefs")

enum class StudioThemeMode(val wireValue: String, val labelZh: String, val subtitleZh: String) {
    CRISP_LIGHT("crisp_light", "明晰工作室", "默认高清晰浅色，户外强光下依然锐利"),
    GEEK_DARK("geek_dark", "极客暗夜", "深邃碳黑画布配高饱和高亮，夜间专注首选"),
    MIDNIGHT_BLUE("midnight_blue", "深蓝工坊", "深海靛蓝配琥珀金点缀，专业护眼质感");

    companion object {
        fun fromWire(raw: String?): StudioThemeMode =
            entries.firstOrNull { it.wireValue == raw } ?: CRISP_LIGHT
    }
}

class ThemePreferences(private val context: Context) {
    private val themeKey = stringPreferencesKey("studio_theme_mode")

    val themeMode: Flow<StudioThemeMode> = context.studioDataStore.data.map { prefs ->
        StudioThemeMode.fromWire(prefs[themeKey])
    }

    suspend fun setThemeMode(mode: StudioThemeMode) {
        context.studioDataStore.edit { prefs ->
            prefs[themeKey] = mode.wireValue
        }
    }
}
