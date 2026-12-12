package com.huiguang.mindmap.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.util.AppPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * N9 (本地名片): nickname + avatar, stored only on this device.
 *
 * Why it lives in its own file: `SettingsScreen` is already ~1100 lines, and this
 * card is the first half of a feature the OOBE (page 4) and the export watermark
 * will reuse — it reads `AppearancePrefs.profileName / avatarVersion`, never a raw
 * file or a Bitmap.
 *
 * Avatar plumbing: the picker gives a `content://` string, `:platform-android`
 * crops/resizes/writes one JPEG, `:ui` gets the encoded bytes back and decodes them
 * with Compose's own `decodeToImageBitmap` — no `android.*` import in `:ui`.
 */
@Composable
internal fun ProfileSection(
    tones: Hyper.Tones,
    /** Opens the nickname dialog; the page owns it so its scrim covers the window. */
    onEditName: () -> Unit,
    /** 1.3.46 (D4): launches the picker; the page runs prepare → crop → commit. */
    onPickAvatar: () -> Unit,
    /** True while the picked image is being prepared or committed. */
    busy: Boolean,
) {
    val name = AppearancePrefs.profileName
    val avatarVersion = AppearancePrefs.avatarVersion
    var avatar by remember { mutableStateOf<ImageBitmap?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(avatarVersion) {
        avatar = withContext(Dispatchers.IO) {
            AppPlatform.current.loadAvatar()?.let { bytes ->
                runCatching { bytes.decodeToImageBitmap() }.getOrNull()
            }
        }
    }

    fun removeAvatar() {
        scope.launch {
            withContext(Dispatchers.IO) { AppPlatform.current.deleteAvatar() }
            AppearancePrefs.bumpAvatar()
            AppPlatform.current.toast("已移除头像")
        }
    }

    Group(title = "本地名片", tones = tones) {
        SettingsCard(tones = tones) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onEditName,
                    )
                    .padding(horizontal = Hyper.Space.l, vertical = Hyper.Space.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(avatar = avatar, name = name, tones = tones)
                Spacer(Modifier.width(Hyper.Space.m))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name.ifBlank { "未设置昵称" },
                        color = if (name.isBlank()) tones.textTertiary else tones.textPrimary,
                        fontSize = Hyper.Type.title,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "只保存在本机，不会上传",
                        color = tones.textTertiary,
                        fontSize = Hyper.Type.caption,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = tones.textTertiary,
                    modifier = Modifier.size(Hyper.Size.chevron),
                )
            }
        }
        RowDivider(tones)
        SettingRow(
            tones = tones,
            icon = Icons.Rounded.AccountCircle,
            title = "更换头像",
            subtitle = when {
                busy -> "正在处理…"
                avatar == null -> "未设置，点按选一张图（可自己裁切）"
                else -> "点按换一张（可拖动裁切）"
            },
            onClick = { if (!busy) onPickAvatar() },
        )
        if (avatar != null) {
            RowDivider(tones)
            SettingRow(
                tones = tones,
                icon = Icons.Rounded.DeleteOutline,
                title = "移除头像",
                onClick = { if (!busy) removeAvatar() },
            )
        }
    }
}

/** Round 56 dp avatar: the photo when set, otherwise the initial (or a person icon). */
@Composable
private fun ProfileAvatar(
    avatar: ImageBitmap?,
    name: String,
    tones: Hyper.Tones,
) {
    Box(
        modifier = Modifier
            .size(Hyper.Size.avatar)
            .clip(CircleShape)
            .background(tones.accentSubtle),
        contentAlignment = Alignment.Center,
    ) {
        if (avatar != null) {
            Image(
                bitmap = avatar,
                contentDescription = "头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            val initial = name.trim().firstOrNull()?.toString()
            if (initial != null) {
                Text(
                    text = initial,
                    color = tones.accent,
                    fontSize = Hyper.Type.avatarInitial,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = tones.accent,
                    modifier = Modifier.size(Hyper.Size.rowIcon),
                )
            }
        }
    }
}
