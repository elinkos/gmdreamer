package com.example.platform.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.platform.ai.BuiltInGameSkills
import com.example.platform.ai.GameSkill
import com.example.platform.ai.GameSkillCodec
import com.example.platform.ai.GameSkillState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.gameSkillDataStore: DataStore<Preferences> by preferencesDataStore(name = "pocketforge_game_skills")

class GameSkillPreferences(private val context: Context) {
    private val enabledIdsKey = stringPreferencesKey("enabled_game_skill_ids")
    private val customSkillsKey = stringPreferencesKey("custom_game_skills_json")

    val skillState: Flow<GameSkillState> = context.gameSkillDataStore.data.map { prefs ->
        val custom = GameSkillCodec.decodeCustomSkills(prefs[customSkillsKey])
        val allValidIds = (BuiltInGameSkills.all + custom).map { it.id }.toSet()
        val storedEnabled = GameSkillCodec.decodeEnabledIds(prefs[enabledIdsKey])
        val enabled = (storedEnabled ?: BuiltInGameSkills.defaultEnabledIds).intersect(allValidIds)
        GameSkillState(
            enabledIds = enabled,
            customSkills = custom
        )
    }

    suspend fun currentActiveSkills(): List<GameSkill> =
        skillState.first().activeSkills

    suspend fun toggleSkill(skillId: String) {
        context.gameSkillDataStore.edit { prefs ->
            val current = GameSkillCodec.decodeEnabledIds(prefs[enabledIdsKey])
                ?: BuiltInGameSkills.defaultEnabledIds
            val next = if (skillId in current) current - skillId else current + skillId
            prefs[enabledIdsKey] = GameSkillCodec.encodeEnabledIds(next)
        }
    }

    suspend fun setEnabledSkills(skillIds: Set<String>) {
        context.gameSkillDataStore.edit { prefs ->
            prefs[enabledIdsKey] = GameSkillCodec.encodeEnabledIds(skillIds)
        }
    }

    suspend fun upsertCustomSkill(skill: GameSkill, autoEnable: Boolean = true) {
        if (skill.isBuiltIn) return
        context.gameSkillDataStore.edit { prefs ->
            val current = GameSkillCodec.decodeCustomSkills(prefs[customSkillsKey]).toMutableList()
            val idx = current.indexOfFirst { it.id == skill.id }
            if (idx >= 0) {
                current[idx] = skill
            } else {
                current.add(skill)
            }
            prefs[customSkillsKey] = GameSkillCodec.encodeCustomSkills(current)
            if (autoEnable) {
                val enabled = GameSkillCodec.decodeEnabledIds(prefs[enabledIdsKey])
                    ?: BuiltInGameSkills.defaultEnabledIds
                prefs[enabledIdsKey] = GameSkillCodec.encodeEnabledIds(enabled + skill.id)
            }
        }
    }

    suspend fun deleteCustomSkill(skillId: String) {
        context.gameSkillDataStore.edit { prefs ->
            val updated = GameSkillCodec.decodeCustomSkills(prefs[customSkillsKey])
                .filterNot { it.id == skillId }
            prefs[customSkillsKey] = GameSkillCodec.encodeCustomSkills(updated)
            val enabled = GameSkillCodec.decodeEnabledIds(prefs[enabledIdsKey])
                ?: BuiltInGameSkills.defaultEnabledIds
            prefs[enabledIdsKey] = GameSkillCodec.encodeEnabledIds(enabled - skillId)
        }
    }
}
