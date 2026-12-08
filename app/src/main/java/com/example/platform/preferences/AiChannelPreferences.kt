package com.example.platform.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.platform.ai.AiChannelCodec
import com.example.platform.ai.AiChannelProfile
import com.example.platform.ai.AiChannelState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

// Stored strictly on-device in private app DataStore; never uploaded to Firestore or included in exports.
private val Context.aiChannelDataStore: DataStore<Preferences> by preferencesDataStore(name = "pocketforge_ai_channels")

class AiChannelPreferences(private val context: Context) {
    private val activeIdKey = stringPreferencesKey("active_ai_channel_id")
    private val channelsJsonKey = stringPreferencesKey("custom_ai_channels_json")

    val channelState: Flow<AiChannelState> = context.aiChannelDataStore.data.map { prefs ->
        val custom = AiChannelCodec.decodeChannels(prefs[channelsJsonKey])
        val savedId = prefs[activeIdKey] ?: AiChannelProfile.BUILTIN_FIREBASE_ID
        val validActiveId = if (savedId == AiChannelProfile.BUILTIN_FIREBASE_ID || custom.any { it.id == savedId }) {
            savedId
        } else {
            AiChannelProfile.BUILTIN_FIREBASE_ID
        }
        AiChannelState(
            activeChannelId = validActiveId,
            customChannels = custom
        )
    }

    suspend fun currentActiveChannel(): AiChannelProfile =
        channelState.first().activeChannel

    suspend fun setActiveChannel(channelId: String) {
        context.aiChannelDataStore.edit { prefs ->
            prefs[activeIdKey] = channelId
        }
    }

    suspend fun upsertChannel(profile: AiChannelProfile, activate: Boolean = true) {
        if (profile.isBuiltIn) {
            if (activate) setActiveChannel(AiChannelProfile.BUILTIN_FIREBASE_ID)
            return
        }
        context.aiChannelDataStore.edit { prefs ->
            val current = AiChannelCodec.decodeChannels(prefs[channelsJsonKey]).toMutableList()
            val idx = current.indexOfFirst { it.id == profile.id }
            if (idx >= 0) {
                current[idx] = profile
            } else {
                current.add(profile)
            }
            prefs[channelsJsonKey] = AiChannelCodec.encodeChannels(current)
            if (activate) {
                prefs[activeIdKey] = profile.id
            }
        }
    }

    suspend fun deleteChannel(channelId: String) {
        if (channelId == AiChannelProfile.BUILTIN_FIREBASE_ID) return
        context.aiChannelDataStore.edit { prefs ->
            val updated = AiChannelCodec.decodeChannels(prefs[channelsJsonKey])
                .filterNot { it.id == channelId }
            prefs[channelsJsonKey] = AiChannelCodec.encodeChannels(updated)
            if (prefs[activeIdKey] == channelId) {
                prefs[activeIdKey] = AiChannelProfile.BUILTIN_FIREBASE_ID
            }
        }
    }
}
