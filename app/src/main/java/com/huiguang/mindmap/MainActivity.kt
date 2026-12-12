package com.huiguang.mindmap

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.huiguang.mindmap.ai.ModelRole
import com.huiguang.mindmap.ui.ai.AiAssistScreen
import com.huiguang.mindmap.ui.ai.AiComposerState
import com.huiguang.mindmap.ui.ai.AiEntry
import com.huiguang.mindmap.ui.components.BottomBar
import com.huiguang.mindmap.ui.components.HomeFab
import com.huiguang.mindmap.ui.components.ShellSidebarDrawer
import com.huiguang.mindmap.data.StoredFolder
import com.huiguang.mindmap.ui.home.FILTER_ALL
import com.huiguang.mindmap.ui.home.FolderNameTarget
import com.huiguang.mindmap.ui.home.LibrarySidebar
import com.huiguang.mindmap.ui.home.rememberLibraryFolders
import com.huiguang.mindmap.domain.SampleDocs
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.ui.debug.DebugScreen
import com.huiguang.mindmap.ui.editor.EditorScreen
import com.huiguang.mindmap.ui.glass.glassPageSource
import com.huiguang.mindmap.ui.glass.glassSampleSource
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.rememberGlassBackdrop
import com.huiguang.mindmap.ui.glass.rememberGlassEngine
import com.huiguang.mindmap.data.Library
import com.huiguang.mindmap.ui.home.HomeScreen
import com.huiguang.mindmap.ui.nav.AppRoute
import com.huiguang.mindmap.ui.oobe.OobeScreen
import com.huiguang.mindmap.ui.settings.ModelManagerScreen
import com.huiguang.mindmap.ui.settings.SettingsScreen
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.CheTheme
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.ui.theme.LocalCheLayout
import com.huiguang.mindmap.ui.theme.layoutFor
import com.huiguang.mindmap.ui.theme.MeshBackground
import com.huiguang.mindmap.platform.LogRecorder
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.DocSource
import com.huiguang.mindmap.util.DocSourceCodec
import com.huiguang.mindmap.util.MarkdownText
import com.huiguang.mindmap.util.UsageStats

/**
 * Which home overlay layer is open. One value, one layer: the FAB menu, the library
 * drawer and the "新建" sheet are mutually exclusive by construction (8.19-2), so
 * their scrims can never stack and back always closes the visible one.
 */
private enum class HomeOverlay { None, Sidebar, FabMenu, NewDoc, CreateDoc }

class MainActivity : ComponentActivity() {

    /**
     * 1.3.6: a `.hgmind` handed to us by "用绘光打开" / "分享到绘光". The intent is
     * unpacked in [acceptIncoming] but *consumed* in the composition, where the
     * route and the editor state live; it stays null when nothing is pending.
     */
    private val incomingFile = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LogRecorder.init(applicationContext)
        // Platform first: AppearancePrefs and the UI talk to it, never to Android.
        com.huiguang.mindmap.util.AppPlatform.install(
            com.huiguang.mindmap.platform.AndroidPlatform(applicationContext),
        )
        AppearancePrefs.load()
        // 1.3.36: MIUI keeps an app that never asks at 60Hz ("跟随应用内设置");
        // ask for the panel's top mode according to the in-app 高刷新率 switch.
        applyRefreshRateRequest()
        // No demo seeding any more: a fresh install starts with an empty library and
        // the home empty-state (P4 acceptance). Existing libraries are untouched.
        Library.load { emptyList() }
        // U10 (N21): mark today as an "opened" day — first open of the day wins, so
        // the 本地使用数据 page's 使用天数 counts distinct days, not launches.
        UsageStats.recordToday()
        // U5 (N10): the four-page guide is for a **fresh** install. An install that
        // already owns maps has been using the app for weeks; interrupting it with
        // "欢迎" would be wrong, so it is marked done without ever being shown.
        if (!AppearancePrefs.oobeDone && Library.docs.isNotEmpty()) {
            AppearancePrefs.applyOobeDone()
            LogRecorder.i("OOBE", "existing library — guide marked done")
        }
        // 1.3.6: a file opened from the launcher's "open with" arrives in onCreate.
        // Only the first creation consumes it — a rotation replays the same intent and
        // must not import the file a second time.
        if (savedInstanceState == null) acceptIncoming(intent)
        // P9-1: system-bar icons follow the **app** theme, not the system's. With
        // manual 深色 + system 浅色 the old `auto` style left dark icons on a dark
        // bar. The composition re-applies this whenever the theme changes.
        applySystemBarStyle(AppearancePrefs.darkTheme(systemInDarkMode()))
        hideSystemNavigationBar()
        setContent {
            val systemDark = isSystemInDarkTheme()
            val dark = AppearancePrefs.darkTheme(systemDark)
            LaunchedEffect(dark) {
                applySystemBarStyle(dark)
                hideSystemNavigationBar()
            }
            CheTheme(darkTheme = dark) {
                // 1.3.36: the 高刷新率 switch lives in the settings page; apply the
                // window request as soon as it changes, not only on the next launch.
                LaunchedEffect(AppearancePrefs.highRefreshRate) {
                    applyRefreshRateRequest()
                }
                // The window background and the Android 12 splash use the same colour
                // as the app background, so launch is "background -> content".
                // This fade hides the remaining frame-boundary step.
                val appear = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    appear.animateTo(1f, tween(GlassTokens.Motion.fast))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = appear.value },
                ) {
                var routeName by rememberSaveable {
                    mutableStateOf(
                        if (AppearancePrefs.oobeDone) AppRoute.HOME.name else AppRoute.OOBE.name,
                    )
                }
                // 1.3.97: empty defaults. These used to be the old sample data
                // ("宋元文学" / "1"), so a restored-but-missing doc rendered a blank
                // ghost map with that title. The editor now redirects home instead.
                var editingTitle by rememberSaveable { mutableStateOf("") }
                // Which library card the editor is showing. Survives rotation; the
                // tree is rebuilt from it, so the editor always opens the same map
                // the cover previews.
                var editingDocId by rememberSaveable { mutableStateOf("") }
                // One-shot transition: the card the user tapped, in window coords.
                // The editor grows out of it (and shrinks back into it on the way out).
                var editorOrigin by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
                var editorClosing by remember { mutableStateOf(false) }
                // Both live here, not in HomeScreen: the FAB and its menu are drawn in
                // the overlay layer so the glass can sample the page behind them.
                // 8.19-2: a single `overlay` state owns *which* home layer is open, so
                // the FAB menu and the library drawer can never be open at once (that
                // double scrim is what made the grid look black and broke the FAB).
                var homeOverlay by rememberSaveable { mutableStateOf(HomeOverlay.None) }
                val fabExpanded = homeOverlay == HomeOverlay.FabMenu
                val showNewDoc = homeOverlay == HomeOverlay.NewDoc
                val showCreateDoc = homeOverlay == HomeOverlay.CreateDoc
                // Library filter + the folder dialogs. They live in the shell because
                // the drawer that drives them does (it is a sibling of the FAB menu).
                var selectedKey by rememberSaveable { mutableStateOf(FILTER_ALL) }
                var folderNameRequest by remember { mutableStateOf<FolderNameTarget?>(null) }
                var folderAction by remember { mutableStateOf<StoredFolder?>(null) }
                var confirmDeleteFolder by remember { mutableStateOf<StoredFolder?>(null) }
                // Which folder filter the home sidebar is on (reported by HomeScreen).
                // A new map opened while a folder is selected is filed into it; under
                // 全部文件 / 最近打开 / 收藏夹 / 回收站 it stays unfiled (null).
                var homeFolderId by remember { mutableStateOf<String?>(null) }
                /**
                 * 1.3.111: the home 「导入」 sheet's AI rows. The sheet hands over
                 * *which* entry the user meant; the AI page switches to that page and
                 * fires the entry once, then clears this.
                 */
                var aiEntry by remember { mutableStateOf<AiEntry?>(null) }
                /**
                 * 1.3.21: the AI page is disposed on a tab switch, so the text typed
                 * into its window and the home grid's scroll position live here.
                 */
                val aiComposer = remember { AiComposerState() }
                // 1.3.81: the 对话 page's conversation lives in the shell as well, so a
                // tab switch never loses it (nor a half-finished stream).
                val chatState = remember { com.huiguang.mindmap.ui.chat.ChatState() }
                // 1.3.35: survives the AI page's disposal; used by the PDF text-layer
                // read so a tab switch mid-read does not cancel it.
                val aiPageScope = androidx.compose.runtime.rememberCoroutineScope()
                val homeGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                // 1.3.35: the sidebar's folder list keeps its scroll across tab switches.
                val homeSidebarScroll = androidx.compose.foundation.rememberScrollState()
                /**
                 * P1.51 round 2: which role the model page was opened for. The
                 * settings rows pass their own role, so the page only lists that
                 * category. Survives rotation.
                 */
                var modelsRole by rememberSaveable { mutableStateOf(ModelRole.OCR.name) }
                /**
                 * 1.3.18: the settings list keeps its scroll position when another
                 * route (e.g. the model page) is opened and closed. AnimatedContent
                 * disposes the page, so the state has to live in the shell.
                 */
                val settingsScroll = androidx.compose.foundation.rememberScrollState()
                /**
                 * U1 (N14): which of the 7 settings categories the tablet sidebar has
                 * selected. Owned here (not in SettingsScreen) so it survives rotation
                 * and the model-page round-trip, same as [settingsScroll].
                 */
                var settingsCategory by rememberSaveable { mutableStateOf(0) }
                // 1.3.90: the phone's drill-in category lives here too, so opening the
                // model / About page and coming back returns to that secondary page
                // instead of the settings list (the page is disposed on a route change).
                var phoneSettingsCategory by rememberSaveable { mutableStateOf<String?>(null) }
                /**
                 * Expanded docks the sidebar by default. The ≡ button collapses the
                 * card and brings it back; it is *not* the drawer there (the drawer
                 * on top of a docked card is exactly the "two panels" bug reported
                 * on the tablet). Compact / Medium never dock, so every open goes
                 * through [HomeOverlay.Sidebar].
                 */
                var dockedSidebarOpen by rememberSaveable { mutableStateOf(true) }
                // The drawer shows real folders and must recompose when they change.
                val libraryFolders = rememberLibraryFolders()
                val route = AppRoute.valueOf(routeName)
                androidx.compose.runtime.LaunchedEffect(route) {
                    LogRecorder.i("NAV", "route=$route title=$editingTitle")
                    homeOverlay = HomeOverlay.None
                }

                /**
                 * 1.3.6: one import path for every entry — the home "导入 .hgmind"
                 * picker, "用绘光打开" (VIEW) and "分享到绘光" (SEND). A `.hgmind`
                 * holds one document or a bundle; a bundle lands on the grid so the
                 * user sees everything that arrived, a single file opens straight
                 * into the editor like a card tap would.
                 */
                val importSources: (List<DocSource>) -> Unit = { sources ->
                    if (sources.isEmpty()) {
                        AppPlatform.current.toast("不是有效的 .hgmind 文件")
                    } else {
                        val ids = sources.map { source ->
                            val id = Library.create(
                                title = source.title.ifBlank { "导入的导图" },
                                tree = source.root,
                                folderId = homeFolderId,
                                structure = source.structure,
                            )
                            Library.setCanvasStyle(id, source.canvasPattern, source.canvasPaper)
                            id
                        }
                        if (ids.size == 1) {
                            editingTitle = sources.first().title.ifBlank { "导入的导图" }
                            editingDocId = ids.first()
                            editorOrigin = null
                            editorClosing = false
                            routeName = AppRoute.EDITOR.name
                        } else {
                            AppPlatform.current.toast("已导入 ${ids.size} 份导图")
                            routeName = AppRoute.HOME.name
                        }
                    }
                }

                // The intent handler only records the URI (it may arrive before the
                // composition exists, and it must not block `onCreate`); decoding and
                // importing happen here, once the route state is available.
                val pendingFile = incomingFile.value
                androidx.compose.runtime.LaunchedEffect(pendingFile) {
                    val uri = pendingFile ?: return@LaunchedEffect
                    incomingFile.value = null
                    val text = AppPlatform.current.readTextFromUri(uri)
                    val sources = text?.let { DocSourceCodec.decodeAll(it) }.orEmpty()
                    AppPlatform.current.log("IMPORT", "uri=$uri docs=${sources.size}")
                    importSources(sources)
                }
                val backdrop = rememberGlassBackdrop()
                val engine = rememberGlassEngine()
                // P2: a mesh-only source for the pages' cards / controls (see LocalPageBackdrop).
                val meshBackdrop = rememberGlassBackdrop()

                // P4 (1.3.107): one cheap per-frame hook feeds the material auto-downgrade.
                LaunchedEffect(Unit) {
                    while (true) {
                        androidx.compose.runtime.withFrameNanos { frame ->
                            com.huiguang.mindmap.ui.glass.MaterialQuality.noteFrame(frame)
                        }
                    }
                }

                // One handler for every home overlay, so back always closes the thing
                // that is actually open instead of exiting the app.
                BackHandler(enabled = homeOverlay != HomeOverlay.None) {
                    homeOverlay = HomeOverlay.None
                }
                BackHandler(enabled = route != AppRoute.HOME && route != AppRoute.OOBE) {
                    // Back out of the editor through its reverse one-shot, so the
                    // canvas shrinks into the card it came from.
                    if (route == AppRoute.EDITOR) {
                        editorClosing = true
                    } else if (route == AppRoute.DEBUG) {
                        // Debug is entered from the inline 关于 section, so back goes
                        // one level up to settings with 关于 selected (1.3.102).
                        settingsCategory =
                            com.huiguang.mindmap.ui.settings.SettingsCategory.ABOUT.ordinal
                        routeName = AppRoute.SETTINGS.name
                    } else if (route == AppRoute.MODELS) {
                        // Secondary page: return to the settings list, not home.
                        routeName = AppRoute.SETTINGS.name
                    } else {
                        routeName = AppRoute.HOME.name
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val layout = layoutFor(maxWidth)
                    // A window that grows into Expanded must drop the drawer: the
                    // docked card takes over (and the drawer would sit on top of it).
                    androidx.compose.runtime.LaunchedEffect(layout.isExpanded) {
                        if (layout.isExpanded && homeOverlay == HomeOverlay.Sidebar) {
                            homeOverlay = HomeOverlay.None
                        }
                    }
                    // Window size in px, for the card -> editor one-shot (the card rect
                    // arrives in window coordinates).
                    val windowPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                        Size(maxWidth.toPx(), maxHeight.toPx())
                    }
                    CompositionLocalProvider(LocalCheLayout provides layout) {
                    // Content layer = sampling source for the real glass overlays.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .glassSampleSource(backdrop = backdrop, engine = engine),
                    ) {
                        // U3 (N3): one sampling source for the whole shell. The mesh is
                        // always drawn; a custom 纯色/图片 backdrop sits on top of it,
                        // inside the same source, so every page's glass follows it.
                        // 1.3.125: drawn on **every** route, like the mesh. The editor
                        // paints its own opaque MeshBackground over it (the canvas is
                        // content, not a page), so it never shows through there — but
                        // keeping it under the editor means the card→editor reveal has
                        // the same backdrop at its edges.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .glassPageSource(meshBackdrop),
                        ) {
                            MeshBackground()
                            com.huiguang.mindmap.ui.theme.HomeBackgroundLayer()
                        }
                        // Page switch: a tab change between the three top-level pages
                        // slides horizontally in the direction of travel (N2); every
                        // other route keeps the original "rise 8dp + fade" switch.
                        // The bottom capsule lives OUTSIDE this container, so it stays
                        // put as the anchor.
                        //
                        // glassSampleSource deliberately stays outside the animation:
                        // wrapping it inside would have two pages feeding one backdrop.
                        val pageRise = with(androidx.compose.ui.platform.LocalDensity.current) {
                            GlassTokens.Motion.pageRise.roundToPx()
                        }
                        // While the editor is open the HOME page stays underneath, so
                        // the canvas can grow out of (and shrink back into) a card.
                        val pageRoute = if (route == AppRoute.EDITOR) AppRoute.HOME else route
                        AnimatedContent(
                            targetState = pageRoute,
                            transitionSpec = {
                                // N2: derive the direction from the page order instead of
                                // keeping a navSlide variable around — there is no stale
                                // value to reset when a non-tab route changes the page.
                                // The editor collapses pageRoute to HOME, so it is
                                // excluded here and keeps its one-shot card reveal.
                                val primaryOrder = listOf(
                                    AppRoute.HOME,
                                    AppRoute.AI,
                                    AppRoute.CHAT,
                                    AppRoute.SETTINGS,
                                )
                                val from = primaryOrder.indexOf(initialState)
                                val to = primaryOrder.indexOf(targetState)
                                val slide = if (
                                    from >= 0 && to >= 0 && from != to &&
                                    route != AppRoute.EDITOR
                                ) {
                                    if (to > from) 1 else -1
                                } else {
                                    0
                                }
                                if (slide != 0) {
                                    ContentTransform(
                                        targetContentEnter = slideInHorizontally(
                                            animationSpec = tween(
                                                GlassTokens.Motion.pageSlide,
                                                easing = LinearOutSlowInEasing,
                                            ),
                                        ) { width -> width * slide } +
                                            fadeIn(tween(GlassTokens.Motion.micro)),
                                        initialContentExit = slideOutHorizontally(
                                            animationSpec = tween(
                                                GlassTokens.Motion.pageSlide,
                                                easing = FastOutLinearInEasing,
                                            ),
                                        ) { width -> -width * slide } +
                                            fadeOut(tween(GlassTokens.Motion.micro)),
                                        sizeTransform = null,
                                    )
                                } else {
                                    ContentTransform(
                                        targetContentEnter = fadeIn(tween(GlassTokens.Motion.fast)) +
                                            slideInVertically(tween(GlassTokens.Motion.fast)) { pageRise },
                                        initialContentExit = fadeOut(tween(GlassTokens.Motion.press)),
                                        // The pages are both fill-max-size, so there is no
                                        // size to animate (and clipping would hurt the veil).
                                        sizeTransform = null,
                                    )
                                }
                            },
                            label = "route",
                        ) { page ->
                            CompositionLocalProvider(LocalPageBackdrop provides meshBackdrop) {
                            when (page) {
                                AppRoute.HOME -> HomeScreen(
                                    onOpenDoc = { doc, rect ->
                                        editingTitle = doc.title
                                        editingDocId = doc.id
                                        Library.markOpened(doc.id)
                                        editorOrigin = rect
                                        editorClosing = false
                                        routeName = AppRoute.EDITOR.name
                                    },
                                    onCreateDoc = { folderId ->
                                        // No card to grow from: the editor just appears.
                                        editingTitle = "未命名导图"
                                        editingDocId = Library.create(
                                            "未命名导图",
                                            AppearancePrefs.newDocumentTree("未命名导图"),
                                            folderId = folderId,
                                            structure = AppearancePrefs.selectedStructure(),
                                        )
                                        editorOrigin = null
                                        editorClosing = false
                                        routeName = AppRoute.EDITOR.name
                                    },
                                    onFolderFilterChanged = { homeFolderId = it },
                                    showNewDoc = showNewDoc,
                                    onDismissNewDoc = { homeOverlay = HomeOverlay.None },
                                    showCreateDoc = showCreateDoc,
                                    onDismissCreateDoc = { homeOverlay = HomeOverlay.None },
                                    onCreateDocWith = { structure, template, connector ->
                                        homeOverlay = HomeOverlay.None
                                        // 1.3.110: the connector is a global setting, so
                                        // the dialog's pick is applied for this map.
                                        AppearancePrefs.setConnectorStyle(connector)
                                        val title = "未命名导图"
                                        editingTitle = title
                                        editingDocId = Library.create(
                                            title,
                                            template.build(title),
                                            folderId = homeFolderId,
                                            structure = structure,
                                        )
                                        editorOrigin = null
                                        editorClosing = false
                                        routeName = AppRoute.EDITOR.name
                                    },
                                    backdrop = backdrop,
                                    selectedKey = selectedKey,
                                    onSelectKey = { selectedKey = it },
                                    folderNameRequest = folderNameRequest,
                                    onFolderNameRequest = { folderNameRequest = it },
                                    folderAction = folderAction,
                                    onFolderAction = { folderAction = it },
                                    confirmDeleteFolder = confirmDeleteFolder,
                                    onConfirmDeleteFolder = { confirmDeleteFolder = it },
                                    dockedSidebarOpen = dockedSidebarOpen,
                                    onToggleSidebar = {
                                        // Expanded: collapse/expand the docked card.
                                        // Otherwise: the shell drawer (the only sidebar).
                                        if (layout.isExpanded) {
                                            dockedSidebarOpen = !dockedSidebarOpen
                                        } else {
                                            homeOverlay = HomeOverlay.Sidebar
                                        }
                                    },
                                    // 1.3.6: the picker can hand over a single source or a
                                    // bundle; both go through the one import path.
                                    onImportSources = { sources -> importSources(sources) },
                                    // 1.3.111: OPML / XMind are parsed in HomeScreen
                                    // (`:core` readers); the shell creates the document and
                                    // opens it, exactly like a `.hgmind` import.
                                    onImportTree = { title, root ->
                                        val id = Library.create(
                                            title = title,
                                            tree = root,
                                            folderId = homeFolderId,
                                            structure = AppearancePrefs.selectedStructure(),
                                        )
                                        editingTitle = title
                                        editingDocId = id
                                        editorOrigin = null
                                        editorClosing = false
                                        routeName = AppRoute.EDITOR.name
                                    },
                                    // 1.3.111: the five AI rows of the import sheet.
                                    // The AI page owns the pickers and the models, so the
                                    // home side only routes (and the page fires the entry).
                                    onGoAi = { entry ->
                                        aiEntry = entry
                                        editorOrigin = null
                                        editorClosing = false
                                        routeName = AppRoute.AI.name
                                    },
                                    gridState = homeGridState,
                                    sidebarScroll = homeSidebarScroll,
                                )

                                // U5 (N10): first-run guide. Finishing it writes the
                                // nickname (N9) and marks the guide done; from then on
                                // the launch route is HOME. Debug can replay it.
                                AppRoute.OOBE -> OobeScreen(
                                    onFinished = { nickname ->
                                        if (nickname.isNotBlank()) {
                                            AppearancePrefs.applyProfileName(nickname)
                                        }
                                        AppearancePrefs.applyOobeDone()
                                        LogRecorder.i(
                                            "OOBE",
                                            "finished nickname=${nickname.isNotBlank()}",
                                        )
                                        routeName = AppRoute.HOME.name
                                    },
                                )
                                AppRoute.AI -> AiAssistScreen(
                                    backdrop = backdrop,
                                    composer = aiComposer,
                                    // 1.3.111: a row of the home 「导入」 sheet asked for
                                    // this entry; the page fires it once and clears it.
                                    pendingEntry = aiEntry,
                                    onPendingEntryConsumed = { aiEntry = null },
                                    scope = aiPageScope,
                                    onCreateDocFromText = { title, markdown ->
                                        // P8-lite: text -> tree by the preset rules, then the
                                        // normal new-document path so undo/back/listing all work.
                                        val tree = MarkdownText.toTree(title, markdown)
                                        editingTitle = title
                                        editingDocId = Library.create(
                                            title,
                                            tree,
                                            structure = AppearancePrefs.selectedStructure(),
                                        )
                                        editorOrigin = null
                                        editorClosing = false
                                        routeName = AppRoute.EDITOR.name
                                    },
                                )
                                AppRoute.CHAT -> com.huiguang.mindmap.ui.chat.ChatScreen(
                                    backdrop = backdrop,
                                    state = chatState,
                                    onCreateDocFromText = { title, markdown ->
                                        val tree = MarkdownText.toTree(title, markdown)
                                        editingTitle = title
                                        editingDocId = Library.create(
                                            title,
                                            tree,
                                            structure = AppearancePrefs.selectedStructure(),
                                        )
                                        editorOrigin = null
                                        editorClosing = false
                                        routeName = AppRoute.EDITOR.name
                                    },
                                )
                                AppRoute.SETTINGS -> SettingsScreen(
                                    backdrop = backdrop,
                                    appVersion = remember {
                                        runCatching {
                                            packageManager.getPackageInfo(packageName, 0).versionName
                                        }.getOrNull().orEmpty()
                                    },
                                    onOpenModels = { role ->
                                        modelsRole = role.name
                                        routeName = AppRoute.MODELS.name
                                    },
                                    scroll = settingsScroll,
                                    categoryIndex = settingsCategory,
                                    onCategoryChange = { settingsCategory = it },
                                    phoneCategory = phoneSettingsCategory?.let { name ->
                                        com.huiguang.mindmap.ui.settings.SettingsCategory.entries
                                            .firstOrNull { it.name == name }
                                    },
                                    onPhoneCategoryChange = { cat -> phoneSettingsCategory = cat?.name },
                                    onOpenDebug = { routeName = AppRoute.DEBUG.name },
                                )
                                AppRoute.MODELS -> ModelManagerScreen(
                                    backdrop = backdrop,
                                    onBack = { routeName = AppRoute.SETTINGS.name },
                                    role = ModelRole.entries.firstOrNull { it.name == modelsRole },
                                )
                                AppRoute.DEBUG -> DebugScreen(
                                    onBack = {
                                        settingsCategory =
                                            com.huiguang.mindmap.ui.settings.SettingsCategory.ABOUT.ordinal
                                        routeName = AppRoute.SETTINGS.name
                                    },
                                )

                                // Handled by the overlay below, never by AnimatedContent.
                                AppRoute.EDITOR -> Unit
                            }
                            }
                        }

                        // One-shot: the editor is drawn over the (still visible) home
                        // page, scaled from the tapped card to full screen.
                        if (route == AppRoute.EDITOR) {
                            EditorReveal(
                                origin = editorOrigin,
                                windowSize = windowPx,
                                closing = editorClosing,
                                onCloseFinished = {
                                    routeName = AppRoute.HOME.name
                                    editorClosing = false
                                },
                            ) {
                                // 压测文档：docId "stress<count>"; "stress" alone means 200.
                                val stressCount = remember(editingDocId) {
                                    if (!editingDocId.startsWith("stress")) {
                                        0
                                    } else {
                                        editingDocId.removePrefix("stress").toIntOrNull() ?: 200
                                    }
                                }
                                val root = remember(editingDocId, editingTitle) {
                                    if (stressCount > 0) {
                                        SampleDocs.stress(stressCount)
                                    } else {
                                        Library.find(editingDocId)?.tree
                                            ?: SampleDocs.blank(editingTitle)
                                    }
                                }
                                EditorScreen(
                                    root = root,
                                    title = editingTitle,
                                    onBack = { editorClosing = true },
                                    onTreeChanged = { tree ->
                                        if (stressCount == 0) Library.updateTree(editingDocId, tree)
                                    },
                                    // 结构 lives on the document; the editor previews it
                                    // locally and writes back through this callback.
                                    structure = Library.find(editingDocId)?.structure ?: Structure.MIND,
                                    onStructureChanged = { next ->
                                        if (stressCount == 0) Library.setStructure(editingDocId, next)
                                    },
                                    canvasPattern = Library.find(editingDocId)?.canvasPattern ?: 0,
                                    canvasPaper = Library.find(editingDocId)?.canvasPaper,
                                    onCanvasStyleChanged = { pattern, paper ->
                                        if (stressCount == 0) {
                                            Library.setCanvasStyle(editingDocId, pattern, paper)
                                        }
                                    },
                                    // D6: node images are stored per document.
                                    docId = editingDocId,
                                    backdrop = backdrop,
                                )
                            }
                        }
                    }

                    // Overlay layer: sibling of the content layer, so the glass can sample it.
                    if (route.isPrimary) {
                        BottomBar(
                            current = route,
                            onSelect = { routeName = it.name },
                            backdrop = backdrop,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .navigationBarsPadding()
                                .padding(
                                    start = layout.gutter,
                                    end = layout.gutter,
                                    bottom = layout.gutter,
                                ),
                        )
                        if (route == AppRoute.HOME) {
                            // The drawer's scrim has to cover the FAB while the drawer
                            // is open. Rather than fight z-order (the FAB must be on
                            // top when closed), the FAB is simply not composed then —
                            // "FAB not tappable" by construction (8.19-2).
                            if (homeOverlay != HomeOverlay.Sidebar) {
                                HomeFab(
                                    expanded = fabExpanded,
                                    onToggle = {
                                        homeOverlay = if (fabExpanded) {
                                            HomeOverlay.None
                                        } else {
                                            HomeOverlay.FabMenu
                                        }
                                    },
                                    onQuickNew = {
                                        homeOverlay = HomeOverlay.None
                                        editingTitle = "未命名导图"
                                        editingDocId = Library.create(
                                            "未命名导图",
                                            AppearancePrefs.newDocumentTree("未命名导图"),
                                            folderId = homeFolderId,
                                            structure = AppearancePrefs.selectedStructure(),
                                        )
                                        // No card to grow from (and never reuse the last one).
                                        editorOrigin = null
                                        editorClosing = false
                                        routeName = AppRoute.EDITOR.name
                                    },
                                    onNewDoc = { homeOverlay = HomeOverlay.CreateDoc },
                                    onImport = {
                                        homeOverlay = HomeOverlay.NewDoc
                                    },
                                    backdrop = backdrop,
                                )
                            }
                            // Shell-level drawer: Compact / Medium only. Expanded uses
                            // the docked card + the same ≡ toggle; opening the drawer
                            // over a docked card is the "two panels" tablet bug.
                            ShellSidebarDrawer(
                                open = homeOverlay == HomeOverlay.Sidebar && !layout.isExpanded,
                                onDismiss = { homeOverlay = HomeOverlay.None },
                            ) {
                                // 1.3.91: the drawer is a shell overlay (outside the page
                                // provider), so hand it the shell backdrop — it samples the
                                // content layer, which gives the drawer real material.
                                CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
                                LibrarySidebar(
                                    collapsed = false,
                                    // 1.3.37 (N20): phone drawer matches the tablet's
                                    // docked card — no second "≡ 绘光" header, just the
                                    // library items + folders. Scrim tap still closes.
                                    showHeader = false,
                                    selectedKey = selectedKey,
                                    onSelectKey = {
                                        selectedKey = it
                                        homeOverlay = HomeOverlay.None
                                    },
                                    folders = libraryFolders,
                                    onCreateFolder = {
                                        homeOverlay = HomeOverlay.None
                                        folderNameRequest = FolderNameTarget(null, "", null)
                                    },
                                    onFolderLongPress = { folder ->
                                        homeOverlay = HomeOverlay.None
                                        folderAction = folder
                                    },
                                    onToggle = { homeOverlay = HomeOverlay.None },
                                    expandedWidth = layout.drawerWidth,
                                    scrollState = homeSidebarScroll,
                                )
                                }
                            }
                        }
                    }
                    }
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptIncoming(intent)
    }

    /**
     * 1.3.6: pulls the file URI out of a VIEW / SEND intent.
     *
     * - "用绘光打开" arrives as [Intent.ACTION_VIEW] with the URI in `data`;
     * - "分享到绘光" arrives as [Intent.ACTION_SEND] with the URI in `EXTRA_STREAM`
     *   (newer senders only fill `ClipData`).
     *
     * Nothing is read here — `onCreate` runs before the composition, so the URI is
     * parked and consumed by the import effect.
     */
    private fun acceptIncoming(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND) return
        val uri: Uri? = if (action == Intent.ACTION_VIEW) {
            intent.data
        } else {
            @Suppress("DEPRECATION")
            (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        }
        if (uri == null) {
            LogRecorder.i("IMPORT", "intent $action carries no file uri")
            return
        }
        LogRecorder.i("IMPORT", "incoming action=$action type=${intent.type} uri=$uri")
        incomingFile.value = uri.toString()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The system re-shows the bar whenever the window regains focus.
        if (hasFocus) hideSystemNavigationBar()
    }

    /**
     * Non-composable system-dark check for `onCreate`, before the first composition.
     * Inside compositions use `isSystemInDarkTheme()` instead.
     */
    private fun systemInDarkMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /**
     * Edge-to-edge with system-bar icons matching the **in-app** theme. Calling this
     * again is safe: `enableEdgeToEdge` only re-applies the window flags/appearance,
     * so the theme switch can repaint the icons without recreating the Activity.
     */
    private fun applySystemBarStyle(dark: Boolean) {
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = style,
            navigationBarStyle = style,
        )
    }

    /**
     * `config_navBarInteractionMode`: 2 = gesture navigation, 0/1 = three-button.
     * It is a hidden framework resource, but it is the only reliable way to tell
     * the two modes apart. Unknown -> do **not** hide, so a three-button device can
     * never lose its Back/Home/Recents buttons.
     */
    private fun usesGestureNavigation(): Boolean {
        val id = resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
        if (id == 0) return false
        return runCatching { resources.getInteger(id) == 2 }.getOrDefault(false)
    }

    /**
     * Drops the system gesture pill at the bottom of the window (it read as a stray
     * white bar in windowed/small-window mode). Only under gesture navigation —
     * Gesture navigation keeps working: edge swipes re-show the bar transiently.
     */
    private fun hideSystemNavigationBar() {
        if (!usesGestureNavigation()) return
        window.insetsController?.apply {
            hide(WindowInsets.Type.navigationBars())
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    /**
     * 1.3.36: ask the window for the panel's highest refresh mode when the in-app
     * 高刷新率 switch is on (and release the request when it is off). The platform
     * and the user's system 刷新率 setting still decide the actual mode — this only
     * stops the app from being pinned to the 60Hz default.
     */
    private fun applyRefreshRateRequest() {
        runCatching {
            val dm = getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
            val modes = display.supportedModes
            if (modes.isEmpty()) return
            val best = if (AppearancePrefs.highRefreshRate) {
                modes.maxByOrNull { it.refreshRate }
            } else {
                null
            }
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = best?.modeId ?: 0
                preferredRefreshRate = best?.refreshRate ?: 0f
            }
            if (Build.VERSION.SDK_INT >= 35) {
                val rate = best?.refreshRate ?: 0f
                window.decorView.post { window.decorView.setRequestedFrameRate(rate) }
            }
            LogRecorder.i(
                "REFRESH",
                "enabled=${best != null} mode=${best?.modeId} rate=${best?.refreshRate}",
            )
        }
    }
}

/**
 * The one-shot transition, built as **two layers**:
 *
 * - lower layer = the home **card**. It does not animate: its 1dp border, white
 *   surface and title stay where they are.
 * - upper layer = the **map**. The editor is drawn scaled into the card's rect and
 *   grows to the whole window, so the map *covers the title* for the whole flight and
 *   the card is what the exit reveals.
 *
 * 1.3.10: the map lands **one hairline inside** the card, so the card's own border
 * stays visible around it right to the end — that is why the layer no longer needs a
 * drawn border at rest (1.3.8 drew one and ended up with two edges). While the layer
 * is larger than the card (mid-flight) it draws its own hairline so the frame is still
 * visible as it grows; that one fades out again over the last stretch.
 *
 * The flight is 340ms `LinearOutSlowInEasing` in both directions (1.3.7: the old
 * accelerate-out exit read as "calm, then a sudden burst, then a hard stop"). Only
 * scale/translate/alpha and the corner radius change, read inside `graphicsLayer` /
 * the draw phase, so nothing re-lays-out and the editor never recomposes.
 */
@Composable
private fun EditorReveal(
    origin: Rect?,
    windowSize: Size,
    closing: Boolean,
    onCloseFinished: () -> Unit,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(if (origin == null) 1f else 0f) }
    // 1 = opaque. The entrance is not faded (the layer starts card-sized; fading it
    // would wash the home page). The exit dissolves for the last [DISSOLVE] ms, when
    // the rect is ≈ card-sized again, which cross-fades the map into the real card.
    val fade = remember { Animatable(1f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val cardCornerPx = with(density) { GlassTokens.Radius.card.toPx() }
    val hairlinePx = with(density) { Hyper.Stroke.hairline.toPx() }
    val dark = AppearancePrefs.darkTheme(isSystemInDarkTheme())
    val tones = Hyper.tones(dark, AppearancePrefs.selectedColorTheme().accent(dark))
    // The rect the map lands on: the card, inset by its own border.
    val landing = remember(origin, hairlinePx) {
        origin?.let {
            Rect(
                it.left + hairlinePx,
                it.top + hairlinePx,
                it.right - hairlinePx,
                it.bottom - hairlinePx,
            )
        }
    }

    // Exit-only dissolve, time-based on purpose: with a decelerate curve the last 12%
    // of the *value* takes ~a third of the time, and a value-driven fade would ghost.
    LaunchedEffect(closing) {
        if (origin == null || !closing) return@LaunchedEffect
        fade.animateTo(
            targetValue = 0f,
            animationSpec = tween(
                durationMillis = DISSOLVE,
                delayMillis = (GlassTokens.Motion.hero - DISSOLVE).coerceAtLeast(0),
            ),
        )
    }

    LaunchedEffect(closing) {
        if (origin == null || windowSize.width <= 0f || windowSize.height <= 0f) {
            // Opened from the FAB (no card) or the size is not known yet: appear.
            progress.snapTo(1f)
            if (closing) {
                // Nothing to fly into — dissolve instead of a one-frame cut.
                fade.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = GlassTokens.Motion.fast,
                        easing = LinearOutSlowInEasing,
                    ),
                )
                onCloseFinished()
            }
            return@LaunchedEffect
        }
        progress.animateTo(
            targetValue = if (closing) 0f else 1f,
            animationSpec = tween(
                durationMillis = GlassTokens.Motion.hero,
                easing = LinearOutSlowInEasing,
            ),
        )
        if (closing) onCloseFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val start = landing
                if (start == null) {
                    alpha = fade.value
                } else {
                    val p = progress.value
                    val startX = start.width / windowSize.width
                    val startY = start.height / windowSize.height
                    scaleX = startX + (1f - startX) * p
                    scaleY = startY + (1f - startY) * p
                    // Scaled about the top-left corner, so translating by the landing
                    // rect's top-left (and back to 0) lands it exactly on that rect.
                    translationX = start.left * (1f - p)
                    translationY = start.top * (1f - p)
                    transformOrigin = TransformOrigin(0f, 0f)

                    // The card's corner (minus its border) when the map lands, square
                    // at full screen. The shape is in layer space *before* the scale,
                    // so divide by the scale to keep the on-screen radius honest.
                    shape = RoundedCornerShape(
                        heroRadiusPx(
                            (cardCornerPx - hairlinePx).coerceAtLeast(0f),
                            start,
                            windowSize,
                            p,
                        ).toDp(),
                    )
                    clip = true
                    alpha = fade.value
                }
            }
            // Mid-flight the layer is wider than the card, so the card's own border is
            // underneath it — draw the frame here instead, and hand it back to the card
            // at both ends (in: the card's border is the visible one; out: full screen
            // has no frame).
            .drawWithContent {
                drawContent()
                val start = landing ?: return@drawWithContent
                val p = progress.value
                val borderAlpha = ((p / BORDER_IN).coerceAtMost(1f)) *
                    (((BORDER_OUT - p) / (BORDER_OUT - BORDER_OUT_FROM)).coerceIn(0f, 1f))
                if (borderAlpha <= 0.01f) return@drawWithContent
                val scale = heroAverageScale(start, windowSize, p)
                val radius = heroRadiusPx(
                    (cardCornerPx - hairlinePx).coerceAtLeast(0f), start, windowSize, p,
                )
                val stroke = (hairlinePx / scale).coerceAtLeast(1f)
                drawRoundRect(
                    color = tones.border.copy(alpha = tones.border.alpha * borderAlpha),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius((radius - stroke / 2f).coerceAtLeast(0f)),
                    style = Stroke(width = stroke),
                )
            },
    ) {
        // The home page stays composed underneath during the flight, so the editor
        // needs its own copy of the background — otherwise cards would show through.
        MeshBackground()
        content()
    }
}

/** On-screen scale of the flying layer at progress [p] (1 = full window). */
private fun heroAverageScale(origin: Rect, windowSize: Size, p: Float): Float {
    val sx = origin.width / windowSize.width
    val sy = origin.height / windowSize.height
    val ax = sx + (1f - sx) * p
    val ay = sy + (1f - sy) * p
    return ((ax + ay) / 2f).coerceAtLeast(0.01f)
}

/** Layer-space radius that keeps [targetPx] on screen at [p]. */
private fun heroRadiusPx(targetPx: Float, origin: Rect, windowSize: Size, p: Float): Float =
    targetPx * (1f - p) / heroAverageScale(origin, windowSize, p)

/** Length of the exit cross-fade back into the card, in ms. */
private const val DISSOLVE = 90

/** The layer's own hairline fades in over the first few percent... */
private const val BORDER_IN = 0.12f

/** ...holds, then fades out between these two, so a full-screen editor has no frame. */
private const val BORDER_OUT_FROM = 0.55f
private const val BORDER_OUT = 0.90f



