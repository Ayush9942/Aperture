package com.aperture.app.data.cloud

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.aperture.app.R
import com.aperture.app.data.local.LibraryItemEntity
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.data.repository.LibraryRepository
import com.aperture.app.data.repository.ProfileMutationEvent
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepository @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val libraryRepository: LibraryRepository,
    private val activeProfileStore: ActiveProfileStore,
) {
    companion object {
        const val MAX_PROFILES = 6
        private const val TAG = "AccountRepository"
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,128}$")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _sessionState = MutableStateFlow(AccountSessionState())
    val sessionState: StateFlow<AccountSessionState> = _sessionState.asStateFlow()

    private var accountListener: ListenerRegistration? = null
    private var profilesListener: ListenerRegistration? = null
    private var attachedUid: String? = null

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        if (user == null || user.uid.isBlank()) {
            detachListeners()
            activeProfileStore.setLocal()
            _sessionState.value = AccountSessionState()
        } else {
            val sanitizedPhoto = AvatarImageHelper.sanitizeRemotePhotoUrl(user.photoUrl?.toString())
            _sessionState.update { current ->
                current.copy(
                    signedIn = true,
                    uid = user.uid,
                    displayName = user.displayName?.trim().orEmpty().ifBlank { "Aperture User" },
                    email = user.email.orEmpty(),
                    googlePhotoUrl = sanitizedPhoto,
                    errorMessage = null,
                )
            }
            if (attachedUid != user.uid) {
                attachListeners(user.uid)
                scope.launch {
                    ensureAccountAndDefaultProfile(user)
                }
            }
        }
    }

    init {
        auth.addAuthStateListener(authListener)
        observeLocalProfileMutations()
    }

    private fun observeLocalProfileMutations() {
        scope.launch {
            libraryRepository.mutationEvents.collect { event ->
                val uid = auth.currentUser?.uid ?: return@collect
                val activeProfileId = _sessionState.value.activeProfileId
                if (activeProfileId.isBlank() || !SAFE_ID_REGEX.matches(uid) || !SAFE_ID_REGEX.matches(activeProfileId)) {
                    return@collect
                }
                val expectedKey = ActiveProfileStore.cloudKey(uid, activeProfileId)
                when (event) {
                    is ProfileMutationEvent.LibraryUpsert -> {
                        if (event.profileKey == expectedKey) {
                            pushSingleLibraryItem(uid, activeProfileId, event.item)
                        }
                    }
                    is ProfileMutationEvent.LibraryDelete -> {
                        if (event.profileKey == expectedKey) {
                            deleteSingleLibraryItem(uid, activeProfileId, event.subjectId)
                        }
                    }
                    is ProfileMutationEvent.ProgressUpsert -> {
                        if (event.profileKey == expectedKey) {
                            pushSingleProgressItem(uid, activeProfileId, event.progress)
                        }
                    }
                    is ProfileMutationEvent.HistoryCleared -> {
                        if (event.profileKey == expectedKey) {
                            clearCloudProgressForProfile(uid, activeProfileId)
                        }
                    }
                }
            }
        }
    }

    fun clearMessages() {
        _sessionState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    suspend fun signInWithGoogle(activityContext: Context): Result<Unit> {
        val activity = activityContext.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to open sign-in from this screen."))

        val webClientId = runCatching { appContext.getString(R.string.default_web_client_id) }.getOrNull()
        if (webClientId.isNullOrBlank()) {
            val msg = "Google Sign-In configuration is missing."
            _sessionState.update { it.copy(errorMessage = msg) }
            return Result.failure(IllegalStateException(msg))
        }

        _sessionState.update { it.copy(busy = true, errorMessage = null, statusMessage = null) }
        return try {
            val credentialManager = CredentialManager.create(activity)
            val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleOption)
                .build()

            val result = credentialManager.getCredential(
                context = activity,
                request = request,
            )
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
                val authResult = auth.signInWithCredential(firebaseCred).await()
                val user = authResult.user
                    ?: error("Google Sign-In completed without a user account.")

                val activeId = ensureAccountAndDefaultProfile(user)
                if (!activeId.isNullOrBlank()) {
                    activeProfileStore.setCloudProfile(user.uid, activeId)
                    syncProfile(user.uid, activeId)
                }
                _sessionState.update {
                    it.copy(
                        busy = false,
                        statusMessage = "Signed in as ${user.displayName ?: user.email ?: "Aperture User"}",
                        errorMessage = null,
                    )
                }
                Result.success(Unit)
            } else {
                error("Unexpected credential type received.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google sign-in cancelled by user", e)
            _sessionState.update { it.copy(busy = false) }
            Result.failure(e)
        } catch (e: CancellationException) {
            _sessionState.update { it.copy(busy = false) }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google sign-in failed", e)
            _sessionState.update {
                it.copy(
                    busy = false,
                    errorMessage = e.localizedMessage ?: "Sign-in failed. Please try again.",
                )
            }
            Result.failure(e)
        }
    }

    suspend fun signOut(activityContext: Context) {
        _sessionState.update { it.copy(busy = true, errorMessage = null, statusMessage = null) }
        withContext(NonCancellable) {
            detachListeners()
            activeProfileStore.setLocal()
            runCatching {
                val credentialManager = CredentialManager.create(activityContext)
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }.onFailure { err ->
                Log.w(TAG, "clearCredentialState warning", err)
            }
            auth.signOut()
            _sessionState.value = AccountSessionState(statusMessage = "Signed out")
        }
    }

    private fun attachListeners(uid: String) {
        detachListeners()
        if (uid.isBlank() || !SAFE_ID_REGEX.matches(uid)) return
        attachedUid = uid

        val userPath = "users/$uid"
        accountListener = firestore.collection("users").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    FirestoreErrorHandler.logNonFatal(error, OperationType.GET, userPath)
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    val account = snapshot.toUserAccountSafe()
                    var resolvedActiveId = ""
                    _sessionState.update { current ->
                        val nextActive = account.activeProfileId.takeIf { id ->
                            id.isNotBlank() && (current.profiles.isEmpty() || current.profiles.any { it.id == id })
                        } ?: current.activeProfileId.takeIf { id ->
                            current.profiles.any { it.id == id }
                        } ?: current.profiles.firstOrNull()?.id.orEmpty()
                        resolvedActiveId = nextActive
                        current.copy(
                            account = account,
                            activeProfileId = nextActive,
                        )
                    }
                    if (resolvedActiveId.isNotBlank()) {
                        activeProfileStore.setCloudProfile(uid, resolvedActiveId)
                    }
                }
            }

        val profilesPath = "users/$uid/profiles"
        profilesListener = firestore.collection("users").document(uid).collection("profiles")
            .addSnapshotListener { snapshots, error ->
                if (error != null) {
                    FirestoreErrorHandler.logNonFatal(error, OperationType.LIST, profilesPath)
                    return@addSnapshotListener
                }
                val list = snapshots?.documents
                    ?.map { it.toWatchProfileSafe() }
                    ?.sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
                    .orEmpty()

                var resolvedActive = ""
                _sessionState.update { current ->
                    resolvedActive = when {
                        current.activeProfileId.isNotBlank() && list.any { it.id == current.activeProfileId } ->
                            current.activeProfileId
                        current.account?.activeProfileId?.isNotBlank() == true &&
                            list.any { it.id == current.account.activeProfileId } ->
                            current.account.activeProfileId
                        else -> list.firstOrNull()?.id.orEmpty()
                    }
                    current.copy(
                        profiles = list,
                        activeProfileId = resolvedActive,
                    )
                }
                if (resolvedActive.isNotBlank()) {
                    activeProfileStore.setCloudProfile(uid, resolvedActive)
                }
            }
    }

    private fun detachListeners() {
        accountListener?.remove()
        accountListener = null
        profilesListener?.remove()
        profilesListener = null
        attachedUid = null
    }

    private suspend fun ensureAccountAndDefaultProfile(user: FirebaseUser): String? {
        val uid = user.uid
        if (uid.isBlank() || !SAFE_ID_REGEX.matches(uid)) return null

        val userRef = firestore.collection("users").document(uid)
        val userPath = "users/$uid"
        val displayName = user.displayName?.trim().orEmpty().take(80).ifBlank { "Aperture User" }
        val photoUrl = AvatarImageHelper.sanitizeRemotePhotoUrl(user.photoUrl?.toString())

        return try {
            val userSnap = userRef.get().await()
            if (!userSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "photoUrl" to photoUrl,
                    "activeProfileId" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                userRef.set(payload).await()
            } else {
                val existing = userSnap.toUserAccountSafe()
                if (existing.displayName != displayName || (photoUrl.isNotBlank() && existing.photoUrl.isBlank())) {
                    val updates = mutableMapOf<String, Any>(
                        "displayName" to displayName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (photoUrl.isNotBlank() && existing.photoUrl.isBlank()) {
                        updates["photoUrl"] = photoUrl
                    }
                    userRef.update(updates).await()
                }
            }

            val profilesCol = userRef.collection("profiles")
            val existingProfiles = profilesCol.get().await()
            val resolvedProfileId = if (existingProfiles.isEmpty) {
                val defaultProfileId = "main"
                val firstName = displayName.substringBefore(' ').take(30).ifBlank { "Main" }
                val profilePayload = mapOf(
                    "userId" to uid,
                    "name" to firstName,
                    "avatarData" to photoUrl,
                    "accentColorHex" to ProfileAccentColors.palette.first(),
                    "kidsProfile" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                profilesCol.document(defaultProfileId).set(profilePayload).await()
                userRef.update(
                    mapOf(
                        "activeProfileId" to defaultProfileId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                defaultProfileId
            } else {
                val userAfter = userRef.get().await().toUserAccountSafe()
                val validIds = existingProfiles.documents.map { it.id }
                if (userAfter.activeProfileId.isBlank() || userAfter.activeProfileId !in validIds) {
                    val fallbackId = validIds.first()
                    userRef.update(
                        mapOf(
                            "activeProfileId" to fallbackId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                    fallbackId
                } else {
                    userAfter.activeProfileId
                }
            }

            activeProfileStore.setCloudProfile(uid, resolvedProfileId)
            _sessionState.update { it.copy(activeProfileId = resolvedProfileId) }
            resolvedProfileId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.WRITE, userPath)
            _sessionState.update {
                it.copy(errorMessage = e.localizedMessage ?: "Failed to initialize cloud profile.")
            }
            null
        }
    }

    suspend fun createProfile(
        name: String,
        avatarData: String,
        accentColorHex: String,
        kidsProfile: Boolean,
    ): Result<WatchProfile> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = name.trim().take(30)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Profile name is required"))
        if (_sessionState.value.profiles.size >= MAX_PROFILES) {
            return Result.failure(IllegalStateException("You can create up to $MAX_PROFILES profiles."))
        }

        val cleanAvatar = sanitizeAvatarInput(avatarData)
        val cleanColor = accentColorHex.trim().take(16).ifBlank { ProfileAccentColors.palette.first() }
        val profileId = "p_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$uid/profiles/$profileId"

        _sessionState.update { it.copy(busy = true, errorMessage = null) }
        return try {
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "avatarData" to cleanAvatar,
                "accentColorHex" to cleanColor,
                "kidsProfile" to kidsProfile,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val userRef = firestore.collection("users").document(uid)
            userRef.collection("profiles").document(profileId).set(payload).await()
            userRef.update(
                mapOf(
                    "activeProfileId" to profileId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            val created = WatchProfile(
                id = profileId,
                userId = uid,
                name = cleanName,
                avatarData = cleanAvatar,
                accentColorHex = cleanColor,
                kidsProfile = kidsProfile,
            )
            // Switch active partition to the brand-new profile so it starts completely empty & fresh
            activeProfileStore.setCloudProfile(uid, profileId)
            _sessionState.update { current ->
                val merged = (current.profiles.filterNot { it.id == profileId } + created)
                current.copy(
                    busy = false,
                    profiles = merged,
                    activeProfileId = profileId,
                    statusMessage = "Profile \"$cleanName\" created — fresh start ready",
                )
            }
            Result.success(created)
        } catch (e: CancellationException) {
            _sessionState.update { it.copy(busy = false) }
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.CREATE, path)
            val msg = friendlyErrorMessage(e, "Failed to create profile.")
            _sessionState.update { it.copy(busy = false, errorMessage = msg) }
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun updateProfile(
        profile: WatchProfile,
        name: String,
        avatarData: String,
        accentColorHex: String,
        kidsProfile: Boolean,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (profile.id.isBlank() || !SAFE_ID_REGEX.matches(profile.id)) {
            return Result.failure(IllegalArgumentException("Invalid profile ID"))
        }
        val cleanName = name.trim().take(30)
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Profile name is required"))

        val cleanAvatar = sanitizeAvatarInput(avatarData)
        val cleanColor = accentColorHex.trim().take(16).ifBlank { ProfileAccentColors.palette.first() }
        val path = "users/$uid/profiles/${profile.id}"

        _sessionState.update { it.copy(busy = true, errorMessage = null) }
        return try {
            val updates = mapOf(
                "name" to cleanName,
                "avatarData" to cleanAvatar,
                "accentColorHex" to cleanColor,
                "kidsProfile" to kidsProfile,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            firestore.collection("users").document(uid)
                .collection("profiles").document(profile.id)
                .update(updates)
                .await()

            _sessionState.update { current ->
                val updatedList = current.profiles.map {
                    if (it.id == profile.id) {
                        it.copy(
                            name = cleanName,
                            avatarData = cleanAvatar,
                            accentColorHex = cleanColor,
                            kidsProfile = kidsProfile,
                        )
                    } else {
                        it
                    }
                }
                current.copy(
                    busy = false,
                    profiles = updatedList,
                    statusMessage = "Profile updated",
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            _sessionState.update { it.copy(busy = false) }
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.UPDATE, path)
            val msg = friendlyErrorMessage(e, "Failed to update profile.")
            _sessionState.update { it.copy(busy = false, errorMessage = msg) }
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun deleteProfile(profileId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val currentProfiles = _sessionState.value.profiles
        if (currentProfiles.size <= 1) {
            val msg = "You must keep at least one watching profile."
            _sessionState.update { it.copy(errorMessage = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        val remaining = currentProfiles.filterNot { it.id == profileId }
        val path = "users/$uid/profiles/$profileId"

        _sessionState.update { it.copy(busy = true, errorMessage = null) }
        return try {
            val userRef = firestore.collection("users").document(uid)
            val nextActiveId = if (_sessionState.value.activeProfileId == profileId && remaining.isNotEmpty()) {
                val id = remaining.first().id
                userRef.update(
                    mapOf(
                        "activeProfileId" to id,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                activeProfileStore.setCloudProfile(uid, id)
                id
            } else {
                _sessionState.value.activeProfileId
            }
            userRef.collection("profiles").document(profileId).delete().await()
            libraryRepository.clearLocalDataForProfile(ActiveProfileStore.cloudKey(uid, profileId))
            _sessionState.update {
                it.copy(
                    busy = false,
                    profiles = remaining,
                    activeProfileId = nextActiveId,
                    statusMessage = "Profile deleted",
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            _sessionState.update { it.copy(busy = false) }
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.DELETE, path)
            val msg = friendlyErrorMessage(e, "Failed to delete profile.")
            _sessionState.update { it.copy(busy = false, errorMessage = msg) }
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun selectActiveProfile(profileId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (profileId.isBlank() || !SAFE_ID_REGEX.matches(profileId)) {
            return Result.failure(IllegalArgumentException("Invalid profile ID"))
        }
        val path = "users/$uid"
        // Switch local Room partition FIRST so the new profile immediately sees ONLY its own data
        activeProfileStore.setCloudProfile(uid, profileId)
        _sessionState.update { it.copy(activeProfileId = profileId, errorMessage = null) }
        return try {
            firestore.collection("users").document(uid).update(
                mapOf(
                    "activeProfileId" to profileId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            syncProfile(uid, profileId)
            val name = _sessionState.value.profiles.firstOrNull { it.id == profileId }?.name
            _sessionState.update {
                it.copy(statusMessage = if (name != null) "Switched to $name" else "Profile switched")
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.UPDATE, path)
            _sessionState.update {
                it.copy(errorMessage = friendlyErrorMessage(e, "Failed to switch profile."))
            }
            Result.failure(e)
        }
    }

    suspend fun syncNow(): Result<String> {
        val uid = auth.currentUser?.uid
        val profileId = _sessionState.value.activeProfileId.ifBlank {
            _sessionState.value.profiles.firstOrNull()?.id.orEmpty()
        }
        if (uid.isNullOrBlank() || !SAFE_ID_REGEX.matches(uid)) {
            return Result.failure(IllegalStateException("Sign in to sync your data."))
        }
        if (profileId.isBlank() || !SAFE_ID_REGEX.matches(profileId)) {
            return Result.failure(IllegalStateException("No active profile found."))
        }
        return syncProfile(uid, profileId)
    }

    private suspend fun syncProfile(uid: String, profileId: String): Result<String> {
        val localProfileKey = ActiveProfileStore.cloudKey(uid, profileId)
        val basePath = "users/$uid/profiles/$profileId"
        _sessionState.update { it.copy(syncing = true, errorMessage = null) }
        return try {
            val profileRef = firestore.collection("users").document(uid)
                .collection("profiles").document(profileId)
            val libraryCol = profileRef.collection("library")
            val progressCol = profileRef.collection("progress")

            // 1. Sync Watchlist & Favorites strictly for this profile
            val remoteLibraryDocs = libraryCol.get().await().documents
            val remoteLibraryMap = remoteLibraryDocs.associateBy { it.id }
            val localLibrary = libraryRepository.getAllLibraryItemsForProfile(localProfileKey)
            var libraryCount = 0

            val localLibraryByDocId = localLibrary.associateBy { toSafeDocId(it.subjectId) }
            for ((docId, local) in localLibraryByDocId) {
                val remoteSnap = remoteLibraryMap[docId]
                val title = local.title.trim().take(200).ifBlank { "Untitled" }
                if (remoteSnap == null) {
                    val createMap = mapOf(
                        "userId" to uid,
                        "profileId" to profileId,
                        "subjectId" to local.subjectId.take(128),
                        "detailPath" to local.detailPath.take(300),
                        "title" to title,
                        "posterUrl" to local.posterUrl.take(1000),
                        "backdropUrl" to local.backdropUrl.take(1000),
                        "releaseYear" to local.releaseYear.take(20),
                        "rating" to local.rating.take(20),
                        "categoryValue" to local.categoryValue.coerceIn(0, 100),
                        "genresCsv" to local.genresCsv.take(500),
                        "inWatchlist" to local.inWatchlist,
                        "favorite" to local.isFavorite,
                        "addedAtMs" to local.addedAtMs.coerceAtLeast(0L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    libraryCol.document(docId).set(createMap).await()
                    libraryCount++
                } else {
                    val remote = remoteSnap.toCloudLibrarySafe()
                    if (local.addedAtMs > remote.addedAtMs) {
                        val updateMap = mapOf(
                            "detailPath" to local.detailPath.take(300),
                            "title" to title,
                            "posterUrl" to local.posterUrl.take(1000),
                            "backdropUrl" to local.backdropUrl.take(1000),
                            "releaseYear" to local.releaseYear.take(20),
                            "rating" to local.rating.take(20),
                            "categoryValue" to local.categoryValue.coerceIn(0, 100),
                            "genresCsv" to local.genresCsv.take(500),
                            "inWatchlist" to local.inWatchlist,
                            "favorite" to local.isFavorite,
                            "addedAtMs" to local.addedAtMs.coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                        libraryCol.document(docId).update(updateMap).await()
                        libraryCount++
                    }
                }
            }

            for (remoteSnap in remoteLibraryDocs) {
                val remote = remoteSnap.toCloudLibrarySafe()
                if (remote.subjectId.isNotBlank() && (remote.inWatchlist || remote.favorite)) {
                    libraryRepository.upsertCloudLibraryItem(
                        localProfileKey,
                        LibraryItemEntity(
                            subjectId = remote.subjectId,
                            detailPath = remote.detailPath,
                            title = remote.title,
                            posterUrl = remote.posterUrl,
                            backdropUrl = remote.backdropUrl,
                            releaseYear = remote.releaseYear,
                            rating = remote.rating,
                            categoryValue = remote.categoryValue,
                            genresCsv = remote.genresCsv,
                            inWatchlist = remote.inWatchlist,
                            isFavorite = remote.favorite,
                            addedAtMs = remote.addedAtMs,
                            profileId = localProfileKey,
                        ),
                    )
                    libraryCount++
                }
            }

            // 2. Sync Watch Progress / Continue Watching strictly for this profile
            val remoteProgressDocs = progressCol.get().await().documents
            val remoteProgressMap = remoteProgressDocs.associateBy { it.id }
            val localProgress = libraryRepository.getAllWatchHistoryForProfile(localProfileKey)
            var progressCount = 0

            val localProgressByDocId = localProgress.associateBy { toSafeDocId(it.key) }
            for ((docId, local) in localProgressByDocId) {
                val remoteSnap = remoteProgressMap[docId]
                val title = local.title.trim().take(200).ifBlank { "Untitled" }
                if (remoteSnap == null) {
                    val createMap = mapOf(
                        "userId" to uid,
                        "profileId" to profileId,
                        "progressKey" to local.key.take(160),
                        "subjectId" to local.subjectId.take(128),
                        "detailPath" to local.detailPath.take(300),
                        "title" to title,
                        "posterUrl" to local.posterUrl.take(1000),
                        "backdropUrl" to local.backdropUrl.take(1000),
                        "categoryValue" to local.categoryValue.coerceIn(0, 100),
                        "season" to local.season.coerceIn(0, 500),
                        "episode" to local.episode.coerceIn(0, 5000),
                        "positionMs" to local.positionMs.coerceAtLeast(0L),
                        "durationMs" to local.durationMs.coerceAtLeast(0L),
                        "lastWatchedAtMs" to local.lastWatchedAtMs.coerceAtLeast(0L),
                        "completed" to local.completed,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    progressCol.document(docId).set(createMap).await()
                    progressCount++
                } else {
                    val remote = remoteSnap.toCloudProgressSafe()
                    if (local.lastWatchedAtMs > remote.lastWatchedAtMs) {
                        val updateMap = mapOf(
                            "detailPath" to local.detailPath.take(300),
                            "title" to title,
                            "posterUrl" to local.posterUrl.take(1000),
                            "backdropUrl" to local.backdropUrl.take(1000),
                            "categoryValue" to local.categoryValue.coerceIn(0, 100),
                            "season" to local.season.coerceIn(0, 500),
                            "episode" to local.episode.coerceIn(0, 5000),
                            "positionMs" to local.positionMs.coerceAtLeast(0L),
                            "durationMs" to local.durationMs.coerceAtLeast(0L),
                            "lastWatchedAtMs" to local.lastWatchedAtMs.coerceAtLeast(0L),
                            "completed" to local.completed,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                        progressCol.document(docId).update(updateMap).await()
                        progressCount++
                    }
                }
            }

            for (remoteSnap in remoteProgressDocs) {
                val remote = remoteSnap.toCloudProgressSafe()
                if (remote.progressKey.isNotBlank() && remote.subjectId.isNotBlank()) {
                    libraryRepository.upsertCloudProgress(
                        localProfileKey,
                        WatchProgressEntity(
                            key = remote.progressKey,
                            subjectId = remote.subjectId,
                            detailPath = remote.detailPath,
                            title = remote.title,
                            posterUrl = remote.posterUrl,
                            backdropUrl = remote.backdropUrl,
                            categoryValue = remote.categoryValue,
                            season = remote.season,
                            episode = remote.episode,
                            positionMs = remote.positionMs,
                            durationMs = remote.durationMs,
                            lastWatchedAtMs = remote.lastWatchedAtMs,
                            completed = remote.completed,
                            profileId = localProfileKey,
                        ),
                    )
                    progressCount++
                }
            }

            val summary = "Synced • $libraryCount saved, $progressCount watched"
            _sessionState.update { it.copy(syncing = false, statusMessage = summary, errorMessage = null) }
            Result.success(summary)
        } catch (e: CancellationException) {
            _sessionState.update { it.copy(syncing = false) }
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.WRITE, basePath)
            _sessionState.update {
                it.copy(
                    syncing = false,
                    errorMessage = friendlyErrorMessage(e, "Cloud sync failed."),
                )
            }
            Result.failure(e)
        }
    }

    private suspend fun pushSingleLibraryItem(uid: String, profileId: String, local: LibraryItemEntity) {
        val docId = toSafeDocId(local.subjectId)
        val path = "users/$uid/profiles/$profileId/library/$docId"
        val docRef = firestore.collection("users").document(uid)
            .collection("profiles").document(profileId)
            .collection("library").document(docId)
        val title = local.title.trim().take(200).ifBlank { "Untitled" }
        try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to profileId,
                        "subjectId" to local.subjectId.take(128),
                        "detailPath" to local.detailPath.take(300),
                        "title" to title,
                        "posterUrl" to local.posterUrl.take(1000),
                        "backdropUrl" to local.backdropUrl.take(1000),
                        "releaseYear" to local.releaseYear.take(20),
                        "rating" to local.rating.take(20),
                        "categoryValue" to local.categoryValue.coerceIn(0, 100),
                        "genresCsv" to local.genresCsv.take(500),
                        "inWatchlist" to local.inWatchlist,
                        "favorite" to local.isFavorite,
                        "addedAtMs" to local.addedAtMs.coerceAtLeast(0L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "detailPath" to local.detailPath.take(300),
                        "title" to title,
                        "posterUrl" to local.posterUrl.take(1000),
                        "backdropUrl" to local.backdropUrl.take(1000),
                        "releaseYear" to local.releaseYear.take(20),
                        "rating" to local.rating.take(20),
                        "categoryValue" to local.categoryValue.coerceIn(0, 100),
                        "genresCsv" to local.genresCsv.take(500),
                        "inWatchlist" to local.inWatchlist,
                        "favorite" to local.isFavorite,
                        "addedAtMs" to local.addedAtMs.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.WRITE, path)
        }
    }

    private suspend fun deleteSingleLibraryItem(uid: String, profileId: String, subjectId: String) {
        val docId = toSafeDocId(subjectId)
        val path = "users/$uid/profiles/$profileId/library/$docId"
        try {
            firestore.collection("users").document(uid)
                .collection("profiles").document(profileId)
                .collection("library").document(docId)
                .delete()
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.DELETE, path)
        }
    }

    private suspend fun pushSingleProgressItem(uid: String, profileId: String, local: WatchProgressEntity) {
        val docId = toSafeDocId(local.key)
        val path = "users/$uid/profiles/$profileId/progress/$docId"
        val docRef = firestore.collection("users").document(uid)
            .collection("profiles").document(profileId)
            .collection("progress").document(docId)
        val title = local.title.trim().take(200).ifBlank { "Untitled" }
        try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to profileId,
                        "progressKey" to local.key.take(160),
                        "subjectId" to local.subjectId.take(128),
                        "detailPath" to local.detailPath.take(300),
                        "title" to title,
                        "posterUrl" to local.posterUrl.take(1000),
                        "backdropUrl" to local.backdropUrl.take(1000),
                        "categoryValue" to local.categoryValue.coerceIn(0, 100),
                        "season" to local.season.coerceIn(0, 500),
                        "episode" to local.episode.coerceIn(0, 5000),
                        "positionMs" to local.positionMs.coerceAtLeast(0L),
                        "durationMs" to local.durationMs.coerceAtLeast(0L),
                        "lastWatchedAtMs" to local.lastWatchedAtMs.coerceAtLeast(0L),
                        "completed" to local.completed,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "detailPath" to local.detailPath.take(300),
                        "title" to title,
                        "posterUrl" to local.posterUrl.take(1000),
                        "backdropUrl" to local.backdropUrl.take(1000),
                        "categoryValue" to local.categoryValue.coerceIn(0, 100),
                        "season" to local.season.coerceIn(0, 500),
                        "episode" to local.episode.coerceIn(0, 5000),
                        "positionMs" to local.positionMs.coerceAtLeast(0L),
                        "durationMs" to local.durationMs.coerceAtLeast(0L),
                        "lastWatchedAtMs" to local.lastWatchedAtMs.coerceAtLeast(0L),
                        "completed" to local.completed,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.WRITE, path)
        }
    }

    private suspend fun clearCloudProgressForProfile(uid: String, profileId: String) {
        val path = "users/$uid/profiles/$profileId/progress"
        try {
            val col = firestore.collection("users").document(uid)
                .collection("profiles").document(profileId)
                .collection("progress")
            val docs = col.get().await().documents
            for (doc in docs) {
                doc.reference.delete().await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirestoreErrorHandler.logNonFatal(e, OperationType.DELETE, path)
        }
    }

    private fun friendlyErrorMessage(e: Exception, fallback: String): String {
        val msg = e.localizedMessage.orEmpty()
        return when {
            msg.contains("PERMISSION_DENIED", ignoreCase = true) ->
                "Upload rejected by Firestore security rules. Please try again."
            msg.contains("UNAVAILABLE", ignoreCase = true) ->
                "Network unavailable. Check your connection and try again."
            msg.isNotBlank() -> msg
            else -> fallback
        }
    }

    private fun sanitizeAvatarInput(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length <= 120_000 &&
            (trimmed.startsWith("https://") || AvatarImageHelper.isBase64DataUri(trimmed))
        ) {
            return trimmed
        }
        return ""
    }

    private fun toSafeDocId(raw: String): String {
        val trimmed = raw.trim()
        if (SAFE_ID_REGEX.matches(trimmed)) return trimmed
        val normalized = trimmed.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_')
        val hash = sha256Short(trimmed)
        val prefix = normalized.take(110).ifBlank { "item" }
        return "${prefix}_$hash".take(128)
    }

    private fun sha256Short(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return bytes.take(6).joinToString("") { "%02x".format(it) }
    }

    private fun DocumentSnapshot.toUserAccountSafe(): UserAccount = UserAccount(
        id = id,
        userId = getString("userId").orEmpty(),
        displayName = getString("displayName").orEmpty(),
        photoUrl = getString("photoUrl").orEmpty(),
        activeProfileId = getString("activeProfileId").orEmpty(),
        createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
    )

    private fun DocumentSnapshot.toWatchProfileSafe(): WatchProfile = WatchProfile(
        id = id,
        userId = getString("userId").orEmpty(),
        name = getString("name").orEmpty(),
        avatarData = getString("avatarData").orEmpty(),
        accentColorHex = getString("accentColorHex").orEmpty().ifBlank { ProfileAccentColors.palette.first() },
        kidsProfile = getBoolean("kidsProfile") ?: false,
        createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
    )

    private fun DocumentSnapshot.toCloudLibrarySafe(): CloudLibraryItem = CloudLibraryItem(
        id = id,
        userId = getString("userId").orEmpty(),
        profileId = getString("profileId").orEmpty(),
        subjectId = getString("subjectId").orEmpty(),
        detailPath = getString("detailPath").orEmpty(),
        title = getString("title").orEmpty(),
        posterUrl = getString("posterUrl").orEmpty(),
        backdropUrl = getString("backdropUrl").orEmpty(),
        releaseYear = getString("releaseYear").orEmpty(),
        rating = getString("rating").orEmpty(),
        categoryValue = (getLong("categoryValue") ?: 0L).toInt(),
        genresCsv = getString("genresCsv").orEmpty(),
        inWatchlist = getBoolean("inWatchlist") ?: false,
        favorite = getBoolean("favorite") ?: false,
        addedAtMs = getLong("addedAtMs") ?: 0L,
        createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
    )

    private fun DocumentSnapshot.toCloudProgressSafe(): CloudWatchProgress = CloudWatchProgress(
        id = id,
        userId = getString("userId").orEmpty(),
        profileId = getString("profileId").orEmpty(),
        progressKey = getString("progressKey").orEmpty(),
        subjectId = getString("subjectId").orEmpty(),
        detailPath = getString("detailPath").orEmpty(),
        title = getString("title").orEmpty(),
        posterUrl = getString("posterUrl").orEmpty(),
        backdropUrl = getString("backdropUrl").orEmpty(),
        categoryValue = (getLong("categoryValue") ?: 0L).toInt(),
        season = (getLong("season") ?: 0L).toInt(),
        episode = (getLong("episode") ?: 0L).toInt(),
        positionMs = getLong("positionMs") ?: 0L,
        durationMs = getLong("durationMs") ?: 0L,
        lastWatchedAtMs = getLong("lastWatchedAtMs") ?: 0L,
        completed = getBoolean("completed") ?: false,
        createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
    )
}

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
