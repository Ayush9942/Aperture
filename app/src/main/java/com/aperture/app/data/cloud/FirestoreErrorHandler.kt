package com.aperture.app.data.cloud

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE,
}

object FirestoreErrorHandler {
    fun handleFirestoreError(
        exception: Throwable,
        operationType: OperationType,
        path: String?,
    ): Nothing {
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val providerArray = JSONArray().apply {
            currentUser?.providerData?.forEach { info ->
                put(
                    JSONObject().apply {
                        put("providerId", info.providerId)
                        put("email", info.email)
                    }
                )
            }
        }
        val authInfo = JSONObject().apply {
            put("userId", currentUser?.uid)
            put("email", currentUser?.email)
            put("emailVerified", currentUser?.isEmailVerified ?: false)
            put("providerInfo", providerArray)
        }
        val payload = JSONObject().apply {
            put("error", exception.message ?: exception.toString())
            put("operationType", operationType.name.lowercase())
            put("path", path)
            put("authInfo", authInfo)
        }
        Log.e("FirestoreError", payload.toString(), exception)
        throw exception
    }

    fun logNonFatal(
        exception: Throwable,
        operationType: OperationType,
        path: String?,
    ) {
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val authInfo = JSONObject().apply {
            put("userId", currentUser?.uid)
            put("email", currentUser?.email)
            put("emailVerified", currentUser?.isEmailVerified ?: false)
        }
        val payload = JSONObject().apply {
            put("error", exception.message ?: exception.toString())
            put("operationType", operationType.name.lowercase())
            put("path", path)
            put("authInfo", authInfo)
        }
        Log.e("FirestoreError", payload.toString(), exception)
    }
}
