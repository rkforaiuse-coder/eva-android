package com.rushikesh.eva.network

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object ChatJobEventBus {
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 24)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun emitJobUpdate(jobId: String, sessionId: String) {
        _events.tryEmit(sessionId)
    }
}
