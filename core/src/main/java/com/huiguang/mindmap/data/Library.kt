package com.huiguang.mindmap.data

import com.huiguang.mindmap.domain.MindNode
import com.huiguang.mindmap.domain.Structure
import com.huiguang.mindmap.util.AppPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One saved document: what the library grid shows and what the editor opens. */
@Serializable
data class StoredDoc(
    val id: String,
    val title: String,
    val updated: String,
    val tree: MindNode,
    /** Real folder id; null = 全部文件 (not inside a folder). */
    val folderId: String? = null,
    val favorite: Boolean = false,
    /** Millis when moved to trash; null = active. */
    val deletedAt: Long? = null,
    /** For 最近打开 sorting; null for documents created before this field existed. */
    val lastOpenedAt: Long? = null,
    /** Creation millis; 0 for documents written before this field existed. */
    val createdAt: Long = 0L,
    /** Which 结构 (layout) this document uses. Old files default to the mind map. */
    val structure: Structure = Structure.MIND,
    /** 画布样式: index into the UI's CanvasPattern list (0 纯色 / 1 点阵 / 2 网格). */
    val canvasPattern: Int = 0,
    /** 画布背景 custom ARGB; null = auto (white on light, black on dark). */
    val canvasPaper: Int? = null,
)

/** A real folder in the sidebar. Documents point at it by id. */
@Serializable
data class StoredFolder(
    val id: String,
    val name: String,
    val createdAt: Long,
)

/** Order-only index: `{ "version": 1, "ids": [...] }`. */
@Serializable
private data class LibraryIndex(val version: Int = 1, val ids: List<String> = emptyList())

/**
 * The document library, persisted as JSON files in app storage.
 *
 * This module is plain Kotlin on purpose (no Compose, no Android): it is the
 * `:core` half of the split, so a desktop front end can reuse it as-is. The UI
 * observes changes through [docsFlow] / [foldersFlow] (StateFlow) — the old
 * `SnapshotStateList` was the only thing tying this store to Compose.
 *
 * **1.3.23 (tech-debt B-2): one file per document.**
 *
 * ```
 * index.json               document order only: { version, ids: [...] }
 * index.json.bak           previous good index (tiny, so keeping it is free)
 * doc_<id>.json            one whole StoredDoc per file (tree + metadata)
 * folders.json             unchanged: small, rarely written
 * library.json (+ .bak)    legacy single file: read once to migrate, never written again
 * ```
 *
 * Why: every edit used to rewrite **all** documents plus a backup copy, even when a
 * single tree changed. Now a tree edit writes one document file, and only
 * create/delete rewrite the index. Loads are unchanged: the grid draws a real tree
 * preview for every card, so the whole library still loads into memory once.
 *
 * Recovery order on load: index -> index.bak -> rebuild by scanning `doc_*.json` ->
 * legacy `library.json`/`.bak` -> [seed]. The legacy file is deliberately kept on
 * disk so a bad migration can always be re-run from it.
 */
object Library {
    private const val LEGACY_FILE = "library.json"
    private const val INDEX_FILE = "index.json"
    private const val INDEX_BAK = "index.json.bak"
    private const val FOLDERS_FILE = "folders.json"
    private const val DOC_PREFIX = "doc_"
    /** Written only after the split layout is complete; see [load]. */
    private const val LAYOUT_MARKER = "docs.layout"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val _docs = mutableListOf<StoredDoc>()
    private val _folders = mutableListOf<StoredFolder>()

    /** Exact JSON of the last good index, used to keep [INDEX_BAK] without re-reading. */
    private var lastIndexRaw: String? = null

    /** Read-only view of the library; mutate only through the functions below. */
    val docs: List<StoredDoc> get() = _docs
    val folders: List<StoredFolder> get() = _folders

    private val _docsFlow = MutableStateFlow<List<StoredDoc>>(emptyList())
    /** Reactive snapshots; collect with `collectAsState()` on the UI side. */
    val docsFlow: StateFlow<List<StoredDoc>> = _docsFlow.asStateFlow()

    private val _foldersFlow = MutableStateFlow<List<StoredFolder>>(emptyList())
    val foldersFlow: StateFlow<List<StoredFolder>> = _foldersFlow.asStateFlow()

    var loaded = false
        private set

    private fun changed() {
        // Immutable snapshots: the flows must never hand out the live mutable lists.
        _docsFlow.value = _docs.toList()
        _foldersFlow.value = _folders.toList()
    }

    /** Loads from disk (migrating the old single file on first run), or seeds [seed]. */
    fun load(seed: () -> List<StoredDoc>) {
        if (loaded) return
        loaded = true

        val indexed = readIndexLayout()
        // The marker tells "we already moved to one-file-per-doc" apart from "a
        // migration was interrupted". Without it, a crash halfway through the first
        // migration leaves a handful of doc files, and rebuilding from those would
        // silently drop every document that had not been written yet.
        val migratedBefore = AppPlatform.current.readText(LAYOUT_MARKER) != null
        val rebuilt = if (indexed == null && migratedBefore) rebuildFromDocFiles() else null
        val legacy = if (indexed == null && rebuilt == null) readLegacyLayout() else null

        val loadedDocs = indexed ?: rebuilt ?: legacy ?: seed()
        // 1.3.103: a duplicate DOC id crashes the home grid's keyed LazyColumn
        // ("Key doc-… was already used") and makes every docId lookup ambiguous.
        // Repair on load, and rewrite the index so the bad id never comes back.
        val deduped = loadedDocs.distinctBy { it.id }
        val changedByDedup = deduped.size != loadedDocs.size
        _docs.clear()
        _docs.addAll(deduped)

        // Older builds minted ids from a per-session counter ("n1", "n2"…), so a tree
        // edited across two sessions can contain duplicate ids — which crashes a
        // LazyColumn keyed by id and silently confuses the canvas map. Repair on load.
        val repaired = _docs.map { doc -> doc.copy(tree = uniqueIds(doc.tree)) }
        val changedByRepair = repaired != _docs.toList()
        if (changedByRepair) {
            _docs.clear()
            _docs.addAll(repaired)
        }
        _folders.clear()
        _folders.addAll(readFolders())

        // First launch on the split layout (fresh install, upgrade from the single
        // file, or a lost index): write every document once, then the index, then the
        // marker. The marker goes last on purpose — a crash before it simply replays
        // the migration from the untouched legacy file.
        if (indexed == null) {
            writeAllDocs()
            writeIndex()
        } else if (changedByRepair || changedByDedup) {
            writeAllDocs()
            writeIndex()
        }
        if (!migratedBefore) AppPlatform.current.writeText(LAYOUT_MARKER, "1")
        changed()
    }

    // ---------- read paths ----------

    private fun readIndexLayout(): List<StoredDoc>? {
        val index = readIndex(INDEX_FILE) ?: readIndex(INDEX_BAK) ?: return null
        val docs = ArrayList<StoredDoc>(index.ids.size)
        for (id in index.ids) {
            val doc = readDoc(id) ?: return null
            docs.add(doc)
        }
        return docs
    }

    private fun readIndex(name: String): LibraryIndex? {
        val raw = AppPlatform.current.readText(name) ?: return null
        val parsed = runCatching { json.decodeFromString<LibraryIndex>(raw) }.getOrNull() ?: return null
        lastIndexRaw = raw
        return parsed
    }

    private fun readDoc(id: String): StoredDoc? =
        AppPlatform.current.readText(docFileName(id))
            ?.let { raw -> runCatching { json.decodeFromString<StoredDoc>(raw) }.getOrNull() }

    /** Last resort before the legacy file: the index is small, the docs are self-contained. */
    private fun rebuildFromDocFiles(): List<StoredDoc>? {
        val files = AppPlatform.current.listTextFiles()
            .filter { it.startsWith(DOC_PREFIX) && it.endsWith(".json") }
        if (files.isEmpty()) return null
        val docs = files.mapNotNull { name ->
            AppPlatform.current.readText(name)
                ?.let { raw -> runCatching { json.decodeFromString<StoredDoc>(raw) }.getOrNull() }
        }
        if (docs.isEmpty()) return null
        return docs.sortedByDescending { it.createdAt }
    }

    private fun readLegacyLayout(): List<StoredDoc>? {
        for (name in listOf(LEGACY_FILE, "$LEGACY_FILE.bak")) {
            val raw = AppPlatform.current.readText(name) ?: continue
            runCatching { json.decodeFromString<List<StoredDoc>>(raw) }.getOrNull()?.let { return it }
        }
        return null
    }

    private fun readFolders(): List<StoredFolder> =
        AppPlatform.current.readText(FOLDERS_FILE)
            ?.let { text -> runCatching { json.decodeFromString<List<StoredFolder>>(text) }.getOrNull() }
            ?: emptyList()

    // ---------- write paths ----------

    private fun writeDoc(doc: StoredDoc) {
        AppPlatform.current.writeText(docFileName(doc.id), json.encodeToString(doc))
    }

    private fun writeAllDocs() {
        _docs.forEach { writeDoc(it) }
    }

    private fun writeIndex() {
        val platform = AppPlatform.current
        val text = json.encodeToString(LibraryIndex(ids = _docs.map { it.id }))
        val previous = lastIndexRaw
        if (previous != null && previous != text) platform.writeText(INDEX_BAK, previous)
        platform.writeText(INDEX_FILE, text)
        lastIndexRaw = text
    }

    private fun writeFolders() {
        AppPlatform.current.writeText(FOLDERS_FILE, json.encodeToString(folders.toList()))
    }

    private fun docFileName(id: String): String {
        val safe = id.map { ch -> if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.') ch else '_' }
        return "$DOC_PREFIX${safe.joinToString("")}.json"
    }

    /** Re-mints blank/duplicate node ids; returns the same instance when clean. */
    private fun uniqueIds(root: MindNode): MindNode {
        val used = HashSet<String>()
        var seq = 1

        fun fresh(): String {
            while (true) {
                val candidate = "n${seq++}"
                if (used.add(candidate)) return candidate
            }
        }

        fun walk(node: MindNode): MindNode {
            val id = if (node.id.isBlank() || !used.add(node.id)) fresh() else node.id
            val children = node.children.map { walk(it) }
            return if (id == node.id && children == node.children) {
                node
            } else {
                node.copy(id = id, children = children)
            }
        }
        return walk(root)
    }

    fun find(id: String?): StoredDoc? = id?.let { key -> docs.firstOrNull { it.id == key } }
    fun findFolder(id: String?): StoredFolder? = id?.let { key -> folders.firstOrNull { it.id == key } }

    /** Replaces the stored tree for [id] (editor "save on exit"). Writes one file. */
    fun updateTree(id: String, tree: MindNode) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        val old = _docs[index]
        if (old.tree == tree) return
        _docs[index] = old.copy(tree = tree, updated = today())
        writeDoc(_docs[index])
        changed()
    }

    /** Switches the whole-map structure (结构); geometry only, the tree is untouched. */
    fun setStructure(id: String, structure: Structure) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        if (_docs[index].structure == structure) return
        _docs[index] = _docs[index].copy(structure = structure)
        writeDoc(_docs[index])
        changed()
    }

    /** Per-document 画纸: pattern index + custom colour (null = auto). */
    fun setCanvasStyle(id: String, pattern: Int, paper: Int?) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        val doc = _docs[index]
        if (doc.canvasPattern == pattern && doc.canvasPaper == paper) return
        _docs[index] = doc.copy(canvasPattern = pattern, canvasPaper = paper)
        writeDoc(_docs[index])
        changed()
    }

    /** Adds a document and returns its id. Writes the document, then the index. */
    fun create(
        title: String,
        tree: MindNode,
        folderId: String? = null,
        structure: Structure = Structure.MIND,
    ): String {
        val id = "doc-${System.currentTimeMillis()}"
        val doc = StoredDoc(
            id = id,
            title = title,
            updated = today(),
            tree = tree,
            folderId = folderId,
            lastOpenedAt = System.currentTimeMillis(),
            createdAt = System.currentTimeMillis(),
            structure = structure,
        )
        _docs.add(0, doc)
        // Document first, index second: a crash in between leaves an orphan document
        // file (harmless) instead of an index entry pointing at nothing.
        writeDoc(doc)
        writeIndex()
        changed()
        return id
    }

    /** Marks a document as "recently opened" (sidebar 最近打开). */
    fun markOpened(id: String) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        _docs[index] = _docs[index].copy(lastOpenedAt = System.currentTimeMillis())
        writeDoc(_docs[index])
        changed()
    }

    fun setFavorite(id: String, favorite: Boolean) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        _docs[index] = _docs[index].copy(favorite = favorite)
        writeDoc(_docs[index])
        changed()
    }

    /** Moves to a folder, or out of any folder when [folderId] is null. */
    fun moveToFolder(id: String, folderId: String?) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        if (_docs[index].folderId == folderId) return
        _docs[index] = _docs[index].copy(folderId = folderId)
        writeDoc(_docs[index])
        changed()
    }

    /** Soft delete: moves to 回收站. */
    fun trash(id: String) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        _docs[index] = _docs[index].copy(deletedAt = System.currentTimeMillis())
        writeDoc(_docs[index])
        changed()
    }

    fun restore(id: String) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        _docs[index] = _docs[index].copy(deletedAt = null)
        writeDoc(_docs[index])
        changed()
    }

    /** Permanent delete; the UI asks first. Index first, then the document file. */
    fun deletePermanently(id: String) {
        val removed = _docs.removeAll { it.id == id }
        if (!removed) return
        writeIndex()
        AppPlatform.current.deleteText(docFileName(id))
        // D6: a permanently deleted document also drops its node images.
        AppPlatform.current.clearNodeImages(id)
        changed()
    }

    /** Real folder CRUD. New folder returns its id; names are made unique. */
    fun createFolder(name: String): String {
        val base = name.trim().ifBlank { "新建文件夹" }
        var candidate = base
        var suffix = 2
        while (_folders.any { it.name == candidate }) {
            candidate = "$base $suffix"
            suffix++
        }
        val id = "folder-${System.currentTimeMillis()}"
        _folders.add(StoredFolder(id = id, name = candidate, createdAt = System.currentTimeMillis()))
        writeFolders()
        changed()
        return id
    }

    /** Renames a document; blank titles fall back so the grid never shows an empty card. */
    fun renameDoc(id: String, title: String) {
        val index = _docs.indexOfFirst { it.id == id }
        if (index < 0) return
        val clean = title.trim().ifBlank { "未命名导图" }
        if (_docs[index].title == clean) return
        _docs[index] = _docs[index].copy(title = clean, updated = today())
        writeDoc(_docs[index])
        changed()
    }

    fun renameFolder(id: String, name: String) {
        val index = _folders.indexOfFirst { it.id == id }
        if (index < 0) return
        val clean = name.trim().ifBlank { "新建文件夹" }
        _folders[index] = _folders[index].copy(name = clean)
        writeFolders()
        changed()
    }

    /** Deleting a folder keeps its documents: they fall back to 全部文件. */
    fun deleteFolder(id: String) {
        val removed = _folders.removeAll { it.id == id }
        if (!removed) return
        val touched = mutableListOf<StoredDoc>()
        _docs.replaceAll { doc ->
            if (doc.folderId == id) doc.copy(folderId = null).also { touched += it } else doc
        }
        touched.forEach { writeDoc(it) }
        writeFolders()
        changed()
    }

    private fun today(): String {
        val calendar = java.util.Calendar.getInstance()
        return "${calendar.get(java.util.Calendar.MONTH) + 1}月${calendar.get(java.util.Calendar.DAY_OF_MONTH)}日"
    }
}
