package com.rushikesh.eva.config

import android.content.Context
import androidx.compose.runtime.mutableStateOf

object PersonaManager {
    private const val PREFS = "eg_persona_prefs"
    private const val KEY_ACTIVE = "active_persona"

    @Volatile
    private var initialized = false
    private val _active = mutableStateOf(Persona.GURU)

    val active: Persona
        get() = _active.value

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val saved = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE, Persona.GURU.id)
        _active.value = Persona.fromId(saved)
    }

    fun set(context: Context, persona: Persona) {
        initialized = true
        _active.value = persona
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE, persona.id)
            .apply()
    }
}

val AppBrandName: String
    get() = PersonaManager.active.displayName

val DefaultPersona: Persona
    get() = PersonaManager.active

val IsGuruActive: Boolean
    get() = PersonaManager.active == Persona.GURU

enum class Persona(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val defaultVoice: String,
    val roomName: String,
    val honchoSessionId: String,
    val userPeer: String,
    val aiPeer: String
) {
    EVA(
        id = "eva",
        displayName = "Eva",
        subtitle = "Your AI Companion",
        defaultVoice = "Aoede",
        roomName = "eva-live-call",
        honchoSessionId = "d4bc61e0bbad",
        userPeer = "rushikesh",
        aiPeer = "eva"
    ),
    GURU(
        id = "guru",
        displayName = "Guru",
        subtitle = "Chief of Staff",
        defaultVoice = "Charon",
        roomName = "guru-live-call",
        honchoSessionId = "guru_voice_session",
        userPeer = "rushikesh_guru",
        aiPeer = "guru"
    );

    companion object {
        fun fromId(id: String?): Persona = if (id == "guru") GURU else EVA
    }
}

data class AppSettings(
    val workerBaseUrl: String = ServerConfig.DEFAULT_WORKER_URL,
    val honchoBaseUrl: String = ServerConfig.DEFAULT_HONCHO_URL,
    val liveKitFallbackUrl: String = ServerConfig.DEFAULT_LIVEKIT_URL,
    val evaVoice: String = Persona.EVA.defaultVoice,
    val guruVoice: String = Persona.GURU.defaultVoice,
    val autoSpeakOverlay: Boolean = false,
    val apiToken: String = ""
) {
    fun voiceFor(persona: Persona): String =
        if (persona == Persona.GURU) guruVoice.ifBlank { Persona.GURU.defaultVoice }
        else evaVoice.ifBlank { Persona.EVA.defaultVoice }

    fun cleanWorkerUrl(): String = workerBaseUrl.trim().trimEnd('/')
    fun cleanHonchoUrl(): String = honchoBaseUrl.trim().trimEnd('/')
}

object ServerConfig {
    const val DEFAULT_WORKER_URL = "https://instance-20261202-0924.tailcfbd27.ts.net:10000"
    const val DEFAULT_HONCHO_URL = "http://100.83.44.85:8000"
    const val DEFAULT_LIVEKIT_URL = "wss://instance-20261202-0924.tailcfbd27.ts.net:8443"
    const val PUBLIC_WORKER_URL = "https://eg-rushi.duckdns.org"
    const val PUBLIC_HONCHO_URL = "https://eg-rushi.duckdns.org/honcho"
    const val PUBLIC_LIVEKIT_URL = "wss://eg-rushi.duckdns.org"
    const val HONCHO_WORKSPACE = "hermes"
}
