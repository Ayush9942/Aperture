package com.aperture.app.ui.screens.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aperture.app.data.cloud.AccountRepository
import com.aperture.app.data.cloud.AccountSessionState
import com.aperture.app.data.cloud.AvatarImageHelper
import com.aperture.app.data.cloud.ProfileAccentColors
import com.aperture.app.data.cloud.WatchProfile
import com.aperture.app.ui.components.GlassPanel
import com.aperture.app.ui.components.ProfileAvatar
import com.aperture.app.ui.theme.ApertureColors
import kotlinx.coroutines.launch

@Composable
fun AccountSection(
    session: AccountSessionState,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onSyncNow: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onCreateProfile: (
        name: String,
        avatarData: String,
        accentColorHex: String,
        kidsProfile: Boolean,
        onResult: (Result<WatchProfile>) -> Unit,
    ) -> Unit,
    onUpdateProfile: (
        profile: WatchProfile,
        name: String,
        avatarData: String,
        accentColorHex: String,
        kidsProfile: Boolean,
        onResult: (Result<Unit>) -> Unit,
    ) -> Unit,
    onDeleteProfile: (
        profileId: String,
        onResult: (Result<Unit>) -> Unit,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingProfile by remember { mutableStateOf<WatchProfile?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Account & Profiles",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = ApertureColors.TextSecondary,
            modifier = Modifier.padding(start = 4.dp),
        )

        GlassPanel(shape = RoundedCornerShape(18.dp)) {
            if (!session.signedIn) {
                SignedOutAccountCard(
                    busy = session.busy,
                    errorMessage = session.errorMessage,
                    statusMessage = session.statusMessage,
                    onSignInClick = onSignInClick,
                )
            } else {
                SignedInAccountCard(
                    session = session,
                    onSyncNow = onSyncNow,
                    onSignOutClick = onSignOutClick,
                    onSelectProfile = onSelectProfile,
                    onEditProfile = { editingProfile = it },
                    onAddProfileClick = { showCreateDialog = true },
                )
            }
        }
    }

    if (showCreateDialog) {
        ProfileEditorDialog(
            initialProfile = null,
            canDelete = false,
            onDismiss = { showCreateDialog = false },
            onSave = { name, avatarData, accentHex, kidsProfile, onDone ->
                onCreateProfile(name, avatarData, accentHex, kidsProfile) { result ->
                    onDone(result.exceptionOrNull()?.localizedMessage)
                    if (result.isSuccess) showCreateDialog = false
                }
            },
            onDelete = { _ -> },
        )
    }

    editingProfile?.let { profile ->
        ProfileEditorDialog(
            initialProfile = profile,
            canDelete = session.profiles.size > 1,
            onDismiss = { editingProfile = null },
            onSave = { name, avatarData, accentHex, kidsProfile, onDone ->
                onUpdateProfile(profile, name, avatarData, accentHex, kidsProfile) { result ->
                    onDone(result.exceptionOrNull()?.localizedMessage)
                    if (result.isSuccess) editingProfile = null
                }
            },
            onDelete = { onDone ->
                onDeleteProfile(profile.id) { result ->
                    onDone(result.exceptionOrNull()?.localizedMessage)
                    if (result.isSuccess) editingProfile = null
                }
            },
        )
    }
}

@Composable
private fun SignedOutAccountCard(
    busy: Boolean,
    errorMessage: String?,
    statusMessage: String?,
    onSignInClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(ApertureColors.CharcoalElevated)
                    .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = ApertureColors.AccentWhite,
                    modifier = Modifier.size(28.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Back Up Your Library",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ApertureColors.TextPrimary,
                )
                Text(
                    text = "Optional sign-in to keep separate watchlists, favorites, history, and profiles synced across devices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ApertureColors.TextTertiary,
                )
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = ApertureColors.ErrorRed,
            )
        } else if (!statusMessage.isNullOrBlank()) {
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = ApertureColors.TextSecondary,
            )
        }

        Button(
            onClick = onSignInClick,
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(
                containerColor = ApertureColors.AccentWhite,
                contentColor = ApertureColors.PureBlack,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("google_sign_in_button"),
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = ApertureColors.PureBlack,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(10.dp))
                Text("Signing in...", fontWeight = FontWeight.SemiBold)
            } else {
                Text("Continue with Google", fontWeight = FontWeight.SemiBold)
            }
        }

        Text(
            text = "Optional • Aperture works without an account on this device.",
            style = MaterialTheme.typography.labelSmall,
            color = ApertureColors.TextTertiary,
        )
    }
}

@Composable
private fun SignedInAccountCard(
    session: AccountSessionState,
    onSyncNow: () -> Unit,
    onSignOutClick: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onEditProfile: (WatchProfile) -> Unit,
    onAddProfileClick: () -> Unit,
) {
    val active = session.activeProfile
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Active profile summary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileAvatar(
                avatarData = session.effectiveAvatar,
                name = session.effectiveDisplayName,
                accentColorHex = session.effectiveAccentHex,
                size = 52.dp,
                showBorder = true,
                contentDescriptionText = "Active profile avatar",
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = session.effectiveDisplayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ApertureColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (active?.kidsProfile == true) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ApertureColors.CharcoalElevated,
                        ) {
                            Text(
                                text = "KIDS",
                                style = MaterialTheme.typography.labelSmall,
                                color = ApertureColors.AccentWhite,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = session.email.ifBlank { session.displayName },
                    style = MaterialTheme.typography.bodySmall,
                    color = ApertureColors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (active != null) {
                IconButton(
                    onClick = { onEditProfile(active) },
                    modifier = Modifier.testTag("edit_active_profile_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit active profile",
                        tint = ApertureColors.TextSecondary,
                    )
                }
            }
        }

        if (!session.errorMessage.isNullOrBlank()) {
            Text(
                text = session.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = ApertureColors.ErrorRed,
                modifier = Modifier.padding(horizontal = 14.dp),
            )
        } else if (!session.statusMessage.isNullOrBlank()) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = ApertureColors.TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = session.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = ApertureColors.TextSecondary,
                )
            }
        }

        // Actions row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onSyncNow,
                enabled = !session.syncing && !session.busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ApertureColors.AccentWhite,
                    contentColor = ApertureColors.PureBlack,
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("sync_now_button"),
            ) {
                if (session.syncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = ApertureColors.PureBlack,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.CloudSync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (session.syncing) "Syncing..." else "Sync Now",
                    fontWeight = FontWeight.SemiBold,
                )
            }
            OutlinedButton(
                onClick = onSignOutClick,
                enabled = !session.busy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("sign_out_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    tint = ApertureColors.TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Sign Out", color = ApertureColors.TextPrimary)
            }
        }

        HorizontalDivider(
            color = ApertureColors.GlassBorderSubtle,
            modifier = Modifier.padding(horizontal = 14.dp),
        )

        // Watching profiles switcher
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Watching Profiles",
                        style = MaterialTheme.typography.labelLarge,
                        color = ApertureColors.TextSecondary,
                    )
                    Text(
                        text = "Each profile has its own watchlist, favorites, history & searches",
                        style = MaterialTheme.typography.labelSmall,
                        color = ApertureColors.TextTertiary,
                    )
                }
                Text(
                    text = "${session.profiles.size}/${AccountRepository.MAX_PROFILES}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ApertureColors.TextTertiary,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                session.profiles.forEach { profile ->
                    val isSelected = profile.id == session.activeProfile?.id
                    Column(
                        modifier = Modifier
                            .width(68.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectProfile(profile.id) }
                            .padding(vertical = 4.dp)
                            .testTag("profile_chip_${profile.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            ProfileAvatar(
                                avatarData = profile.avatarData,
                                name = profile.name,
                                accentColorHex = profile.accentColorHex,
                                size = 50.dp,
                                showBorder = isSelected,
                                contentDescriptionText = "Profile ${profile.name}",
                            )
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(ApertureColors.AccentWhite)
                                        .border(1.dp, ApertureColors.PureBlack, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Active",
                                        tint = ApertureColors.PureBlack,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) ApertureColors.AccentWhite else ApertureColors.TextSecondary,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                if (session.profiles.size < AccountRepository.MAX_PROFILES) {
                    Column(
                        modifier = Modifier
                            .width(68.dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onAddProfileClick)
                            .padding(vertical = 4.dp)
                            .testTag("add_profile_button"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(ApertureColors.CharcoalElevated)
                                .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add profile",
                                tint = ApertureColors.AccentWhite,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Text(
                            text = "Add",
                            style = MaterialTheme.typography.labelSmall,
                            color = ApertureColors.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileEditorDialog(
    initialProfile: WatchProfile?,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        avatarData: String,
        accentColorHex: String,
        kidsProfile: Boolean,
        onDone: (errorMessage: String?) -> Unit,
    ) -> Unit,
    onDelete: (onDone: (errorMessage: String?) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val key = initialProfile?.id ?: "__new__"
    var name by remember(key) { mutableStateOf(initialProfile?.name.orEmpty()) }
    var avatarData by remember(key) { mutableStateOf(initialProfile?.avatarData.orEmpty()) }
    var accentHex by remember(key) {
        mutableStateOf(
            initialProfile?.accentColorHex?.takeIf { it.isNotBlank() }
                ?: ProfileAccentColors.palette.first()
        )
    }
    var kidsProfile by remember(key) { mutableStateOf(initialProfile?.kidsProfile ?: false) }
    var encodingPhoto by remember(key) { mutableStateOf(false) }
    var saving by remember(key) { mutableStateOf(false) }
    var photoHint by remember(key) { mutableStateOf<String?>(null) }
    var errorText by remember(key) { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            encodingPhoto = true
            errorText = null
            photoHint = "Preparing photo..."
            scope.launch {
                val res = AvatarImageHelper.encodePickerUriToDataUri(context, uri)
                encodingPhoto = false
                res.onSuccess { encoded ->
                    avatarData = encoded
                    val kb = AvatarImageHelper.estimatedKilobytes(encoded)
                    photoHint = "Photo ready (${kb} KB) — tap Save"
                }.onFailure { err ->
                    photoHint = null
                    errorText = err.localizedMessage ?: "Couldn't use this image."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = ApertureColors.CharcoalElevated,
        title = {
            Text(
                text = if (initialProfile == null) "Create Profile" else "Edit Profile",
                color = ApertureColors.TextPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ProfileAvatar(
                        avatarData = avatarData,
                        name = name.ifBlank { "A" },
                        accentColorHex = accentHex,
                        size = 76.dp,
                        showBorder = true,
                        contentDescriptionText = "Selected profile picture preview",
                    )
                    if (encodingPhoto || saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = ApertureColors.AccentWhite,
                            strokeWidth = 2.5.dp,
                        )
                    }
                }

                if (!photoHint.isNullOrBlank()) {
                    Text(
                        text = photoHint.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = ApertureColors.TextSecondary,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !encodingPhoto && !saving,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pick_profile_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            tint = ApertureColors.AccentWhite,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Choose Photo", color = ApertureColors.AccentWhite)
                    }
                    if (avatarData.isNotBlank()) {
                        TextButton(
                            enabled = !saving,
                            onClick = {
                                avatarData = ""
                                photoHint = "Photo removed — tap Save"
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Remove", color = ApertureColors.TextSecondary)
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 30) name = it },
                    label = { Text("Profile Name") },
                    enabled = !saving,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_name_input"),
                )

                // Accent colors
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProfileAccentColors.palette.forEach { hex ->
                        val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }
                            .getOrDefault(ApertureColors.AccentWhite)
                        val selected = hex.equals(accentHex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(color)
                                .then(
                                    if (selected) {
                                        Modifier
                                            .border(2.5.dp, ApertureColors.PureBlack, CircleShape)
                                            .border(1.dp, ApertureColors.AccentWhite, CircleShape)
                                    } else {
                                        Modifier.border(0.75.dp, ApertureColors.GlassBorder, CircleShape)
                                    }
                                )
                                .clickable(enabled = !saving) { accentHex = hex },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected color",
                                    tint = Color.Black,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(enabled = !saving) { kidsProfile = !kidsProfile },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "Kids Profile",
                            style = MaterialTheme.typography.titleSmall,
                            color = ApertureColors.TextPrimary,
                        )
                        Text(
                            text = "Marks this profile for younger viewers",
                            style = MaterialTheme.typography.labelSmall,
                            color = ApertureColors.TextTertiary,
                        )
                    }
                    Switch(
                        checked = kidsProfile,
                        enabled = !saving,
                        onCheckedChange = { kidsProfile = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ApertureColors.PureBlack,
                            checkedTrackColor = ApertureColors.AccentWhite,
                        ),
                    )
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ApertureColors.ErrorRed,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty() && !encodingPhoto && !saving,
                onClick = {
                    saving = true
                    errorText = null
                    onSave(name.trim(), avatarData, accentHex, kidsProfile) { err ->
                        saving = false
                        if (!err.isNullOrBlank()) errorText = err
                    }
                },
                modifier = Modifier.testTag("save_profile_button"),
            ) {
                Text(
                    text = if (saving) "Saving..." else "Save",
                    color = ApertureColors.AccentWhite,
                )
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (canDelete) {
                    IconButton(
                        enabled = !saving,
                        onClick = {
                            saving = true
                            errorText = null
                            onDelete { err ->
                                saving = false
                                if (!err.isNullOrBlank()) errorText = err
                            }
                        },
                        modifier = Modifier.testTag("delete_profile_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete profile",
                            tint = ApertureColors.ErrorRed,
                        )
                    }
                }
                TextButton(enabled = !saving, onClick = onDismiss) {
                    Text("Cancel", color = ApertureColors.TextSecondary)
                }
            }
        },
    )
}
