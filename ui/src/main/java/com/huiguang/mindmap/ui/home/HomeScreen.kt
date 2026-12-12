package com.huiguang.mindmap.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.data.Library
import com.huiguang.mindmap.data.StoredDoc
import com.huiguang.mindmap.data.StoredFolder
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.ProgressiveTopVeil
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.glass.glassPageSource
import com.huiguang.mindmap.ui.glass.rememberGlassBackdrop
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.MindTree
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.DocSource
import com.huiguang.mindmap.util.DocSourceCodec
import com.huiguang.mindmap.util.OpmlReader
import com.huiguang.mindmap.util.XmindReader
import com.huiguang.mindmap.ui.ai.AiEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.ConnectorStyle
import com.huiguang.mindmap.ui.theme.DefaultTemplate
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.LocalChePalette

/** What the folder name dialog is doing: create, rename, or create-and-move. */

/**
 * 1.3.111: the document title for an imported OPML / XMind tree — its root text
 * (an OPML file's top `<outline text>`, an XMind sheet's central topic), trimmed so
 * a paragraph-sized topic does not become a library title.
 */
private fun treeTitle(root: MindNode): String = root.text
    .lineSequence()
    .firstOrNull { it.isNotBlank() }
    ?.trim()
    ?.take(40)
    ?.ifBlank { null }
    ?: "导入的导图"

@Composable
fun HomeScreen(
    /** Second argument is the tapped card's window bounds (one-shot transition). */
    onOpenDoc: (DocItem, androidx.compose.ui.geometry.Rect) -> Unit,
    onCreateDoc: (String?) -> Unit,
    /** Reports the selected folder (null when not inside a folder), for new maps. */
    onFolderFilterChanged: (String?) -> Unit,
    /** Owned by the shell, because the FAB that opens it lives in the overlay layer. */
    showNewDoc: Boolean,
    onDismissNewDoc: () -> Unit,
    backdrop: GlassBackdrop,
    /**
     * 8.19-2: the library filter and the folder dialogs live in the shell, because
     * the drawer is a shell-level overlay (it has to be a sibling of the FAB menu).
     */
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    /** Null = closed. Set by the drawer / inline sidebar "新建文件夹". */
    folderNameRequest: FolderNameTarget?,
    onFolderNameRequest: (FolderNameTarget?) -> Unit,
    folderAction: StoredFolder?,
    onFolderAction: (StoredFolder?) -> Unit,
    confirmDeleteFolder: StoredFolder?,
    onConfirmDeleteFolder: (StoredFolder?) -> Unit,
    /** Expanded only: is the docked sidebar card expanded? Compact uses the drawer. */
    dockedSidebarOpen: Boolean,
    /**
     * The ≡ button. The shell decides what it means: toggle the docked card on
     * Expanded, open the drawer on Compact / Medium.
     */
    onToggleSidebar: () -> Unit,
    /**
     * A2 / 1.3.6: a `.hgmind` file was picked and decoded — one document or a bundle.
     * The shell creates the documents and opens the first one; the home screen has no
     * route to the editor.
     */
    onImportSources: (List<DocSource>) -> Unit,
    /**
     * 1.3.111: OPML / XMind were parsed into a tree here (the readers are `:core`
     * code and need no platform). The shell creates the document and opens it, the
     * same way a `.hgmind` import lands.
     */
    onImportTree: (title: String, root: MindNode) -> Unit = { _, _ -> },
    /** 1.3.110: 「新建导图」dialog — 结构 / 模板 / 连线 for this document. */
    showCreateDoc: Boolean = false,
    onDismissCreateDoc: () -> Unit = {},
    onCreateDocWith: (Structure, DefaultTemplate, ConnectorStyle) -> Unit = { _, _, _ -> },
    /**
     * 1.3.111: the 「导入」 sheet's five AI rows. The sheet does not read or parse
     * anything for them — it reports [AiEntry] and the shell opens the AI workspace
     * on the matching page, which fires that entry once (picker / clipboard).
     */
    onGoAi: (AiEntry) -> Unit = {},
    /**
     * 1.3.21: the shell owns the library grid's scroll state, so switching to another
     * tab and back returns to the same place instead of the top.
     */
    gridState: LazyGridState = rememberLazyGridState(),
    /**
     * 1.3.35: same idea for the sidebar's folder-list scroll — the shell keeps it, so
     * a tab switch does not bounce the list back to the top.
     */
    sidebarScroll: ScrollState = rememberScrollState(),
) {
    val layout = LocalCheLayout.current
    val density = LocalDensity.current
    val libraryDocs = rememberLibraryDocs()
    val libraryFolders = rememberLibraryFolders()
    var actionDoc by remember { mutableStateOf<StoredDoc?>(null) }
    var pickerDoc by remember { mutableStateOf<StoredDoc?>(null) }
    var confirmDeleteDoc by remember { mutableStateOf<StoredDoc?>(null) }
    var renameDoc by remember { mutableStateOf<StoredDoc?>(null) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sortOpen by remember { mutableStateOf(false) }
    // P2: the page owns a local sample source so its top bar can follow the global
    // material tier. The grid is the source; the top bar is a sibling of it (the
    // shell-wide backdrop would contain the top bar itself, which Haze/Backdrop refuse).
    val pageBackdrop = rememberGlassBackdrop()
    // A2 / 1.3.6: pick a .hgmind from anywhere (SAF), decode, let the shell create
    // the documents. `decodeAll` also accepts a bundle ("导出全部").
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = AppPlatform.current.readTextFromUri(uri.toString())
        val sources = text?.let { DocSourceCodec.decodeAll(it) }.orEmpty()
        if (sources.isEmpty()) {
            AppPlatform.current.toast("不是有效的 .hgmind 文件")
        } else {
            onImportSources(sources)
        }
    }
    val pickSourceFile: () -> Unit = {
        // Our own MIME first: the picker then shows the 绘光 files instead of every
        // JSON/binary on the device. The rest keeps hand-copied files selectable.
        importLauncher.launch(
            arrayOf(DocSourceCodec.MIME, "application/octet-stream", "application/json", "*/*"),
        )
    }
    // 1.3.111: OPML / XMind import. Both readers are pure `:core` code, so the tree
    // is built here and the shell only has to create the document. A guard flag keeps
    // a double tap from starting two reads; parsing runs off the main thread (XMind
    // unzips the file, and a big OPML is a few MB of XML).
    val scope = rememberCoroutineScope()
    var treeImportBusy by remember { mutableStateOf(false) }
    val startTreeImport: (suspend () -> Pair<String, MindNode>?) -> Unit = { read ->
        if (!treeImportBusy) {
            treeImportBusy = true
            scope.launch {
                val parsed = runCatching { read() }.getOrNull()
                treeImportBusy = false
                if (parsed == null) {
                    AppPlatform.current.toast("这个文件里没有可导入的大纲（格式不支持或读不出来）")
                } else {
                    onImportTree(parsed.first, parsed.second)
                }
            }
        }
    }
    val opmlLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        AppPlatform.current.toast("正在读取 OPML…")
        startTreeImport {
            val text = withContext(Dispatchers.IO) { AppPlatform.current.readTextFromUri(uri.toString()) }
            val root = text?.let { OpmlReader.read(it) }
            root?.let { treeTitle(it) to it }
        }
    }
    val xmindLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        AppPlatform.current.toast("正在读取 XMind…")
        startTreeImport {
            val bytes = withContext(Dispatchers.IO) { AppPlatform.current.readBytesFromUri(uri.toString()) }
            val root = bytes?.let { XmindReader.read(it) }
            root?.let { treeTitle(it) to it }
        }
    }
    // Persisted in AppearancePrefs so the chosen order survives a restart.
    val sort = DocSort.entries.getOrElse(AppearancePrefs.docSort) { DocSort.CREATED }
    val sortDescending = AppearancePrefs.docSortDescending
    val visibleDocs = remember(libraryDocs, selectedKey, query, sort, sortDescending) {
        val filtered = filterDocs(libraryDocs, selectedKey)
        val needle = query.trim()
        val matched = if (needle.isEmpty()) {
            filtered
        } else {
            filtered.filter { it.title.contains(needle, ignoreCase = true) }
        }
        val comparator = when (sort) {
            DocSort.NAME -> compareBy<StoredDoc> { it.title.lowercase() }
            DocSort.CREATED -> compareBy<StoredDoc> {
                if (it.createdAt > 0L) it.createdAt else it.id.removePrefix("doc-").toLongOrNull() ?: 0L
            }
            DocSort.LAST_OPENED -> compareBy<StoredDoc> { it.lastOpenedAt ?: 0L }
        }
        if (sortDescending) matched.sortedWith(comparator.reversed()) else matched.sortedWith(comparator)
    }

    // A folder can disappear (delete / another window); never leave a dead filter.
    LaunchedEffect(selectedKey, libraryFolders) {
        val id = folderIdOf(selectedKey)
        if (id != null && libraryFolders.none { it.id == id }) onSelectKey(FILTER_ALL)
    }
    // The FAB lives in the shell, so it needs to know which folder we are filing into.
    LaunchedEffect(selectedKey) { onFolderFilterChanged(folderIdOf(selectedKey)) }
    val filterLabel = when {
        selectedKey == FILTER_RECENT -> "最近打开"
        selectedKey == FILTER_FAVORITES -> "收藏夹"
        selectedKey == FILTER_TRASH -> "回收站"
        folderIdOf(selectedKey) != null ->
            libraryFolders.firstOrNull { it.id == folderIdOf(selectedKey) }?.name ?: "文件夹"
        else -> "全部文件"
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // Top inset is handled per-child so the grid can run under the status bar.
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                ),
            ),
    ) {
        val statusTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
        val compact = layout.sidebarOverlays
        /**
         * Expanded docks the sidebar by default; the top-bar menu button pulls the
         * card out (slide + fade) and pops it back. One [Animatable] drives both the
         * column width and the card's `translationX`, so the grid reflows in step
         * with the card instead of snapping when the card is finally removed.
         *
         * The earlier version only animate the column width and let `clipToBounds`
         * cut the card: the content never moved, so on a 2x display it read as a
         * hard cut (reported on the tablet).
         */
        val docked = remember { Animatable(if (!compact && dockedSidebarOpen) 1f else 0f) }
        LaunchedEffect(compact, dockedSidebarOpen) {
            docked.animateTo(
                targetValue = if (!compact && dockedSidebarOpen) 1f else 0f,
                // Deliberately not a stiff 520 spring: on a 2x display the old one
                // settled in ~120ms and read as a hard cut. 300/s with a little
                // overshoot gives the card a visible "pull out / pop back" travel.
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 300f),
            )
        }
        val dockedP = docked.value
        val headerZone = statusTop + Hyper.Size.topBar + Hyper.Space.m
        val cardGap = GlassTokens.Space.m
        // How far the card has to travel to be fully outside the window.
        val cardTravelPx = with(density) { (layout.sidebarWidth + cardGap + layout.gutter).toPx() }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = layout.gutter,
                    end = layout.gutter,
                ),
        ) {
            if (!compact && dockedP > 0.001f) {
                // The space the card reserves shrinks with it (the grid follows), but
                // the card itself keeps its full width and slides left out of view —
                // no clipping theatre, no jump at the end.
                Box(
                    modifier = Modifier
                        .width((layout.sidebarWidth + cardGap) * dockedP)
                        .fillMaxHeight(),
                ) {
                    LibrarySidebar(
                        collapsed = false,
                        // The top bar owns "绘光 + ≡" now; the card starts at 我的资料库.
                        showHeader = false,
                        selectedKey = selectedKey,
                        onSelectKey = onSelectKey,
                        folders = libraryFolders,
                        onCreateFolder = { onFolderNameRequest(FolderNameTarget(null, "", null)) },
                        onFolderLongPress = onFolderAction,
                        scrollState = sidebarScroll,
                        modifier = Modifier
                            .width(layout.sidebarWidth)
                            .padding(
                                top = statusTop + Hyper.Size.topBar + GlassTokens.Space.m,
                                bottom = layout.bottomReserved,
                            )
                            .graphicsLayer {
                                // Slide fully out to the left while the column collapses,
                                // with a small scale + fade so the card reads as being
                                // pulled out of / pushed back into the edge.
                                translationX = -(1f - dockedP) * cardTravelPx
                                val s = 0.96f + 0.04f * dockedP
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                alpha = 0.35f + 0.65f * dockedP
                            },
                    )
                }
            }

            // Content column. The grid is full-bleed inside it, so rows scroll
            // *under* the floating top bar and dissolve there instead of being
            // clipped below it. The top bar is drawn last, so it stays sharp.
            Box(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .glassPageSource(pageBackdrop),
                ) {
                    if (visibleDocs.isEmpty()) {
                        EmptyState(
                            title = when {
                                query.isNotBlank() -> "没有匹配的导图"
                                selectedKey == FILTER_RECENT -> "还没有最近打开"
                                selectedKey == FILTER_FAVORITES -> "收藏夹是空的"
                                selectedKey == FILTER_TRASH -> "回收站是空的"
                                folderIdOf(selectedKey) != null -> "这个文件夹还是空的"
                                else -> "这里还没有导图"
                            },
                            subtitle = when {
                                query.isNotBlank() -> "换个关键字试试，或清空搜索"
                                selectedKey == FILTER_RECENT -> "打开一份导图后会出现在这里"
                                selectedKey == FILTER_FAVORITES -> "长按导图 → 收藏"
                                selectedKey == FILTER_TRASH -> "删掉的导图会先放在这里"
                                folderIdOf(selectedKey) != null -> "长按导图 → 移动到文件夹"
                                else -> "新建一份，开始画第一张"
                            },
                            actionLabel = if (selectedKey == FILTER_ALL && query.isBlank()) "新建导图" else null,
                            onAction = { onCreateDoc(folderIdOf(selectedKey)) },
                            modifier = Modifier.padding(top = headerZone),
                        )
                    } else {
                        DocGrid(
                            docs = visibleDocs.map {
                                DocItem(
                                    id = it.id,
                                    title = it.title,
                                    nodeCount = MindTree.count(it.tree),
                                    updated = it.updated,
                                    tree = it.tree,
                                    folderId = it.folderId,
                                    favorite = it.favorite,
                                    deletedAt = it.deletedAt,
                                    structure = it.structure,
                                )
                            },
                            onOpen = { doc, rect ->
                                if (doc.deletedAt == null) {
                                    onOpenDoc(doc, rect)
                                } else {
                                    AppPlatform.current.toast("回收站里的导图：长按可恢复或彻底删除")
                                }
                            },
                            onLongPress = { actionDoc = Library.find(it.id) },
                            minCellWidth = layout.gridMin,
                            contentTopInset = headerZone,
                            state = gridState,
                        )
                    }
                }
                ProgressiveTopVeil(
                    backdrop = pageBackdrop,
                    height = headerZone,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }

        // One top bar for the whole window, flush with the left gutter: "绘光 · 当前
        // 资料库" and the ≡ toggle live here, not inside the sidebar card. That is
        // what stops the header from appearing twice (card header + content header)
        // and what makes the toggle reachable when the card is collapsed.
        TopBar(
            backdrop = pageBackdrop,
            filterLabel = filterLabel,
            onMenu = onToggleSidebar,
            onSearch = { searchOpen = true },
            onSort = { sortOpen = true },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(
                    start = layout.gutter,
                    end = layout.gutter,
                    top = statusTop,
                ),
        )
        if (showCreateDoc) {
            CreateDocDialog(
                backdrop = backdrop,
                onDismiss = onDismissCreateDoc,
                onCreate = { structure, template, connector ->
                    onDismissCreateDoc()
                    onCreateDocWith(structure, template, connector)
                },
            )
        }
        if (showNewDoc) {
            ImportSheet(
                backdrop = backdrop,
                onDismiss = onDismissNewDoc,
                onAi = { entry ->
                    onDismissNewDoc()
                    onGoAi(entry)
                },
                onPickOpml = {
                    onDismissNewDoc()
                    // No universal MIME for .opml; a few pickers guess text/xml, the
                    // catch-all keeps the file selectable when they guess wrong.
                    opmlLauncher.launch(
                        arrayOf("text/x-opml", "text/xml", "application/xml", "text/plain", "*/*"),
                    )
                },
                onPickXmind = {
                    onDismissNewDoc()
                    xmindLauncher.launch(
                        arrayOf("application/vnd.xmind.workbook", "application/zip", "*/*"),
                    )
                },
                onPickHgmind = {
                    onDismissNewDoc()
                    pickSourceFile()
                },
            )
        }

        actionDoc?.let { doc ->
            DocActionMenu(
                doc = doc,
                backdrop = backdrop,
                onFavorite = {
                    Library.setFavorite(doc.id, it)
                    actionDoc = null
                },
                onRename = {
                    renameDoc = doc
                    actionDoc = null
                },
                onMove = {
                    actionDoc = null
                    pickerDoc = doc
                },
                onRemoveFromFolder = {
                    Library.moveToFolder(doc.id, null)
                    actionDoc = null
                },
                onTrash = {
                    Library.trash(doc.id)
                    actionDoc = null
                },
                onRestore = {
                    Library.restore(doc.id)
                    actionDoc = null
                },
                onDeleteForever = {
                    actionDoc = null
                    confirmDeleteDoc = doc
                },
                onDismiss = { actionDoc = null },
            )
        }

        pickerDoc?.let { doc ->
            FolderPickerDialog(
                doc = doc,
                folders = libraryFolders,
                backdrop = backdrop,
                onPick = { folderId ->
                    Library.moveToFolder(doc.id, folderId)
                    pickerDoc = null
                },
                onCreateFolder = {
                    pickerDoc = null
                    onFolderNameRequest(FolderNameTarget(null, "", doc.id))
                },
                onDismiss = { pickerDoc = null },
            )
        }

        folderNameRequest?.let { target ->
            FolderNameDialog(
                title = if (target.renameId != null) "重命名文件夹" else "新建文件夹",
                initial = target.initial,
                backdrop = backdrop,
                onConfirm = { name ->
                    val renameId = target.renameId
                    if (renameId != null) {
                        Library.renameFolder(renameId, name)
                    } else {
                        val id = Library.createFolder(name)
                        target.moveDocId?.let { Library.moveToFolder(it, id) }
                        onSelectKey(folderKey(id))
                    }
                    onFolderNameRequest(null)
                },
                onDismiss = { onFolderNameRequest(null) },
            )
        }

        renameDoc?.let { doc ->
            FolderNameDialog(
                title = "重命名导图",
                initial = doc.title,
                placeholder = "导图名称",
                backdrop = backdrop,
                onConfirm = { name ->
                    Library.renameDoc(doc.id, name)
                    renameDoc = null
                },
                onDismiss = { renameDoc = null },
            )
        }

        if (searchOpen) {
            SearchDialog(
                query = query,
                resultCount = visibleDocs.size,
                backdrop = backdrop,
                onQueryChange = { query = it },
                onDismiss = { searchOpen = false },
            )
        }

        if (sortOpen) {
            SortDialog(
                sort = sort,
                descending = sortDescending,
                backdrop = backdrop,
                onPick = { AppearancePrefs.applyDocSort(it.ordinal) },
                onToggleDirection = { AppearancePrefs.applyDocSortDescending(!sortDescending) },
                onDismiss = { sortOpen = false },
            )
        }

        folderAction?.let { folder ->
            FolderActionMenu(
                folder = folder,
                backdrop = backdrop,
                onRename = {
                    onFolderAction(null)
                    onFolderNameRequest(FolderNameTarget(folder.id, folder.name, null))
                },
                onDelete = {
                    onFolderAction(null)
                    onConfirmDeleteFolder(folder)
                },
                onDismiss = { onFolderAction(null) },
            )
        }

        confirmDeleteFolder?.let { folder ->
            ConfirmActionDialog(
                title = "删除文件夹",
                message = "「${folder.name}」里的导图会回到「全部文件」，不会被删除。",
                confirmLabel = "删除",
                backdrop = backdrop,
                onConfirm = {
                    Library.deleteFolder(folder.id)
                    if (folderIdOf(selectedKey) == folder.id) onSelectKey(FILTER_ALL)
                    onConfirmDeleteFolder(null)
                },
                onDismiss = { onConfirmDeleteFolder(null) },
            )
        }

        confirmDeleteDoc?.let { doc ->
            ConfirmActionDialog(
                title = "彻底删除",
                message = "「${doc.title}」将被永久删除，无法恢复。",
                confirmLabel = "彻底删除",
                backdrop = backdrop,
                onConfirm = {
                    Library.deletePermanently(doc.id)
                    confirmDeleteDoc = null
                },
                onDismiss = { confirmDeleteDoc = null },
            )
        }
    }
}

/**
 * HyperOS top bar: one 44dp row, no glass. The white pills + hairline are the same
 * component as the settings surface, so home and settings read as one language.
 * The grid still scrolls under it; [ProgressiveTopVeil] is what keeps the top edge
 * dissolving.
 */
@Composable
private fun TopBar(
    backdrop: GlassBackdrop,
    filterLabel: String,
    onMenu: () -> Unit,
    onSearch: () -> Unit,
    onSort: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = AppearancePrefs.darkTheme(isSystemInDarkTheme())
    val tones = Hyper.tones(dark, AppearancePrefs.selectedColorTheme().accent(dark))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(Hyper.Size.topBar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarChip(backdrop = backdrop, size = Hyper.Size.barButton, onClick = onMenu) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = "资料库",
                tint = tones.textSecondary,
                modifier = Modifier.size(Hyper.Size.rowIcon),
            )
        }
        Spacer(Modifier.width(Hyper.Space.s))

        Text(
            text = "绘光",
            color = tones.textPrimary,
            fontSize = Hyper.Type.bigTitle,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 2.dp),
        )
        Spacer(Modifier.width(Hyper.Space.s))
        Text(
            text = "· $filterLabel",
            color = tones.textTertiary,
            fontSize = Hyper.Type.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Hyper.Space.s))

        GlassSurface(
            backdrop = backdrop,
            modifier = Modifier
                .height(Hyper.Size.searchHeight)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSearch,
                ),
            corner = Hyper.Size.searchHeight / 2f,
            kind = SurfaceKind.ELEVATED,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Hyper.Space.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "搜索",
                    tint = tones.textTertiary,
                    modifier = Modifier.size(Hyper.Size.chevron),
                )
                Spacer(Modifier.width(Hyper.Space.s))
                Text(
                    text = "搜索导图",
                    color = tones.textTertiary,
                    fontSize = Hyper.Type.caption,
                )
            }
        }

        Spacer(Modifier.width(Hyper.Space.s))

        BarChip(backdrop = backdrop, size = Hyper.Size.barButton, onClick = onSort) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Sort,
                contentDescription = "排序",
                tint = tones.textSecondary,
                modifier = Modifier.size(Hyper.Size.rowIcon),
            )
        }
    }
}

/** One 36dp circle on the top bar — follows the global three-tier material (P2). */
@Composable
private fun BarChip(
    backdrop: GlassBackdrop,
    size: Dp,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    GlassSurface(
        backdrop = backdrop,
        modifier = Modifier
            .size(size)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        corner = size / 2f,
        kind = SurfaceKind.ELEVATED,
    ) {
        content()
    }
}

/**
 * Empty state for the current filter. 全部文件 has a primary action; the other
 * filters explain how to fill them (favorite / move / trash).
 */
@Composable
private fun EmptyState(
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = AppearancePrefs.darkTheme(isSystemInDarkTheme())
    val tones = Hyper.tones(dark, AppearancePrefs.selectedColorTheme().accent(dark))
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = Hyper.Space.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(Hyper.Size.emptyArt)
                .clip(RoundedCornerShape(Hyper.Radius.card))
                .background(tones.accentSubtle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = tones.accent,
                modifier = Modifier.size(Hyper.Size.emptyArtIcon),
            )
        }
        Spacer(Modifier.height(Hyper.Space.l))
        Text(
            text = title,
            color = tones.textPrimary,
            fontSize = Hyper.Type.title,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(Hyper.Space.xs))
        Text(
            text = subtitle,
            color = tones.textSecondary,
            fontSize = Hyper.Type.caption,
        )
        if (actionLabel != null) {
            Spacer(Modifier.height(Hyper.Space.xl))
            Row(
                modifier = Modifier
                    .height(Hyper.Size.button)
                    .clip(RoundedCornerShape(Hyper.Size.button / 2f))
                    .background(tones.accent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onAction,
                    )
                    .padding(horizontal = Hyper.Space.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = Hyper.onAccent,
                    modifier = Modifier.size(Hyper.Size.rowIcon),
                )
                Spacer(Modifier.width(Hyper.Space.s))
                Text(
                    text = actionLabel,
                    color = Hyper.onAccent,
                    fontSize = Hyper.Type.body,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

private fun filterDocs(docs: List<StoredDoc>, key: String): List<StoredDoc> {
    val folderId = folderIdOf(key)
    return when {
        key == FILTER_RECENT -> docs
            .filter { it.deletedAt == null && it.lastOpenedAt != null }
            .sortedByDescending { it.lastOpenedAt }

        key == FILTER_FAVORITES -> docs.filter { it.deletedAt == null && it.favorite }

        key == FILTER_TRASH -> docs
            .filter { it.deletedAt != null }
            .sortedByDescending { it.deletedAt }

        folderId != null -> docs.filter { it.deletedAt == null && it.folderId == folderId }

        else -> docs.filter { it.deletedAt == null }
    }
}

/**
 * Bridges the Compose-free `:core` library store to composition.
 *
 * T5: `Library` now exposes `docsFlow` / `foldersFlow` (StateFlow); collect them
 * directly with `collectAsState()` instead of the old listener + manual snapshot.
 */
@Composable
private fun rememberLibraryDocs(): List<StoredDoc> {
    val docs by Library.docsFlow.collectAsState()
    return docs
}

/** Same subscription for folders; also used by the shell drawer. */
@Composable
fun rememberLibraryFolders(): List<StoredFolder> {
    val folders by Library.foldersFlow.collectAsState()
    return folders
}
