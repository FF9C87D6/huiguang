package com.huiguang.mindmap.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.SampleDocs
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.Prefs

enum class ThemeMode(val index: Int) {
    DARK(0),
    LIGHT(1),
    SYSTEM(2);

    companion object {
        fun of(index: Int) = entries.getOrElse(index) { SYSTEM }
    }
}

/** P5-2 外观: how strong the mesh blobs are. Only alpha changes, never layout. */
enum class BackgroundStrength(val index: Int, val factor: Float) {
    LOW(0, 0.55f),
    MEDIUM(1, 1f),
    HIGH(2, 1.45f);

    companion object {
        fun of(index: Int) = entries.getOrElse(index) { MEDIUM }
    }
}

/** P5-2 画布: global multiplier on every node's label size. */
enum class NodeFontSize(val index: Int, val scale: Float) {
    SMALL(0, 0.9f),
    MEDIUM(1, 1f),
    LARGE(2, 1.15f);

    companion object {
        fun of(index: Int) = entries.getOrElse(index) { MEDIUM }
    }
}

/** P5-2 画布: connector geometry. Stroke width and colour are unchanged. */
enum class ConnectorStyle(val index: Int) {
    CURVE(0),
    ELBOW(1),
    STRAIGHT(2);

    companion object {
        fun of(index: Int) = entries.getOrElse(index) { CURVE }
    }
}

/** 画布样式: the texture of the map's paper. */
enum class CanvasPattern(val index: Int, val label: String) {
    SOLID(0, "纯色"),
    DOTS(1, "点阵"),
    GRID(2, "网格");

    companion object {
        fun of(index: Int) = entries.getOrElse(index) { SOLID }
    }
}

/** P5-2 新建: the tree a brand-new document starts with. */
enum class DefaultTemplate(val index: Int, val label: String) {
    BLANK(0, "空白"),
    CLASSIC(1, "经典"),
    SPLIT(2, "分叉");

    companion object {
        fun of(index: Int) = entries.getOrElse(index) { BLANK }
    }

    fun build(title: String): MindNode = when (this) {
        BLANK -> SampleDocs.blank(title)
        CLASSIC -> SampleDocs.classic(title)
        SPLIT -> SampleDocs.split(title)
    }
}

/** U3 (N3): the home page's backdrop — the mesh, a flat colour, or a picked image. */
enum class HomeBackground(val index: Int, val label: String) {
    DEFAULT(0, "默认"),
    COLOR(1, "纯色"),
    IMAGE(2, "图片");

    companion object {
        fun of(index: Int) = entries.getOrElse(index) { DEFAULT }
    }
}

/**
 * Global appearance / canvas state. Lives outside composition so the settings page
 * can flip it and the whole app (theme + glass + canvas) follows immediately.
 *
 * Storage goes through [AppPlatform.prefs], so this file never imports Android.
 */
/** 1.3.101: factory colours for the editable quick presets (0xRRGGBB). */
val DEFAULT_COLOR_PRESETS = listOf(0x5B8DEF, 0x34C759, 0xFF9500, 0xAF52DE)

object AppearancePrefs {
    /** N15: how long a press must be held before the node menu arms. */
    const val MIN_LONG_PRESS_MS = 150
    const val MAX_LONG_PRESS_MS = 800
    const val DEFAULT_LONG_PRESS_MS = 300

    /** 1.3.45: watermark size window, in percent of the export's short side. */
    const val MIN_WATERMARK_PERCENT = 4
    const val MAX_WATERMARK_PERCENT = 16
    const val DEFAULT_WATERMARK_PERCENT = 8

    private const val FILE = "che_appearance"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_COLOR_THEME = "color_theme"
    private const val KEY_MATERIAL = "advanced_material"
    private const val KEY_BACKGROUND = "background_strength"
    private const val KEY_FONT = "node_font_size"
    private const val KEY_CONNECTOR = "connector_style"
    private const val KEY_TEMPLATE = "default_template"
    private const val KEY_STRUCTURE = "default_structure"
    private const val KEY_DUAL_PANE = "dual_pane"
    private const val KEY_HIGH_REFRESH = "high_refresh"
    private const val KEY_DOC_SORT = "doc_sort"
    private const val KEY_DOC_SORT_DESC = "doc_sort_desc"
    private const val KEY_OCR_MODEL = "selected_ocr_model"
    private const val KEY_VLM_MODEL = "selected_vlm_model"
    private const val KEY_LLM_MODEL = "selected_llm_model"
    private const val KEY_CHAT_MODEL = "selected_chat_model"
    private const val KEY_CHAT_TEMPERATURE = "chat_temperature"
    private const val KEY_CHAT_TOP_P = "chat_top_p"
    private const val KEY_CHAT_TOP_K = "chat_top_k"
    private const val KEY_CHAT_MAX_TOKENS = "chat_max_tokens"
    private const val KEY_CHAT_CONTEXT = "chat_context_tokens"
    private const val KEY_CHAT_THINKING = "chat_thinking"
    private const val KEY_CHAT_SYSTEM_PROMPT = "chat_system_prompt"
    private const val KEY_LONG_PRESS = "long_press_ms"
    private const val KEY_PROFILE_NAME = "profile_name"
    private const val KEY_AVATAR_VERSION = "avatar_version"
    private const val KEY_TOOLBAR_X = "text_toolbar_x"
    private const val KEY_TOOLBAR_Y = "text_toolbar_y"
    private const val KEY_EXPORT_WATERMARK = "export_watermark"
    private const val KEY_WATERMARK_PERCENT = "watermark_percent"
    private const val KEY_MATERIAL_STYLE = "material_style"
    private const val KEY_MATERIAL_PLAIN = "material_plain"
    private const val KEY_MATERIAL_FROSTED = "material_frosted"
    private const val KEY_MATERIAL_GLASS = "material_glass"
    private const val KEY_DIALOG_MATERIAL = "dialog_material"
    private const val KEY_COLOR_PRESETS = "color_presets"
    private const val KEY_OOBE_DONE = "oobe_done"
    private const val KEY_HOME_BG_KIND = "home_bg_kind"
    private const val KEY_HOME_BG_COLOR = "home_bg_color"
    private const val KEY_HOME_BG_DIM = "home_bg_dim"
    private const val KEY_HOME_BG_BLUR = "home_bg_blur"
    private const val KEY_HOME_BG_VERSION = "home_bg_version"
    private const val KEY_CUSTOM_THEME = "custom_theme_colors"

    /** 1.3.101: how many editable quick-colour presets every picker shows. */
    const val COLOR_PRESET_COUNT = 4

    /**
     * 1.3.133 主题色自定义: four slots — 强调色 + 三个 Mesh 光斑. A slot stored as
     * `0` is 留空 and falls back to the accent (see `CustomThemeColors`).
     */
    const val CUSTOM_THEME_SLOT_COUNT = 4

    private var prefs: Prefs? = null

    var themeMode by mutableIntStateOf(ThemeMode.SYSTEM.index)
        private set

    /** P5-3 外观: accent + mesh blob colour set. */
    var colorTheme by mutableIntStateOf(ColorTheme.CHE_BLUE.index)
        private set

    /**
     * 1.3.133 主题色自定义: four slots as 0xRRGGBB, `0` = 留空. Read by
     * `CustomThemeColors` while [colorTheme] is `CUSTOM`; every empty slot falls back
     * to the accent, which is what makes "fill one slot" a single-colour glow.
     */
    var customThemeSlots by mutableStateOf(List(CUSTOM_THEME_SLOT_COUNT) { 0 })
        private set

    /** When false the whole app drops real blur / sampling and uses flat surfaces. */
    var advancedMaterial by mutableStateOf(true)
        private set

    /**
     * 1.3.101: user-editable quick-colour presets (ARGB 0xRRGGBB). First tap applies
     * the colour, tapping the active one again lets the user replace it.
     */
    var customColorPresets by mutableStateOf(DEFAULT_COLOR_PRESETS)
        private set

    /**
     * 材质系统 v2 (P0.5/P1): which of the three tiers every floating surface uses.
     * Only read while [advancedMaterial] is on; off = FADE regardless of this.
     */
    var materialStyle by mutableIntStateOf(MaterialStyle.PLAIN.index)
        private set

    /** Per-tier parameters. Each tier keeps its own edits (07 §7.3). */
    var plainMaterialParams by mutableStateOf(MaterialParams.defaultFor(MaterialStyle.PLAIN))
        private set

    /**
     * P3: do dialogs / panels follow the material tier? Off keeps them flat.
     * Compose `Popup` (menus, text toolbar) can never sample the window behind it,
     * so those stay plain regardless of this switch.
     */
    var dialogMaterial by mutableStateOf(true)
        private set

    var frostedMaterialParams by mutableStateOf(MaterialParams.defaultFor(MaterialStyle.FROSTED))
        private set

    var glassMaterialParams by mutableStateOf(MaterialParams.defaultFor(MaterialStyle.GLASS))
        private set

    var backgroundStrength by mutableIntStateOf(BackgroundStrength.MEDIUM.index)
        private set

    // ---------- U3 (N3): home backdrop ----------

    /** U3: six quick colours for 纯色 — light and dark picks are both represented. */
    val HOME_BG_COLORS = listOf(
        0xFFFFFF, 0xF3F0EA, 0xDCE8FB, 0xE6F2EC, 0x14171C, 0x0E1B2A,
    )

    /** U3: darkest allowed dim — beyond this the cards start to lose contrast. */
    const val MAX_HOME_BG_DIM = 70

    /** 1.3.127: the wallpaper's blur radius, in dp (0 = sharp). */
    const val MAX_HOME_BG_BLUR = 40

    /** U3: 默认（网格光斑）/ 纯色 / 图片, **home page only**. */
    var homeBackground by mutableIntStateOf(HomeBackground.DEFAULT.index)
        private set

    var homeBackgroundColor by mutableIntStateOf(HOME_BG_COLORS.first())
        private set

    /** U3: black veil over the colour/image, in percent (0–70). */
    var homeBackgroundDim by mutableIntStateOf(20)
        private set

    /**
     * 1.3.127: wallpaper blur in dp (0–40). Only meaningful for 图片; a flat colour has
     * nothing to blur, so the slider is hidden in that mode.
     */
    var homeBackgroundBlur by mutableIntStateOf(0)
        private set

    /**
     * U3: bumped when the image file is replaced or removed. The home layer only keeps
     * the decoded bitmap, so this counter is what tells it to read the file again.
     */
    var homeBackgroundVersion by mutableIntStateOf(0)
        private set

    var nodeFontSize by mutableIntStateOf(NodeFontSize.MEDIUM.index)
        private set

    var connectorStyle by mutableIntStateOf(ConnectorStyle.CURVE.index)
        private set

    var defaultTemplate by mutableIntStateOf(DefaultTemplate.BLANK.index)
        private set

    /**
     * 新建 → 默认结构: which 结构 a brand-new document starts with. Each document
     * keeps its own copy afterwards (changed in the editor's style card), so this is
     * only the seed — same idea as [defaultTemplate].
     */
    var defaultStructure by mutableIntStateOf(Structure.MIND.ordinal)
        private set

    /**
     * P9-2: on Expanded, open the editor with canvas + outline side by side.
     * Off keeps the single-page 导图/大纲 switch on every window size.
     */
    var dualPaneEnabled by mutableStateOf(true)
        private set

    /**
     * 1.3.36: when on, the shell asks the window for the panel's highest refresh
     * mode, so Compose animations can vsync at 120/144 instead of the platform's
     * 60Hz default. MIUI shows "跟随应用内设置" for the app in its high-refresh list;
     * this is that in-app setting. The system's 刷新率 choice still wins.
     */
    var highRefreshRate by mutableStateOf(true)
        private set

    /**
     * N15: hold time before a node press arms the menu. Shorter feels snappier but
     * fires while the finger is still settling; the editor also uses it as the
     * length of the "press to grow" animation, so the two never disagree.
     */
    var longPressMs by mutableIntStateOf(DEFAULT_LONG_PRESS_MS)
        private set

    /** Library grid order: 0 = name, 1 = created, 2 = last opened (see DocSort). */
    var docSort by mutableStateOf(1)
        private set

    var docSortDescending by mutableStateOf(true)
        private set

    /**
     * P1.51: the model the AI page uses. Empty means "not chosen yet" — the page then
     * falls back to the first ready model of that role. Only the id is stored; the
     * catalogue stays the source of truth, and the page re-checks readiness on entry.
     */
    var selectedOcrModelId by mutableStateOf("")
        private set

    var selectedVlmModelId by mutableStateOf("")
        private set

    /** P8: which text model the 文本对话 page runs (empty = first ready one). */
    var selectedLlmModelId by mutableStateOf("")
        private set

    /**
     * 1.3.81: the 对话 page's model and generation knobs. The page is a free chat —
     * no preset prompt, every parameter adjustable — so these live here rather than
     * in the model spec. Changing a value applies to the next message; the platform
     * rebuilds only what is needed (engine vs conversation).
     */
    var selectedChatModelId by mutableStateOf("")
        private set

    var chatTemperature by mutableStateOf(0.7f)
        private set

    var chatTopP by mutableStateOf(0.95f)
        private set

    var chatTopK by mutableIntStateOf(40)
        private set

    var chatMaxTokens by mutableIntStateOf(768)
        private set

    var chatContextTokens by mutableIntStateOf(4096)
        private set

    var chatThinking by mutableStateOf(false)
        private set

    /** Empty = no system prompt at all (the page's default). */
    var chatSystemPrompt by mutableStateOf("")
        private set

    /**
     * N9 (本地名片): the nickname shown on the card and, later, in the OOBE page and
     * the export watermark. Empty = not set yet (the UI shows a placeholder).
     */
    var profileName by mutableStateOf("")
        private set

    /**
     * N9: bumped every time the avatar is replaced or removed. The avatar itself is
     * one JPEG behind `Platform.loadAvatar()`; this int only tells the card to reload
     * it, so the preference store never holds image bytes.
     */
    var avatarVersion by mutableIntStateOf(0)
        private set

    /**
     * U5 (N10): has the four-page first-run guide been finished or skipped?
     *
     * Default is `false`, but a fresh install is the only thing that shows it: an
     * install that already owns maps predates the guide, so `MainActivity` marks it
     * done at startup instead of interrupting an existing user (see `03` P1.141).
     */
    var oobeDone by mutableStateOf(false)
        private set

    /**
     * 1.3.41: where the floating text toolbar was last parked, in **dp** from the
     * editor's top-left. `-1` = never dragged (the bar then sits bottom-centre).
     * One position for every document, as requested.
     */
    var textToolbarX by mutableIntStateOf(-1)
        private set

    var textToolbarY by mutableIntStateOf(-1)
        private set

    /**
     * D1: stamp the exported PNG/PDF with a signature (the local-card nickname and
     * avatar, or the map's title when no nickname is set). One switch for the whole
     * app — the editor's export sheet and 设置 → 导出全部（PDF）share it.
     */
    var exportWatermark by mutableStateOf(true)
        private set

    /**
     * 1.3.45: how big the full-page watermark is, as a percentage of the export's
     * **short side**. 8% is the default (a word spans roughly half the sheet); the
     * settings slider edits this, and PNG/PDF read the same value.
     */
    var watermarkPercent by mutableIntStateOf(DEFAULT_WATERMARK_PERCENT)
        private set

    /** Reads the stored values. Call once, after the platform is installed. */    fun load() {
        if (prefs != null) return
        val store = AppPlatform.current.prefs(FILE)
        prefs = store
        themeMode = store.getInt(KEY_THEME, ThemeMode.SYSTEM.index)
        colorTheme = store.getInt(KEY_COLOR_THEME, ColorTheme.CHE_BLUE.index)
            .coerceIn(0, ColorTheme.entries.lastIndex)
        customThemeSlots = store.getString(KEY_CUSTOM_THEME, "")
            .split(',')
            .mapNotNull { it.trim().takeIf(String::isNotEmpty)?.toIntOrNull(16) }
            .let { parsed -> List(CUSTOM_THEME_SLOT_COUNT) { parsed.getOrElse(it) { 0 } and 0xFFFFFF } }
        advancedMaterial = store.getBoolean(KEY_MATERIAL, true)
        backgroundStrength = store.getInt(KEY_BACKGROUND, BackgroundStrength.MEDIUM.index)
        homeBackground = store.getInt(KEY_HOME_BG_KIND, HomeBackground.DEFAULT.index)
            .coerceIn(0, HomeBackground.entries.lastIndex)
        homeBackgroundColor = store.getInt(KEY_HOME_BG_COLOR, HOME_BG_COLORS.first())
        homeBackgroundDim = store.getInt(KEY_HOME_BG_DIM, 20)
            .coerceIn(0, MAX_HOME_BG_DIM)
        homeBackgroundBlur = store.getInt(KEY_HOME_BG_BLUR, 0)
            .coerceIn(0, MAX_HOME_BG_BLUR)
        homeBackgroundVersion = store.getInt(KEY_HOME_BG_VERSION, 0)
        nodeFontSize = store.getInt(KEY_FONT, NodeFontSize.MEDIUM.index)
        connectorStyle = store.getInt(KEY_CONNECTOR, ConnectorStyle.CURVE.index)
        defaultTemplate = store.getInt(KEY_TEMPLATE, DefaultTemplate.BLANK.index)
        defaultStructure = store.getInt(KEY_STRUCTURE, Structure.MIND.ordinal)
        dualPaneEnabled = store.getBoolean(KEY_DUAL_PANE, true)
        highRefreshRate = store.getBoolean(KEY_HIGH_REFRESH, true)
        longPressMs = store.getInt(KEY_LONG_PRESS, DEFAULT_LONG_PRESS_MS)
            .coerceIn(MIN_LONG_PRESS_MS, MAX_LONG_PRESS_MS)
        docSort = store.getInt(KEY_DOC_SORT, 1)
        docSortDescending = store.getBoolean(KEY_DOC_SORT_DESC, true)
        selectedOcrModelId = store.getString(KEY_OCR_MODEL, "")
        selectedVlmModelId = store.getString(KEY_VLM_MODEL, "")
        selectedLlmModelId = store.getString(KEY_LLM_MODEL, "")
        selectedChatModelId = store.getString(KEY_CHAT_MODEL, "")
        chatTemperature = store.getInt(KEY_CHAT_TEMPERATURE, 70).coerceIn(0, 200) / 100f
        chatTopP = store.getInt(KEY_CHAT_TOP_P, 95).coerceIn(1, 100) / 100f
        chatTopK = store.getInt(KEY_CHAT_TOP_K, 40).coerceIn(1, 200)
        chatMaxTokens = store.getInt(KEY_CHAT_MAX_TOKENS, 768).coerceIn(64, 4096)
        chatContextTokens = store.getInt(KEY_CHAT_CONTEXT, 4096).coerceIn(1024, 8192)
        chatThinking = store.getBoolean(KEY_CHAT_THINKING, false)
        chatSystemPrompt = store.getString(KEY_CHAT_SYSTEM_PROMPT, "")
        profileName = store.getString(KEY_PROFILE_NAME, "")
        avatarVersion = store.getInt(KEY_AVATAR_VERSION, 0)
        oobeDone = store.getBoolean(KEY_OOBE_DONE, false)
        textToolbarX = store.getInt(KEY_TOOLBAR_X, -1)
        textToolbarY = store.getInt(KEY_TOOLBAR_Y, -1)
        exportWatermark = store.getBoolean(KEY_EXPORT_WATERMARK, true)
        watermarkPercent = store.getInt(KEY_WATERMARK_PERCENT, DEFAULT_WATERMARK_PERCENT)
            .coerceIn(MIN_WATERMARK_PERCENT, MAX_WATERMARK_PERCENT)
        materialStyle = store.getInt(KEY_MATERIAL_STYLE, MaterialStyle.PLAIN.index)
            .coerceIn(0, MaterialStyle.entries.lastIndex)
        plainMaterialParams = MaterialParams.decode(store.getString(KEY_MATERIAL_PLAIN, ""), MaterialStyle.PLAIN)
        frostedMaterialParams = MaterialParams.decode(store.getString(KEY_MATERIAL_FROSTED, ""), MaterialStyle.FROSTED)
        glassMaterialParams = MaterialParams.decode(store.getString(KEY_MATERIAL_GLASS, ""), MaterialStyle.GLASS)
        dialogMaterial = store.getBoolean(KEY_DIALOG_MATERIAL, true)
        customColorPresets = store.getString(KEY_COLOR_PRESETS, "")
            .split(',')
            .mapNotNull { it.trim().takeIf(String::isNotEmpty)?.toIntOrNull(16) }
            .takeIf { it.size == COLOR_PRESET_COUNT }
            ?: DEFAULT_COLOR_PRESETS
    }

    /** 1.3.41: remember where the user parked the text toolbar (dp, editor-relative). */
    fun applyTextToolbarPosition(x: Int, y: Int) {
        textToolbarX = x
        textToolbarY = y
        prefs?.putInt(KEY_TOOLBAR_X, x)
        prefs?.putInt(KEY_TOOLBAR_Y, y)
    }

    /** N9: trims the nickname, caps it at 24 chars (one line on every window) and persists it. */
    fun applyProfileName(name: String) {
        val clean = name.trim().take(24)
        profileName = clean
        prefs?.putString(KEY_PROFILE_NAME, clean)
    }

    /** D1: turn the export signature on/off for every PNG/PDF export. */
    fun applyExportWatermark(enabled: Boolean) {
        exportWatermark = enabled
        prefs?.putBoolean(KEY_EXPORT_WATERMARK, enabled)
    }

    /** 1.3.45: watermark size, clamped to the 4–16 % window and persisted. */
    fun applyWatermarkPercent(value: Int) {
        val clamped = value.coerceIn(MIN_WATERMARK_PERCENT, MAX_WATERMARK_PERCENT)
        watermarkPercent = clamped
        prefs?.putInt(KEY_WATERMARK_PERCENT, clamped)
    }

    /** N9: call after the avatar file was written or deleted so the card reloads it. */
    fun bumpAvatar() {
        avatarVersion += 1
        prefs?.putInt(KEY_AVATAR_VERSION, avatarVersion)
    }

    /**
     * U5: the guide is done (finished or skipped). One-way on purpose — the Debug page
     * replays it by routing to `AppRoute.OOBE` again, which does not need a flag reset.
     */
    fun applyOobeDone() {
        oobeDone = true
        prefs?.putBoolean(KEY_OOBE_DONE, true)
    }

    fun setThemeMode(mode: ThemeMode) {
        themeMode = mode.index
        prefs?.putInt(KEY_THEME, mode.index)
    }

    fun setColorTheme(theme: ColorTheme) {
        colorTheme = theme.index
        prefs?.putInt(KEY_COLOR_THEME, theme.index)
    }

    /**
     * 1.3.133: set or clear one custom-theme slot (`null` = 留空). Persisted as a
     * comma-separated hex list, same shape as the quick presets.
     */
    fun applyCustomThemeSlot(index: Int, argb: Int?) {
        if (index !in 0 until CUSTOM_THEME_SLOT_COUNT) return
        val list = customThemeSlots.toMutableList()
        list[index] = argb?.let { it and 0xFFFFFF } ?: 0
        customThemeSlots = list
        prefs?.putString(KEY_CUSTOM_THEME, list.joinToString(",") { it.toString(16) })
    }

    /** 1.3.133: 清空 all four slots, so 自定义 falls back to the shipped blue. */
    fun clearCustomTheme() {
        customThemeSlots = List(CUSTOM_THEME_SLOT_COUNT) { 0 }
        prefs?.putString(KEY_CUSTOM_THEME, customThemeSlots.joinToString(",") { it.toString(16) })
    }

    /** True when at least one custom slot holds a colour. */
    fun customThemeHasAny(): Boolean = customThemeSlots.any { it != 0 }

    /** The selected colour theme, resolved for callers that need its colours. */
    fun selectedColorTheme(): ColorTheme = ColorTheme.of(colorTheme)

    fun applyAdvancedMaterial(enabled: Boolean) {
        advancedMaterial = enabled
        prefs?.putBoolean(KEY_MATERIAL, enabled)
    }

    /** 材质系统 v2: which of the three tiers every floating surface follows. */
    fun applyMaterialStyle(style: MaterialStyle) {
        materialStyle = style.index
        prefs?.putInt(KEY_MATERIAL_STYLE, style.index)
    }

    /** 1.3.101: replace one editable quick preset (masked to 0xRRGGBB). */
    fun applyCustomPreset(index: Int, argb: Int) {
        val list = customColorPresets.toMutableList()
        if (index !in list.indices) return
        list[index] = argb and 0xFFFFFF
        customColorPresets = list
        prefs?.putString(KEY_COLOR_PRESETS, list.joinToString(",") { it.toString(16) })
    }

    /** The selected tier, resolved for callers that need its semantics. */
    fun selectedMaterialStyle(): MaterialStyle = MaterialStyle.of(materialStyle)

    /** The selected tier's parameters, clamped to the hard ceilings. */
    fun selectedMaterialParams(): MaterialParams = materialParams(selectedMaterialStyle())

    fun materialParams(style: MaterialStyle): MaterialParams = when (style) {
        MaterialStyle.PLAIN -> plainMaterialParams
        MaterialStyle.FROSTED -> frostedMaterialParams
        MaterialStyle.GLASS -> glassMaterialParams
    }

    /** Updates one tier's parameters (persisted, clamped). */
    fun applyMaterialParams(style: MaterialStyle, params: MaterialParams) {
        val clamped = params.clamped()
        when (style) {
            MaterialStyle.PLAIN -> {
                plainMaterialParams = clamped
                prefs?.putString(KEY_MATERIAL_PLAIN, clamped.encode())
            }
            MaterialStyle.FROSTED -> {
                frostedMaterialParams = clamped
                prefs?.putString(KEY_MATERIAL_FROSTED, clamped.encode())
            }
            MaterialStyle.GLASS -> {
                glassMaterialParams = clamped
                prefs?.putString(KEY_MATERIAL_GLASS, clamped.encode())
            }
        }
    }

    /** 材质系统 v2: reset all three tiers to their shipped defaults. */
    fun resetMaterialParams() {
        applyMaterialParams(MaterialStyle.PLAIN, MaterialParams.defaultFor(MaterialStyle.PLAIN))
        applyMaterialParams(MaterialStyle.FROSTED, MaterialParams.defaultFor(MaterialStyle.FROSTED))
        applyMaterialParams(MaterialStyle.GLASS, MaterialParams.defaultFor(MaterialStyle.GLASS))
    }

    /** P3: dialogs / panels follow the material tier (default on). */
    fun applyDialogMaterial(enabled: Boolean) {
        dialogMaterial = enabled
        prefs?.putBoolean(KEY_DIALOG_MATERIAL, enabled)
    }

    fun setBackgroundStrength(strength: BackgroundStrength) {
        backgroundStrength = strength.index
        prefs?.putInt(KEY_BACKGROUND, strength.index)
    }

    /** U3: 默认 / 纯色 / 图片 for the home page. */
    fun applyHomeBackground(kind: HomeBackground) {
        homeBackground = kind.index
        prefs?.putInt(KEY_HOME_BG_KIND, kind.index)
    }

    fun applyHomeBackgroundColor(argb: Int) {
        homeBackgroundColor = argb
        prefs?.putInt(KEY_HOME_BG_COLOR, argb)
    }

    fun applyHomeBackgroundDim(percent: Int) {
        val clamped = percent.coerceIn(0, MAX_HOME_BG_DIM)
        homeBackgroundDim = clamped
        prefs?.putInt(KEY_HOME_BG_DIM, clamped)
    }

    /** 1.3.127: wallpaper blur, 0–[MAX_HOME_BG_BLUR] dp. */
    fun applyHomeBackgroundBlur(dp: Int) {
        val clamped = dp.coerceIn(0, MAX_HOME_BG_BLUR)
        homeBackgroundBlur = clamped
        prefs?.putInt(KEY_HOME_BG_BLUR, clamped)
    }

    /** U3: call after the image file was written or deleted so the layer reloads it. */
    fun bumpHomeBackground() {
        homeBackgroundVersion += 1
        prefs?.putInt(KEY_HOME_BG_VERSION, homeBackgroundVersion)
    }

    fun homeBackgroundKind(): HomeBackground = HomeBackground.of(homeBackground)

    fun setNodeFontSize(size: NodeFontSize) {
        nodeFontSize = size.index
        prefs?.putInt(KEY_FONT, size.index)
    }

    fun setConnectorStyle(style: ConnectorStyle) {
        connectorStyle = style.index
        prefs?.putInt(KEY_CONNECTOR, style.index)
    }

    fun applyDocSort(value: Int) {
        docSort = value
        prefs?.putInt(KEY_DOC_SORT, value)
    }

    fun applyDocSortDescending(value: Boolean) {
        docSortDescending = value
        prefs?.putBoolean(KEY_DOC_SORT_DESC, value)
    }

    fun setDefaultTemplate(template: DefaultTemplate) {
        defaultTemplate = template.index
        prefs?.putInt(KEY_TEMPLATE, template.index)
    }

    fun setDefaultStructure(structure: Structure) {
        defaultStructure = structure.ordinal
        prefs?.putInt(KEY_STRUCTURE, structure.ordinal)
    }

    /** N15: clamp to the supported 150–800 ms window and persist. */
    fun applyLongPressMs(value: Int) {
        val clamped = value.coerceIn(MIN_LONG_PRESS_MS, MAX_LONG_PRESS_MS)
        longPressMs = clamped
        prefs?.putInt(KEY_LONG_PRESS, clamped)
    }

    /** The 结构 for a newly created document, per the 新建 setting. */
    fun selectedStructure(): Structure =
        Structure.entries.getOrElse(defaultStructure) { Structure.MIND }

    /**
     * The map paper on screen: custom colour when set, otherwise pure white on the
     * light theme and pure black on the dark one.
     */
    fun canvasBackgroundColor(paper: Int?, dark: Boolean): Int = when {
        paper != null && paper != 0 -> paper
        dark -> 0xFF000000.toInt()
        else -> 0xFFFFFFFF.toInt()
    }

    /** Exports are always white unless the document has a colour (even in dark mode). */
    fun exportBackgroundColor(paper: Int?): Int =
        if (paper != null && paper != 0) paper else 0xFFFFFFFF.toInt()

    fun applyDualPane(enabled: Boolean) {
        dualPaneEnabled = enabled
        prefs?.putBoolean(KEY_DUAL_PANE, enabled)
    }

    /** 1.3.36: toggle the "ask for the panel's highest refresh rate" request. */
    fun applyHighRefreshRate(enabled: Boolean) {
        highRefreshRate = enabled
        prefs?.putBoolean(KEY_HIGH_REFRESH, enabled)
    }

    /** P1.51: which OCR model the AI page runs (empty = first ready one). */
    fun selectOcrModel(id: String) {
        selectedOcrModelId = id
        prefs?.putString(KEY_OCR_MODEL, id)
    }

    /** P1.51: VLM selection is recorded now; its runtime is not wired yet. */
    fun selectVlmModel(id: String) {
        selectedVlmModelId = id
        prefs?.putString(KEY_VLM_MODEL, id)
    }

    /** P8: which text model the 文本对话 page runs (empty = first ready one). */
    fun selectLlmModel(id: String) {
        selectedLlmModelId = id
        prefs?.putString(KEY_LLM_MODEL, id)
    }

    // ---------- 1.3.81: 对话 page ----------

    fun selectChatModel(id: String) {
        selectedChatModelId = id
        prefs?.putString(KEY_CHAT_MODEL, id)
    }

    fun applyChatTemperature(value: Float) {
        val clamped = value.coerceIn(0f, 2f)
        chatTemperature = clamped
        prefs?.putInt(KEY_CHAT_TEMPERATURE, (clamped * 100).toInt())
    }

    fun applyChatTopP(value: Float) {
        val clamped = value.coerceIn(0.01f, 1f)
        chatTopP = clamped
        prefs?.putInt(KEY_CHAT_TOP_P, (clamped * 100).toInt())
    }

    fun applyChatTopK(value: Int) {
        val clamped = value.coerceIn(1, 200)
        chatTopK = clamped
        prefs?.putInt(KEY_CHAT_TOP_K, clamped)
    }

    fun applyChatMaxTokens(value: Int) {
        val clamped = value.coerceIn(64, 4096)
        chatMaxTokens = clamped
        prefs?.putInt(KEY_CHAT_MAX_TOKENS, clamped)
    }

    fun applyChatContextTokens(value: Int) {
        val clamped = value.coerceIn(1024, 8192)
        chatContextTokens = clamped
        prefs?.putInt(KEY_CHAT_CONTEXT, clamped)
    }

    fun applyChatThinking(enabled: Boolean) {
        chatThinking = enabled
        prefs?.putBoolean(KEY_CHAT_THINKING, enabled)
    }

    fun applyChatSystemPrompt(text: String) {
        chatSystemPrompt = text
        prefs?.putString(KEY_CHAT_SYSTEM_PROMPT, text)
    }

    /** The tree for a newly created document, per the 新建 setting. */
    fun newDocumentTree(title: String): MindNode =
        DefaultTemplate.of(defaultTemplate).build(title)

    fun darkTheme(systemDark: Boolean): Boolean = when (ThemeMode.of(themeMode)) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
}
