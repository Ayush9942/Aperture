package com.aperture.app.ui.navigation

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppLifecycleCoordinator @Inject constructor() {

    private val _reopenEvents = MutableSharedFlow<Long>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val reopenEvents: SharedFlow<Long> = _reopenEvents.asSharedFlow()

    fun notifyAppReopened() {
        _reopenEvents.tryEmit(System.currentTimeMillis())
    }
}
