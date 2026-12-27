package com.rushikesh.eva.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rushikesh.eva.config.AppSettings
import com.rushikesh.eva.config.Persona
import com.rushikesh.eva.config.ServerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.evaDataStore by preferencesDataStore(name = "eva_settings")

class SettingsStore(private val context: Context) {
    init {
        com.rushikesh.eva.network.EgAuth.init(context)
    }

    private object Keys {
        val WORKER_URL = stringPreferencesKey("worker_url")
        val HONCHO_URL = stringPreferencesKey("honcho_url")
        val LIVEKIT_URL = stringPreferencesKey("livekit_url")
        val EVA_VOICE = stringPreferencesKey("eva_voice")
        val GURU_VOICE = stringPreferencesKey("guru_voice")
        val AUTO_SPEAK_OVERLAY = booleanPreferencesKey("auto_speak_overlay")
        val API_TOKEN = stringPreferencesKey("api_token")
    }

    val settingsFlow: Flow<AppSettings> = context.evaDataStore.data.map { p ->
        AppSettings(
            workerBaseUrl = p[Keys.WORKER_URL] ?: ServerConfig.DEFAULT_WORKER_URL,
            honchoBaseUrl = p[Keys.HONCHO_URL] ?: ServerConfig.DEFAULT_HONCHO_URL,
            liveKitFallbackUrl = p[Keys.LIVEKIT_URL] ?: ServerConfig.DEFAULT_LIVEKIT_URL,
            evaVoice = p[Keys.EVA_VOICE] ?: Persona.EVA.defaultVoice,
            guruVoice = p[Keys.GURU_VOICE] ?: Persona.GURU.defaultVoice,
            autoSpeakOverlay = p[Keys.AUTO_SPEAK_OVERLAY] ?: false,
            apiToken = (p[Keys.API_TOKEN] ?: com.rushikesh.eva.network.EgAuth.apiToken).also {
                if (it.isNotBlank() && com.rushikesh.eva.network.EgAuth.apiToken != it) {
                    com.rushikesh.eva.network.EgAuth.setToken(context, it)
                }
            }
        )
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun update(settings: AppSettings) {
        context.evaDataStore.edit { p ->
            p[Keys.WORKER_URL] = settings.workerBaseUrl.trim().ifBlank { ServerConfig.DEFAULT_WORKER_URL }
            p[Keys.HONCHO_URL] = settings.honchoBaseUrl.trim().ifBlank { ServerConfig.DEFAULT_HONCHO_URL }
            p[Keys.LIVEKIT_URL] = settings.liveKitFallbackUrl.trim().ifBlank { ServerConfig.DEFAULT_LIVEKIT_URL }
            p[Keys.EVA_VOICE] = settings.evaVoice.trim().ifBlank { Persona.EVA.defaultVoice }
            p[Keys.GURU_VOICE] = settings.guruVoice.trim().ifBlank { Persona.GURU.defaultVoice }
            p[Keys.AUTO_SPEAK_OVERLAY] = settings.autoSpeakOverlay
            val cleanTok = settings.apiToken.trim()
            p[Keys.API_TOKEN] = cleanTok
            com.rushikesh.eva.network.EgAuth.setToken(context, cleanTok)
        }
    }
}
