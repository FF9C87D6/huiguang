package com.huiguang.mindmap.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.huiguang.mindmap.ai.ModelCatalog
import com.huiguang.mindmap.ai.ModelRole
import com.huiguang.mindmap.ai.ModelSpec
import com.huiguang.mindmap.ui.components.GlassDialog
import com.huiguang.mindmap.ui.glass.GlassBackdrop
import com.huiguang.mindmap.ui.glass.GlassSurface
import com.huiguang.mindmap.ui.glass.LocalPageBackdrop
import com.huiguang.mindmap.ui.glass.SurfaceKind
import com.huiguang.mindmap.ui.theme.AppearancePrefs
import com.huiguang.mindmap.ui.theme.GlassTokens
import com.huiguang.mindmap.ui.theme.GlassTokens.Hyper
import com.huiguang.mindmap.ui.theme.LocalChePalette
import com.huiguang.mindmap.util.AppPlatform
import com.huiguang.mindmap.util.DeviceSnapshot
import com.huiguang.mindmap.util.ModelStage
import com.huiguang.mindmap.util.ModelTransfer
import com.huiguang.mindmap.util.ModelTransferListener
import com.huiguang.mindmap.util.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * P6-1..P6-4: model management.
 *
 * Two real models (小米 OCR-0 / Gemma 4 E4B). Each card can download (resumable,
 * SHA-256 verified, copied to `Download/绘光/AI模型` for manual transfer) or import
 * files from the system picker or from that same public folder. Progress is driven
 * by [AppPlatform.startModelDownload] / [startModelImport], so `:ui` still does not
 * import `android.*`.
 */
@Composable
fun ModelManagerScreen(
    backdrop: GlassBackdrop,
    onBack: () -> Unit,
    /**
     * P1.51 round 2: the settings page opens this screen per role, so each entry
     * (文字识别 / 视觉理解 / 文本生成) only lists its own models. `null` keeps the
     * full list for any older entry point.
     */
    role: ModelRole? = null,
    /**
     * 1.3.126: on the tablet the model page is rendered **inside the settings right
     * pane** instead of a full-screen route, so the category sidebar stays visible.
     * Embedded means "no window insets, no page background": the shell already owns
     * the insets and the backdrop.
     */
    embedded: Boolean = false,
) {
    val dark = AppearancePrefs.darkTheme(isSystemInDarkTheme())
    val tones = Hyper.tones(dark, AppearancePrefs.selectedColorTheme().accent(dark))
    val p = LocalChePalette.current
    val snapshot: DeviceSnapshot = remember {
        AppPlatform.current.deviceSnapshot(8L * 1024 * 1024 * 1024)
    }
    val folderLabel = AppPlatform.current.modelFolderLabel.ifBlank { "下载/绘光/AI模型" }
    val freeBytes = remember { AppPlatform.current.modelFreeBytes() }

    val roleFilter = role?.let { setOf(it) }
    var models by remember {
        mutableStateOf(ModelCatalog.builtIn.filter { roleFilter == null || it.role in roleFilter })
    }
    var remoteState by remember { mutableStateOf("内置清单") }
    val states = remember { mutableStateMapOf<String, CardUi>() }

    LaunchedEffect(models) {
        states.setupIfMissing(models)
    }

    LaunchedEffect(Unit) {
        val body = withContext(Dispatchers.IO) { ModelFetchText() }
        val remote = ModelCatalog.parseManifest(body)
        if (!remote.isNullOrEmpty()) {
            models = ModelCatalog.resolve(remote).filter { roleFilter == null || it.role in roleFilter }
            remoteState = "远端清单"
        }
    }

    var importingId by remember { mutableStateOf<String?>(null) }
    var importTarget by remember { mutableStateOf<ModelSpec?>(null) }
    var deleteTarget by remember { mutableStateOf<ModelSpec?>(null) }
    // 2026-12-10: a red usage restriction can carry a 「使用条款」 button that opens
    // the full upstream terms. (It was added for Qwen2.5 Coder, which P8 removed
    // from the catalogue; the fields stay for future research-only models.)
    var termsTarget by remember { mutableStateOf<ModelSpec?>(null) }
    var organizing by remember { mutableStateOf(false) }
    var organizeMsg by remember { mutableStateOf<String?>(null) }
    // P1.56: "All files access" is granted in system settings, so the state has to be
    // re-read when this page resumes (the user toggles it in the other window).
    var allFilesAccess by remember { mutableStateOf(AppPlatform.current.hasAllFilesAccess()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                allFilesAccess = AppPlatform.current.hasAllFilesAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        val id = importingId
        importingId = null
        val spec = models.firstOrNull { it.id == id } ?: return@rememberLauncherForActivityResult
        if (uris.isNullOrEmpty()) return@rememberLauncherForActivityResult
        AppPlatform.current.startModelImport(
            spec,
            uris.map { it.toString() },
            listenerFor(spec, states),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (embedded) {
                    Modifier
                } else {
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                },
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Hyper.Space.screen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(Hyper.Size.topBar),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(tones = tones, onClick = onBack)
            Spacer(Modifier.width(Hyper.Space.s))
            Text(
                text = role?.let { roleSectionTitle(it) } ?: "AI 模型",
                color = tones.textPrimary,
                fontSize = Hyper.Type.bigTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${models.size} 个 · $remoteState",
                color = tones.textTertiary,
                fontSize = Hyper.Type.micro,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = tones.textTertiary,
                modifier = Modifier.size(Hyper.Size.rowIcon),
            )
            Spacer(Modifier.width(Hyper.Space.s))
            Text(
                text = "模型仅在本机运行，不会上传任何内容",
                color = tones.textTertiary,
                fontSize = Hyper.Type.caption,
            )
        }

        Spacer(Modifier.height(Hyper.Space.s))
        Text(
            text = deviceLine(snapshot, freeBytes),
            color = tones.textTertiary,
            fontSize = Hyper.Type.micro,
        )
        Spacer(Modifier.height(Hyper.Space.xs))
        Text(
            text = "下载完成后复制到「$folderLabel/<模型名>/」，可直接拷到另一台设备再导入",
            color = tones.textTertiary,
            fontSize = Hyper.Type.micro,
        )

        Spacer(Modifier.height(Hyper.Space.xl))

        val grouped = models.groupBy { it.role }
        ModelRole.entries.forEach { role ->
            val items = grouped[role].orEmpty()
            if (items.isEmpty()) return@forEach
            Text(
                text = roleSectionTitle(role),
                color = tones.textTertiary,
                fontSize = Hyper.Type.micro,
                letterSpacing = 0.8.sp,
            )
            Spacer(Modifier.height(Hyper.Space.s))
            items.forEachIndexed { index, spec ->
                val state = states[spec.id] ?: CardUi()
                ModelCard(
                    spec = spec,
                    tones = tones,
                    state = state,
                    totalRamBytes = snapshot.totalMemoryBytes,
                    lowRamDevice = snapshot.isLowRamDevice,
                    onDownload = {
                        AppPlatform.current.startModelDownload(spec, listenerFor(spec, states))
                    },
                    onCancel = { AppPlatform.current.cancelModelTransfer(spec.id) },
                    onImport = { importTarget = spec },
                    onSave = {
                        AppPlatform.current.saveModelToDownloads(spec, listenerFor(spec, states))
                    },
                    onDelete = { deleteTarget = spec },
                    onOpenUrl = { AppPlatform.current.openUrl(spec.repoUrl) },
                    onShowTerms = { termsTarget = spec },
                )
                if (index != items.lastIndex) Spacer(Modifier.height(Hyper.Space.m))
            }
            Spacer(Modifier.height(Hyper.Space.l))
        }

        Spacer(Modifier.height(Hyper.Space.xl))
        OrganizeCard(
            folderLabel = folderLabel,
            allFilesAccess = allFilesAccess,
            organizing = organizing,
            message = organizeMsg,
            tones = tones,
            onRequestAccess = {
                if (AppPlatform.current.hasAllFilesAccess()) {
                    allFilesAccess = true
                } else {
                    AppPlatform.current.requestAllFilesAccess()
                }
            },
            onOrganize = {
                organizing = true
                organizeMsg = "准备整理…"
                AppPlatform.current.organizeModelFolder(
                    specs = ModelCatalog.builtIn,
                    onProgress = { organizeMsg = it },
                    listener = { report ->
                        organizing = false
                        organizeMsg = report
                    },
                )
            },
        )

        Spacer(Modifier.height(Hyper.Space.xl))
        Text(
            text = "下载支持断点续传；暂停后继续会从 .part 接着下。校验按完整 SHA-256，" +
                "失败的文件会被删掉重下。",
            color = tones.textTertiary,
            fontSize = Hyper.Type.micro,
        )
        Spacer(Modifier.height(Hyper.Space.xxl))
    }

    importTarget?.let { spec ->
        GlassDialog(onDismiss = { importTarget = null }, backdrop = backdrop) {
            Text(
                text = "本地导入",
                color = p.textPrimary,
                fontSize = GlassTokens.Font.pageTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "「${spec.displayName}」需要 ${spec.files.size} 个文件：" +
                    spec.files.joinToString("、") { it.name },
                color = p.textSecondary,
                fontSize = GlassTokens.Font.caption,
            )
            Spacer(Modifier.height(GlassTokens.Space.m))
            DialogOption(
                title = "从「${folderLabel}/${spec.id}/」导入",
                subtitle = "文件已经在模型的子目录里（从另一台设备拷过来）；旧版平铺文件也认",
                onClick = {
                    importTarget = null
                    AppPlatform.current.startImportFromDownloads(spec, listenerFor(spec, states))
                },
            )
            DialogOption(
                title = "选择文件…",
                subtitle = "从系统文件管理器选，支持 .gguf / .litertlm",
                onClick = {
                    importTarget = null
                    importingId = spec.id
                    picker.launch(arrayOf("*/*"))
                },
            )
            DialogOption(title = "取消", subtitle = "", onClick = { importTarget = null })
        }
    }

    deleteTarget?.let { spec ->
        GlassDialog(onDismiss = { deleteTarget = null }, backdrop = backdrop) {
            Text(
                text = "删除本地模型？",
                color = p.textPrimary,
                fontSize = GlassTokens.Font.pageTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "只删应用内的副本，释放 ${formatBytes(spec.totalBytes)}；" +
                    "「$folderLabel/${spec.id}/」里的文件会保留。",
                color = p.textSecondary,
                fontSize = GlassTokens.Font.caption,
            )
            Spacer(Modifier.height(GlassTokens.Space.m))
            DialogOption(
                title = "删除",
                subtitle = "下次要用时再导入",
                onClick = {
                    deleteTarget = null
                    AppPlatform.current.removeModel(spec)
                    states[spec.id] = CardUi(
                        ready = false,
                        message = "已删除本地文件，下载文件夹里的副本还在",
                    )
                },
            )
            DialogOption(title = "取消", subtitle = "", onClick = { deleteTarget = null })
        }
    }

    termsTarget?.let { spec ->
        UsageTermsDialog(spec = spec, backdrop = backdrop, onDismiss = { termsTarget = null })
    }
}

/** Full terms behind a card's red usage restriction (any research-only model). */
@Composable
private fun UsageTermsDialog(
    spec: ModelSpec,
    backdrop: GlassBackdrop,
    onDismiss: () -> Unit,
) {
    val p = LocalChePalette.current
    GlassDialog(onDismiss = onDismiss, backdrop = backdrop) {
        Text(
            text = "使用条款 · ${spec.displayName}",
            color = p.textPrimary,
            fontSize = GlassTokens.Font.pageTitle,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "许可：${spec.license}",
            color = p.textSecondary,
            fontSize = GlassTokens.Font.caption,
        )
        Spacer(Modifier.height(GlassTokens.Space.s))
        Column(
            modifier = Modifier
                .heightIn(max = 430.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = spec.usageDetails,
                color = p.textSecondary,
                fontSize = GlassTokens.Font.caption,
                lineHeight = GlassTokens.Font.caption * 1.5f,
            )
            if (spec.licenseUrl.isNotBlank()) {
                Spacer(Modifier.height(GlassTokens.Space.s))
                Text(
                    text = "上游许可原文：${spec.licenseUrl}",
                    color = p.textTertiary,
                    fontSize = GlassTokens.Font.micro,
                )
            }
        }
        Spacer(Modifier.height(GlassTokens.Space.m))
        DialogOption(title = "关闭", subtitle = "", onClick = onDismiss)
    }
}

@Composable
private fun DialogOption(title: String, subtitle: String, onClick: () -> Unit) {
    val p = LocalChePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GlassTokens.Radius.chip))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = GlassTokens.Space.s, vertical = GlassTokens.Space.s),
    ) {
        Text(text = title, color = p.textPrimary, fontSize = GlassTokens.Font.body)
        if (subtitle.isNotBlank()) {
            Text(text = subtitle, color = p.textSecondary, fontSize = GlassTokens.Font.micro)
        }
    }
}

/** Indirection so the blocking fetch is obvious at the call site (and mockable). */
private fun ModelFetchText(): String? =
    com.huiguang.mindmap.ai.ModelFetch.text(ModelCatalog.MANIFEST_URL)

private fun deviceLine(snapshot: DeviceSnapshot, freeBytes: Long): String {
    val ram = if (snapshot.totalMemoryBytes > 0) {
        formatBytes(snapshot.totalMemoryBytes)
    } else {
        snapshot.totalMemory
    }
    val free = if (freeBytes > 0) formatBytes(freeBytes) else snapshot.availableStorage
    return "本机内存 $ram · 可用空间 $free"
}

/** UI-side state for one card; everything arrives from the platform listener. */
private data class CardUi(
    val ready: Boolean = false,
    val stage: ModelStage? = null,
    val progress: Float = 0f,
    val message: String = "",
    /** 1.3.135 (D11): missing optional bytes (0 = the wide rec graph is installed too). */
    val supplementBytes: Long = 0L,
) {
    val transferring: Boolean
        get() = stage == ModelStage.DOWNLOADING ||
            stage == ModelStage.VERIFYING ||
            stage == ModelStage.EXPORTING
}

private fun MutableMap<String, CardUi>.setupIfMissing(models: List<ModelSpec>) {
    for (spec in models) {
        if (containsKey(spec.id)) continue
        put(
            spec.id,
            CardUi(
                ready = AppPlatform.current.modelReady(spec),
                supplementBytes = AppPlatform.current.modelSupplementBytes(spec),
            ),
        )
    }
}

private fun listenerFor(
    spec: ModelSpec,
    states: MutableMap<String, CardUi>,
): ModelTransferListener = ModelTransferListener { transfer: ModelTransfer ->
    val progress = if (transfer.totalBytes > 0) {
        (transfer.downloadedBytes.toFloat() / transfer.totalBytes).coerceIn(0f, 1f)
    } else {
        0f
    }
    // 1.3.135 (D11): re-read the optional-file gap on every event, so the 补充行
    // disappears the moment the 960 graph lands (and comes back if a file is deleted).
    val supp = AppPlatform.current.modelSupplementBytes(spec)
    states[spec.id] = when (transfer.stage) {
        ModelStage.DONE -> CardUi(ready = true, message = transfer.message, supplementBytes = supp)
        ModelStage.FAILED -> CardUi(
            ready = states[spec.id]?.ready == true,
            stage = ModelStage.FAILED,
            message = transfer.message,
            supplementBytes = supp,
        )
        ModelStage.CANCELLED -> CardUi(
            ready = states[spec.id]?.ready == true,
            stage = ModelStage.CANCELLED,
            message = transfer.message.ifBlank { "已暂停" },
            supplementBytes = supp,
        )
        else -> CardUi(
            ready = states[spec.id]?.ready == true,
            stage = transfer.stage,
            progress = progress,
            message = stageLabel(transfer.stage) + transfer.message.takeIf { it.isNotBlank() }
                ?.let { " · $it" }.orEmpty(),
            supplementBytes = supp,
        )
    }
}

private fun stageLabel(stage: ModelStage): String = when (stage) {
    ModelStage.DOWNLOADING -> "下载中"
    ModelStage.VERIFYING -> "校验中"
    ModelStage.EXPORTING -> "复制到下载目录"
    ModelStage.DONE -> "已就绪"
    ModelStage.FAILED -> "失败"
    ModelStage.CANCELLED -> "已暂停"
}

private fun roleSectionTitle(role: ModelRole): String = when (role) {
    ModelRole.OCR -> "文字识别 · OCR"
    ModelRole.VLM -> "视觉理解 · VLM"
    ModelRole.LLM -> "文本生成 · LLM"
}

@Composable
private fun BackButton(tones: Hyper.Tones, onClick: () -> Unit) {
    val bd = LocalPageBackdrop.current
    val content: @Composable () -> Unit = {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            tint = tones.textPrimary,
            modifier = Modifier.size(Hyper.Size.rowIcon),
        )
    }
    val clickModifier = Modifier.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier
                .size(Hyper.Size.barButton)
                .then(clickModifier),
            corner = Hyper.Size.barButton / 2,
            kind = SurfaceKind.ELEVATED,
        ) { content() }
    } else {
        Box(
            modifier = Modifier
                .size(Hyper.Size.barButton)
                .clip(CircleShape)
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, CircleShape)
                .then(clickModifier),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

@Composable
private fun ModelCard(
    spec: ModelSpec,
    tones: Hyper.Tones,
    state: CardUi,
    totalRamBytes: Long,
    lowRamDevice: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onImport: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onOpenUrl: () -> Unit,
    onShowTerms: () -> Unit,
) {
    val needsMoreRam = totalRamBytes > 0 && totalRamBytes < (spec.minRamGb * 1024L * 1024L * 1024L)
    val blocked = needsMoreRam || lowRamDevice
    val busy = state.transferring

    val bd = LocalPageBackdrop.current
    // P3: the model card follows the material tier too (it is a card, not content).
    val cardBody: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(Hyper.Space.l)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                state.ready -> tones.accent
                                state.stage == ModelStage.FAILED -> tones.danger
                                else -> tones.textTertiary
                            },
                        ),
                )
                Spacer(Modifier.width(Hyper.Space.s))
                Text(
                    text = spec.displayName,
                    color = tones.textPrimary,
                    fontSize = Hyper.Type.title,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = when {
                        state.ready -> "已就绪"
                        state.stage == ModelStage.FAILED -> "失败"
                        busy -> stageLabel(state.stage!!)
                        else -> "未下载"
                    },
                    tones = tones,
                    ready = state.ready,
                )
            }

            Spacer(Modifier.height(Hyper.Space.s))
            Text(
                text = "${spec.roleLabel} · ${if (spec.totalBytes > 0) formatBytes(spec.totalBytes) else "体积待核实"} · 需要 ${ramLabel(spec.minRamGb)} 内存",
                color = if (blocked) tones.danger else tones.textSecondary,
                fontSize = Hyper.Type.caption,
            )
            Spacer(Modifier.height(Hyper.Space.xs))
            Text(
                text = "许可 ${spec.license} · ${spec.runtimeLabel} · ${spec.files.size} 个文件",
                color = tones.textTertiary,
                fontSize = Hyper.Type.micro,
            )

            // 2026-12-10: per-model usage restriction, shown in red. No entry in the
            // current catalogue uses it (Qwen2.5 Coder was removed in P8); it is the
            // hook for a future research-only model.
            if (spec.usageWarning.isNotBlank()) {
                Spacer(Modifier.height(Hyper.Space.xs))
                Text(
                    text = "⚠ ${spec.usageWarning}",
                    color = tones.danger,
                    fontSize = Hyper.Type.micro,
                    fontWeight = FontWeight.SemiBold,
                )
                if (spec.usageDetails.isNotBlank()) {
                    Text(
                        text = "查看完整使用条款 ›",
                        color = tones.accent,
                        fontSize = Hyper.Type.micro,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(Hyper.Radius.chip))
                            .clickable(onClick = onShowTerms)
                            .padding(horizontal = Hyper.Space.s, vertical = Hyper.Space.xs),
                    )
                }
            }

            if (blocked) {
                Spacer(Modifier.height(Hyper.Space.xs))
                Text(
                    text = "当前设备内存不足（需 ${ramLabel(spec.minRamGb)}），该模型已禁用",
                    color = tones.danger,
                    fontSize = Hyper.Type.micro,
                )
                return@Column
            }

            if (busy) {
                Spacer(Modifier.height(Hyper.Space.m))
                ProgressBar(progress = state.progress, tones = tones)
                Spacer(Modifier.height(Hyper.Space.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.message.ifBlank { "处理中" },
                        color = tones.textSecondary,
                        fontSize = Hyper.Type.micro,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(Hyper.Space.s))
                    ActionPill(text = "暂停", tones = tones, primary = false, onClick = onCancel)
                }
            } else {
                if (state.message.isNotBlank()) {
                    Spacer(Modifier.height(Hyper.Space.xs))
                    Text(
                        text = state.message,
                        color = if (state.stage == ModelStage.FAILED) tones.danger else tones.textTertiary,
                        fontSize = Hyper.Type.micro,
                    )
                }
                // 1.3.135 (D11): a ready OCR model can still lack the optional 960
                // wide-line graph. Offer just those bytes instead of a full re-download.
                if (state.ready && state.supplementBytes > 0) {
                    Spacer(Modifier.height(Hyper.Space.xs))
                    Text(
                        text = "补充宽行识别包 +${formatBytes(state.supplementBytes)}（长行不再切）›",
                        color = tones.accent,
                        fontSize = Hyper.Type.micro,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(Hyper.Radius.chip))
                            .clickable(onClick = onDownload)
                            .padding(horizontal = Hyper.Space.s, vertical = Hyper.Space.xs),
                    )
                }
                Spacer(Modifier.height(Hyper.Space.m))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Hyper.Space.s),
                ) {
                    if (state.ready) {
                        ActionPill(
                            text = "保存到下载",
                            tones = tones,
                            primary = true,
                            onClick = onSave,
                            modifier = Modifier.weight(1f),
                        )
                        ActionPill(
                            text = "删除",
                            tones = tones,
                            primary = false,
                            onClick = onDelete,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        if (spec.repoUrl.isNotBlank()) {
                            // 2026-12-09: 规格未核实的模型只给下载页（用户自己下，省流量）。
                            ActionPill(
                                text = "打开下载页",
                                tones = tones,
                                primary = true,
                                onClick = onOpenUrl,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            ActionPill(
                                text = when (state.stage) {
                                    ModelStage.CANCELLED -> "继续下载"
                                    ModelStage.FAILED -> "重试下载"
                                    else -> "下载"
                                },
                                tones = tones,
                                primary = true,
                                onClick = onDownload,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        ActionPill(
                            text = "本地导入",
                            tones = tones,
                            primary = false,
                            onClick = onImport,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
    val cardModifier = Modifier
        .fillMaxWidth()
        .alpha(if (blocked) 0.5f else 1f)
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = cardModifier,
            corner = Hyper.Radius.card,
            kind = SurfaceKind.ELEVATED,
        ) { cardBody() }
    } else {
        Box(
            modifier = cardModifier
                .clip(RoundedCornerShape(Hyper.Radius.card))
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, RoundedCornerShape(Hyper.Radius.card)),
        ) { cardBody() }
    }
}

@Composable
private fun ProgressBar(progress: Float, tones: Hyper.Tones) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(tones.border),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0.001f, 1f))
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(tones.accent),
        )
    }
}

@Composable
private fun ActionPill(
    text: String,
    tones: Hyper.Tones,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(Hyper.Size.barButton)
            .clip(RoundedCornerShape(Hyper.Size.barButton / 2))
            .background(if (primary) tones.accent else tones.border)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (primary) Hyper.onAccent else tones.textPrimary,
            fontSize = Hyper.Type.caption,
            fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
private fun OrganizeCard(
    folderLabel: String,
    allFilesAccess: Boolean,
    organizing: Boolean,
    message: String?,
    tones: Hyper.Tones,
    onRequestAccess: () -> Unit,
    onOrganize: () -> Unit,
) {
    val bd = LocalPageBackdrop.current
    val body: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(Hyper.Space.l)) {
        Text(
            text = "下载目录",
            color = tones.textPrimary,
            fontSize = Hyper.Type.title,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(Hyper.Space.xs))
        Text(
            text = if (allFilesAccess) {
                "「$folderLabel」根目录里的旧模型，按大小 + SHA-256 匹配搬进各自的子目录，" +
                    "重复的直接删掉；认不出的不动。GB 级的文件可能要几分钟，期间别退出这个页面。"
            } else {
                "整理旧文件、从下载目录导入，都需要「所有文件访问」权限：" +
                    "Android 13+ 只让绘光看到自己写入的下载文件，旧模型是别的应用或系统放进去的。" +
                    "这个权限只用在「$folderLabel」里的模型文件上。"
            },
            color = tones.textSecondary,
            fontSize = Hyper.Type.caption,
        )
        Spacer(Modifier.height(Hyper.Space.m))
        if (allFilesAccess) {
            ActionPill(
                text = if (organizing) "整理中…" else "整理旧文件",
                tones = tones,
                primary = true,
                onClick = { if (!organizing) onOrganize() },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            ActionPill(
                text = "开启「所有文件访问」",
                tones = tones,
                primary = true,
                onClick = onRequestAccess,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        message?.let {
            Spacer(Modifier.height(Hyper.Space.s))
            Text(text = it, color = tones.textTertiary, fontSize = Hyper.Type.micro)
        }
    }
    }
    if (bd != null) {
        GlassSurface(
            backdrop = bd,
            modifier = Modifier.fillMaxWidth(),
            corner = Hyper.Radius.card,
            kind = SurfaceKind.ELEVATED,
        ) { body() }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Hyper.Radius.card))
                .background(tones.cardSurface)
                .border(Hyper.Stroke.hairline, tones.border, RoundedCornerShape(Hyper.Radius.card)),
        ) { body() }
    }
}

@Composable
private fun StatusPill(text: String, tones: Hyper.Tones, ready: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(Hyper.Radius.chip))
            .background(if (ready) tones.accentSubtle else tones.border)
            .padding(horizontal = Hyper.Space.s, vertical = Hyper.Space.xs),
    ) {
        Text(
            text = text,
            color = if (ready) tones.accent else tones.textSecondary,
            fontSize = Hyper.Type.micro,
        )
    }
}

/** "8GB" / "6GB", or "7.5GB" for a fractional spec. */
private fun ramLabel(gb: Float): String =
    if (gb % 1f == 0f) "${gb.toInt()}GB" else "${(gb * 10).toInt() / 10f}GB"
