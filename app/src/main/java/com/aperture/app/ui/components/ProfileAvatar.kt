package com.aperture.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aperture.app.data.cloud.AvatarImageHelper
import com.aperture.app.ui.theme.ApertureColors

@Composable
fun ProfileAvatar(
    avatarData: String,
    name: String,
    accentColorHex: String,
    size: Dp,
    modifier: Modifier = Modifier,
    showBorder: Boolean = false,
    contentDescriptionText: String? = null,
) {
    val accentColor = remember(accentColorHex) { parseHexColorOrDefault(accentColorHex) }
    val decodedBitmap = remember(avatarData) {
        if (avatarData.startsWith("data:image/")) {
            AvatarImageHelper.decodeAvatarBitmap(avatarData)
        } else {
            null
        }
    }
    val initial = remember(name) {
        name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    }
    val textColor = remember(accentColor) {
        if (accentColor.luminance() > 0.45f) Color.Black else Color.White
    }

    val ringModifier = if (showBorder) {
        Modifier
            .border(1.5.dp, ApertureColors.AccentWhite, CircleShape)
            .padding(2.dp)
    } else {
        Modifier
            .border(0.75.dp, ApertureColors.GlassBorder, CircleShape)
    }

    Box(
        modifier = modifier
            .size(size)
            .then(ringModifier)
            .clip(CircleShape)
            .background(accentColor)
            .then(
                if (contentDescriptionText != null) {
                    Modifier.semantics { contentDescription = contentDescriptionText }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            decodedBitmap != null -> {
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = contentDescriptionText,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            avatarData.startsWith("https://") -> {
                AsyncImage(
                    model = avatarData,
                    contentDescription = contentDescriptionText,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            else -> {
                val fontSp = (size.value * 0.44f).coerceIn(10f, 32f).sp
                Text(
                    text = initial,
                    color = textColor,
                    fontSize = fontSp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private fun parseHexColorOrDefault(hex: String): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(ApertureColors.AccentWhite)
}
