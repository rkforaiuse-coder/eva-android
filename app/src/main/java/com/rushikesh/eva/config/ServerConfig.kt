package com.rushikesh.eva.config

val AppBrandName: String
    get() = if (com.rushikesh.eva.BuildConfig.IS_GURU) "Guru" else "Eva"

val DefaultPersona: Persona
    get() = if (com.rushikesh.eva.BuildConfig.IS_GURU) Persona.GURU else Persona.EVA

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
    val autoSpeakOverlay: Boolean = false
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
    const val HONCHO_WORKSPACE = "hermes"
}
