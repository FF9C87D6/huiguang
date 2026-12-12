package com.huiguang.mindmap.ui.home

/**
 * Sidebar filter keys. `folder:<id>` addresses a real folder.
 *
 * Public because the shell (`MainActivity`) owns the selected filter since 8.19-2:
 * the drawer is a shell-level overlay, so the filter it drives has to live there.
 */
const val FILTER_ALL = "all"
const val FILTER_RECENT = "recent"
const val FILTER_FAVORITES = "favorites"
const val FILTER_TRASH = "trash"

const val FOLDER_KEY_PREFIX = "folder:"

fun folderKey(id: String): String = FOLDER_KEY_PREFIX + id

fun folderIdOf(key: String): String? =
    key.takeIf { it.startsWith(FOLDER_KEY_PREFIX) }?.removePrefix(FOLDER_KEY_PREFIX)

/**
 * What the folder-name dialog is doing: create, rename, or create-and-move.
 * Declared here (not in `HomeScreen`) because the shell owns the request now —
 * the drawer's "新建文件夹" lives in `MainActivity`'s overlay layer.
 */
data class FolderNameTarget(
    val renameId: String?,
    val initial: String,
    val moveDocId: String?,
)
