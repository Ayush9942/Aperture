package com.aperture.app.ui.navigation

import com.aperture.app.ui.screens.details.PlaybackLaunchPayload
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackSessionHolder @Inject constructor() {
    @Volatile
    var currentPayload: PlaybackLaunchPayload? = null
}
