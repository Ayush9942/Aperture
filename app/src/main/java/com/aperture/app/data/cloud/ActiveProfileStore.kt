package com.aperture.app.data.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the active local Room partition key so every watching profile has its own
 * completely isolated Watchlist, Favorites, Continue Watching, Watch History, and Recent Searches.
 *
 * - Signed out: `"local"`
 * - Signed in:  `"$uid:$profileId"`
 */
@Singleton
class ActiveProfileStore @Inject constructor() {
    companion object {
        const val LOCAL_PROFILE_KEY = "local"

        fun cloudKey(uid: String, profileId: String): String = "$uid:$profileId"
    }

    private val _activeProfileKey = MutableStateFlow(LOCAL_PROFILE_KEY)
    val activeProfileKey: StateFlow<String> = _activeProfileKey.asStateFlow()

    fun currentKey(): String = _activeProfileKey.value

    fun setCloudProfile(uid: String, profileId: String) {
        if (uid.isNotBlank() && profileId.isNotBlank()) {
            _activeProfileKey.value = cloudKey(uid, profileId)
        } else {
            _activeProfileKey.value = LOCAL_PROFILE_KEY
        }
    }

    fun setLocal() {
        _activeProfileKey.value = LOCAL_PROFILE_KEY
    }
}
