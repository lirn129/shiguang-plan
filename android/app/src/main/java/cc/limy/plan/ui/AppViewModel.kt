package cc.limy.plan.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.limy.plan.data.ApiException
import cc.limy.plan.data.AttachmentStore
import cc.limy.plan.data.AuthExpiredException
import cc.limy.plan.data.Backup
import cc.limy.plan.data.COLOR_THEMES
import cc.limy.plan.data.ColorTheme
import cc.limy.plan.data.Db
import cc.limy.plan.data.Note
import cc.limy.plan.data.NoteCategory
import cc.limy.plan.data.NoteInput
import cc.limy.plan.data.Prefs
import cc.limy.plan.data.Session
import cc.limy.plan.data.Status
import cc.limy.plan.data.StorageMode
import cc.limy.plan.data.SyncApi
import cc.limy.plan.data.SyncAttachment
import cc.limy.plan.data.SyncEngine
import cc.limy.plan.data.ThemeMode
import cc.limy.plan.data.Todo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class ViewMode { HOME, WEEK, MONTH, YEAR, NOTES }
enum class SyncState { IDLE, SYNCING, ERROR }

data class UiState(
    val ready: Boolean = false,
    val locked: Boolean = false,
    val statuses: List<Status> = emptyList(),
    val todos: List<Todo> = emptyList(),
    val noteCategories: List<NoteCategory> = emptyList(),
    val notes: List<Note> = emptyList(),
    val activeNoteId: Long? = null,
    val year: Int = LocalDate.now().year,
    val month: Int = LocalDate.now().monthValue,
    val weekStart: LocalDate = weekStartOf(LocalDate.now()),
    val view: ViewMode = ViewMode.HOME,
    val selectedDate: String? = null,
    val searchOpen: Boolean = false,
    val settingsOpen: Boolean = false,
    val authOpen: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorTheme: ColorTheme = COLOR_THEMES.first(),
    val storageMode: StorageMode = StorageMode.LOCAL,
    val serverUrl: String = Prefs.DEFAULT_SERVER,
    val session: Session? = null,
    val syncState: SyncState = SyncState.IDLE,
    val syncMessage: String = "",
    val lastSync: String = "",
    val pinEnabled: Boolean = false,
    val toast: String? = null,
)

fun categoryDescendantIds(categories: List<NoteCategory>, id: Long): List<Long> {
    val result = mutableListOf<Long>()
    val stack = ArrayDeque<Long>()
    stack.add(id)
    val seen = mutableSetOf<Long>()
    while (stack.isNotEmpty()) {
        val current = stack.removeLast()
        if (!seen.add(current)) continue
        result += current
        categories.filter { it.parentId == current }.forEach { stack.add(it.id) }
    }
    return result
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val db = Db(app)
    private val api = SyncApi()
    private val attachmentStore = AttachmentStore(app)
    private val uploadedAttachments = mutableSetOf<String>()

    private val _state = MutableStateFlow(
        UiState(
            year = LocalDate.now().year,
            month = LocalDate.now().monthValue,
            weekStart = weekStartOf(LocalDate.now()),
            themeMode = prefs.themeMode,
            colorTheme = COLOR_THEMES.firstOrNull { it.id == prefs.colorThemeId } ?: COLOR_THEMES.first(),
            storageMode = prefs.storageMode,
            serverUrl = prefs.server,
            session = prefs.session,
            lastSync = prefs.lastSyncLabel,
            pinEnabled = prefs.pinEnabled,
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var syncJob: Job? = null
    private var pushJob: Job? = null
    private var pendingSync = false
    private val noteSaveJobs = mutableMapOf<Long, Job>()
    // 本地数据版本号：每次本地修改递增，避免同步结果覆盖同步期间的新编辑
    private var localVersion = 0L

    init {
        refreshFromDb()
        startPolling()
    }

    private fun startPolling() {
        viewModelScope.launch {
            while (true) {
                delay(20_000)
                val current = _state.value
                if (current.ready && !current.locked && !current.authOpen &&
                    current.storageMode == StorageMode.REMOTE && current.session != null
                ) {
                    syncNow(silent = true)
                }
            }
        }
    }

    private fun refreshFromDb() {
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                DbData(db.loadStatuses(), db.loadTodos(), db.loadNoteCategories(), db.loadNotes())
            }
            _state.update {
                it.copy(
                    ready = true,
                    locked = prefs.pinEnabled,
                    statuses = data.statuses,
                    todos = data.todos,
                    noteCategories = data.categories,
                    notes = data.notes,
                    pinEnabled = prefs.pinEnabled,
                    storageMode = prefs.storageMode,
                    session = prefs.session,
                )
            }
            val current = _state.value
            if (!current.locked && current.storageMode == StorageMode.REMOTE) {
                if (current.session == null) {
                    _state.update { it.copy(authOpen = true) }
                } else {
                    syncNow(silent = true)
                }
            }
        }
    }

    private data class DbData(
        val statuses: List<Status>,
        val todos: List<Todo>,
        val categories: List<NoteCategory>,
        val notes: List<Note>,
    )

    private fun pendingNoteOverrides(): Map<Long, Note> {
        if (noteSaveJobs.isEmpty()) return emptyMap()
        val result = mutableMapOf<Long, Note>()
        for (id in noteSaveJobs.keys) {
            _state.value.notes.firstOrNull { it.id == id }?.let { result[id] = it }
        }
        return result
    }

    private fun mergePendingNotes(loaded: List<Note>, pending: Map<Long, Note>): List<Note> {
        if (pending.isEmpty()) return loaded
        val merged = loaded.map { pending[it.id] ?: it }.toMutableList()
        for ((id, note) in pending) {
            if (merged.none { it.id == id }) merged.add(note)
        }
        return merged
    }

    private suspend fun reloadFromDb() {
        val data = withContext(Dispatchers.IO) {
            DbData(db.loadStatuses(), db.loadTodos(), db.loadNoteCategories(), db.loadNotes())
        }
        val pending = pendingNoteOverrides()
        _state.update {
            it.copy(
                statuses = data.statuses,
                todos = data.todos,
                noteCategories = data.categories,
                notes = mergePendingNotes(data.notes, pending),
            )
        }
    }

    private suspend fun reloadNotesFromDb() {
        val (categories, notes) = withContext(Dispatchers.IO) {
            Pair(db.loadNoteCategories(), db.loadNotes())
        }
        val pending = pendingNoteOverrides()
        _state.update { it.copy(noteCategories = categories, notes = mergePendingNotes(notes, pending)) }
    }

    private suspend fun flushPendingNoteSaves() {
        val activeIds = noteSaveJobs.filterValues { it.isActive }.keys.toList()
        if (activeIds.isEmpty()) return
        for (id in activeIds) {
            noteSaveJobs.remove(id)?.cancel()
        }
        for (id in activeIds) {
            val note = _state.value.notes.firstOrNull { it.id == id } ?: continue
            withContext(Dispatchers.IO) { db.saveNote(note, note.updatedAt) }
        }
    }

    fun consumeToast() = _state.update { it.copy(toast = null) }

    fun showMessage(message: String) = toast(message)

    private fun toast(message: String) = _state.update { it.copy(toast = message) }

    // ---------- navigation ----------
    fun setView(view: ViewMode) {
        val current = _state.value
        val weekStart = when (view) {
            ViewMode.WEEK -> weekStartOf(
                current.selectedDate?.let { LocalDate.parse(it) } ?: LocalDate.now()
            )
            else -> current.weekStart
        }
        _state.update {
            it.copy(
                view = view,
                selectedDate = null,
                weekStart = weekStart,
                searchOpen = false,
                activeNoteId = if (view == ViewMode.NOTES) it.activeNoteId else null,
            )
        }
    }

    fun navigate(delta: Int) {
        val current = _state.value
        when (current.view) {
            ViewMode.HOME, ViewMode.NOTES -> Unit
            ViewMode.WEEK -> {
                val start = current.weekStart.plusWeeks(delta.toLong())
                _state.update { it.copy(weekStart = start, year = start.year, month = start.monthValue) }
            }
            ViewMode.MONTH -> {
                val ym = LocalDate.of(current.year, current.month, 1).plusMonths(delta.toLong())
                _state.update { it.copy(year = ym.year, month = ym.monthValue) }
            }
            ViewMode.YEAR -> _state.update { it.copy(year = current.year + delta) }
        }
    }

    fun goToday() {
        val today = LocalDate.now()
        _state.update {
            it.copy(year = today.year, month = today.monthValue, weekStart = weekStartOf(today))
        }
    }

    fun openDay(date: LocalDate) = _state.update {
        it.copy(
            selectedDate = date.toString(),
            year = date.year,
            month = date.monthValue,
        )
    }

    fun openMonth(year: Int, month: Int) = _state.update {
        it.copy(view = ViewMode.MONTH, year = year, month = month, selectedDate = null)
    }

    fun closeDay() = _state.update { it.copy(selectedDate = null) }

    fun openSearch() = _state.update { it.copy(searchOpen = true) }
    fun closeSearch() = _state.update { it.copy(searchOpen = false) }
    fun openSettings() = _state.update { it.copy(settingsOpen = true) }
    fun closeSettings() = _state.update { it.copy(settingsOpen = false) }
    fun openAuth() = _state.update { it.copy(authOpen = true, settingsOpen = false) }
    fun closeAuth() = _state.update { it.copy(authOpen = false) }

    // ---------- todos & statuses ----------
    private fun mutate(block: () -> Unit) {
        localVersion += 1
        viewModelScope.launch {
            withContext(Dispatchers.IO) { block() }
            reloadFromDb()
            schedulePush()
        }
    }

    fun addTodo(date: String, title: String, statusId: Long?) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        mutate { db.addTodo(date, trimmed, statusId) }
    }

    fun toggleTodo(id: Long, done: Boolean) = mutate { db.setTodoDone(id, done) }

    fun setTodoStatus(id: Long, statusId: Long?) = mutate { db.setTodoStatus(id, statusId) }

    fun deleteTodo(id: Long) {
        mutate { db.deleteTodo(id) }
        toast("待办已删除")
    }

    fun addStatus(name: String, color: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        mutate { db.saveStatus(null, trimmed, color, _state.value.statuses.size) }
    }

    fun updateStatus(status: Status, name: String, color: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        mutate { db.saveStatus(status.id, trimmed, color, status.sortOrder) }
    }

    fun deleteStatus(id: Long) {
        mutate { db.deleteStatus(id) }
        toast("状态已删除")
    }

    // ---------- notes ----------
    fun openNote(id: Long) = _state.update {
        it.copy(
            view = ViewMode.NOTES,
            selectedDate = null,
            activeNoteId = id,
            searchOpen = false,
        )
    }

    fun selectNote(id: Long?) = _state.update { it.copy(activeNoteId = id) }

    fun createNote(categoryId: Long? = null) {
        viewModelScope.launch {
            try {
                val note = withContext(Dispatchers.IO) {
                    db.addNote(NoteInput("", "", categoryId, emptyList(), false, false))
                }
                localVersion += 1
                _state.update {
                    it.copy(
                        notes = listOf(note) + it.notes,
                        view = ViewMode.NOTES,
                        activeNoteId = note.id,
                        selectedDate = null,
                        searchOpen = false,
                    )
                }
                schedulePush()
            } catch (error: Exception) {
                toast("新建记事失败：${error.message}")
            }
        }
    }

    fun updateNote(id: Long, transform: (Note) -> Note) {
        val current = _state.value.notes.firstOrNull { it.id == id } ?: return
        val updated = transform(current).copy(updatedAt = Db.nowIso())
        localVersion += 1
        _state.update { state ->
            state.copy(notes = state.notes.map { if (it.id == id) updated else it })
        }
        noteSaveJobs[id]?.cancel()
        val job = viewModelScope.launch {
            delay(300)
            withContext(Dispatchers.IO) { db.saveNote(updated, updated.updatedAt) }
            val currentJob = coroutineContext[Job]
            if (noteSaveJobs[id] === currentJob) noteSaveJobs.remove(id)
            schedulePush()
        }
        noteSaveJobs[id] = job
    }

    fun updateNoteTitle(id: Long, title: String) = updateNote(id) { it.copy(title = title) }

    fun updateNoteContent(id: Long, content: String) = updateNote(id) { it.copy(content = content) }

    fun toggleNotePinned(id: Long) = updateNote(id) { it.copy(pinned = !it.pinned) }

    fun toggleNoteFavorite(id: Long) = updateNote(id) { it.copy(favorite = !it.favorite) }

    fun moveNoteToCategory(id: Long, categoryId: Long?) = updateNote(id) { it.copy(categoryId = categoryId) }

    fun addNoteTag(id: Long, rawTag: String) {
        val tag = rawTag.trim().replace(Regex("^#+"), "").trim().take(24)
        if (tag.isEmpty()) return
        updateNote(id) { note ->
            if (note.tags.contains(tag)) note else note.copy(tags = note.tags + tag)
        }
    }

    fun removeNoteTag(id: Long, tag: String) = updateNote(id) { note ->
        note.copy(tags = note.tags.filter { it != tag })
    }

    fun deleteNote(id: Long) {
        noteSaveJobs.remove(id)?.cancel()
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { db.deleteNote(id) }
                localVersion += 1
                _state.update { state ->
                    val remaining = state.notes.filter { it.id != id }
                    state.copy(
                        notes = remaining,
                        activeNoteId = if (state.activeNoteId == id) null else state.activeNoteId,
                    )
                }
                schedulePush()
                toast("记事已删除")
            } catch (error: Exception) {
                toast("删除记事失败：${error.message}")
            }
        }
    }

    suspend fun createNoteCategory(name: String, parentId: Long?): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            toast("请填写分类名称")
            return false
        }
        val sortOrder = _state.value.noteCategories
            .filter { it.parentId == parentId }
            .maxOfOrNull { it.sortOrder }?.plus(1) ?: 0
        return try {
            val category = withContext(Dispatchers.IO) {
                db.addNoteCategory(trimmed, parentId, sortOrder)
            }
            localVersion += 1
            _state.update { it.copy(noteCategories = it.noteCategories + category) }
            schedulePush()
            true
        } catch (error: Exception) {
            toast("创建分类失败：${error.message}")
            false
        }
    }

    suspend fun updateNoteCategory(id: Long, name: String, parentId: Long?): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            toast("请填写分类名称")
            return false
        }
        val categories = _state.value.noteCategories
        val category = categories.firstOrNull { it.id == id } ?: return false
        if (parentId != null && categoryDescendantIds(categories, id).contains(parentId)) {
            toast("不能把分类移动到它自己或子分类下")
            return false
        }
        return try {
            val updated = category.copy(name = trimmed, parentId = parentId, updatedAt = Db.nowIso())
            withContext(Dispatchers.IO) { db.saveNoteCategory(updated) }
            localVersion += 1
            _state.update { state ->
                state.copy(noteCategories = state.noteCategories.map { if (it.id == id) updated else it })
            }
            schedulePush()
            true
        } catch (error: Exception) {
            toast("更新分类失败：${error.message}")
            false
        }
    }

    suspend fun deleteNoteCategory(id: Long) {
        val categories = _state.value.noteCategories
        val ids = categoryDescendantIds(categories, id)
        try {
            withContext(Dispatchers.IO) { db.deleteNoteCategories(ids) }
            localVersion += 1
            reloadNotesFromDb()
            schedulePush()
        } catch (error: Exception) {
            toast("删除分类失败：${error.message}")
        }
    }

    // ---------- theme ----------
    fun setThemeMode(mode: ThemeMode) {
        prefs.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setColorTheme(theme: ColorTheme) {
        prefs.colorThemeId = theme.id
        _state.update { it.copy(colorTheme = theme) }
    }

    // ---------- pin ----------
    fun enablePin(pin: String): Boolean {
        if (pin.length < 4) return false
        prefs.setPin(pin)
        _state.update { it.copy(pinEnabled = true, locked = false) }
        toast("启动密码已设置")
        return true
    }

    fun disablePin(current: String): Boolean {
        if (!prefs.verifyPin(current)) return false
        prefs.clearPin()
        _state.update { it.copy(pinEnabled = false) }
        toast("启动密码已关闭")
        return true
    }

    fun unlock(pin: String): Boolean {
        if (!prefs.verifyPin(pin)) return false
        _state.update { it.copy(locked = false) }
        val current = _state.value
        if (current.storageMode == StorageMode.REMOTE) {
            if (current.session == null) _state.update { it.copy(authOpen = true) }
            else syncNow(silent = true)
        }
        return true
    }

    // ---------- account & sync ----------
    fun setStorageMode(mode: StorageMode) {
        prefs.storageMode = mode
        _state.update { it.copy(storageMode = mode) }
        if (mode == StorageMode.REMOTE) {
            if (_state.value.session == null) _state.update { it.copy(authOpen = true) }
            else syncNow()
        } else {
            _state.update { it.copy(authOpen = false) }
        }
    }

    fun setServer(url: String) {
        if (url.isBlank()) return
        prefs.server = url.trim()
        _state.update { it.copy(serverUrl = prefs.server) }
    }

    suspend fun login(server: String, username: String, password: String) {
        val session = api.login(server, username, password)
        completeLogin(session)
    }

    suspend fun register(server: String, username: String, password: String) {
        val session = api.register(server, username, password)
        completeLogin(session)
    }

    private fun completeLogin(session: Session) {
        prefs.server = session.server
        prefs.storageMode = StorageMode.REMOTE
        prefs.saveSession(session)
        _state.update {
            it.copy(
                session = session,
                storageMode = StorageMode.REMOTE,
                serverUrl = session.server,
                authOpen = false,
                syncState = SyncState.IDLE,
                syncMessage = "",
            )
        }
        syncNow()
    }

    fun logout() {
        prefs.clearSession()
        _state.update { it.copy(session = null, syncState = SyncState.IDLE, syncMessage = "", lastSync = "") }
        if (_state.value.storageMode == StorageMode.REMOTE) _state.update { it.copy(authOpen = true) }
    }

    fun onResume() {
        val current = _state.value
        if (current.ready && !current.locked && !current.authOpen &&
            current.storageMode == StorageMode.REMOTE && current.session != null
        ) {
            syncNow(silent = true)
        }
    }

    private fun schedulePush() {
        val current = _state.value
        if (current.storageMode != StorageMode.REMOTE || current.session == null) return
        pushJob?.cancel()
        pushJob = viewModelScope.launch {
            delay(500)
            syncNow(silent = true)
        }
    }

    private suspend fun syncAttachmentFiles(server: String, token: String, attachments: List<SyncAttachment>) {
        for (attachment in attachments) {
            if (attachment.deleted || attachment.uid.isBlank()) continue
            try {
                if (attachmentStore.exists(attachment.uid)) {
                    if (!uploadedAttachments.contains(attachment.uid)) {
                        val bytes = attachmentStore.read(attachment.uid) ?: continue
                        val ok = api.uploadAttachment(server, token, attachment.uid, bytes)
                        if (ok) uploadedAttachments.add(attachment.uid)
                    }
                } else {
                    val bytes = api.downloadAttachment(server, token, attachment.uid)
                    if (bytes != null) {
                        if (attachmentStore.save(attachment.uid, bytes)) {
                            uploadedAttachments.add(attachment.uid)
                        }
                    }
                }
            } catch (error: AuthExpiredException) {
                throw error
            } catch (_: Exception) {
                // 单个附件失败不影响文本同步，下次同步继续重试
            }
        }
    }

    fun syncNow(silent: Boolean = false) {
        val current = _state.value
        val session = current.session ?: return
        if (current.storageMode != StorageMode.REMOTE) return
        if (syncJob?.isActive == true) {
            pendingSync = true
            return
        }
        syncJob = viewModelScope.launch {
            _state.update { it.copy(syncState = SyncState.SYNCING, syncMessage = "") }
            val startVersion = localVersion
            try {
                flushPendingNoteSaves()
                val local = withContext(Dispatchers.IO) { db.exportSnapshot() }
                val result = SyncEngine.sync(api, session.server, session.token, local)
                val changedDuringSync = localVersion != startVersion
                if (!changedDuringSync && (result.pushed || result.replace || result.localChanged)) {
                    withContext(Dispatchers.IO) { db.applySnapshot(result.snapshot, result.replace) }
                    reloadFromDb()
                }
                syncAttachmentFiles(session.server, session.token, result.snapshot.attachments)
                if (!changedDuringSync && noteSaveJobs.isNotEmpty()) pendingSync = true
                val next = session.copy(revision = result.revision)
                val label = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                prefs.saveSession(next)
                prefs.lastSyncLabel = label
                _state.update {
                    it.copy(
                        session = next,
                        syncState = SyncState.IDLE,
                        lastSync = label,
                        syncMessage = when {
                            changedDuringSync -> "正在同步最新改动…"
                            result.pushed -> "已同步到服务器"
                            result.localChanged || result.replace -> "已获取服务器更新"
                            else -> "已是最新"
                        },
                    )
                }
                if (changedDuringSync) pendingSync = true
            } catch (error: AuthExpiredException) {
                prefs.clearSession()
                _state.update {
                    it.copy(
                        session = null,
                        authOpen = true,
                        syncState = SyncState.ERROR,
                        syncMessage = "登录已过期，请重新登录",
                    )
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        syncState = SyncState.ERROR,
                        syncMessage = error.message ?: "同步失败，请稍后再试",
                    )
                }
                if (!silent) toast(error.message ?: "同步失败")
            } finally {
                if (pendingSync) {
                    pendingSync = false
                    delay(200)
                    syncNow(silent = true)
                }
            }
        }
    }

    // ---------- backup ----------
    fun backupJson(): String {
        val state = _state.value
        return Backup.export(state.statuses, state.todos, state.noteCategories, state.notes)
    }

    suspend fun importBackup(text: String) {
        val data = Backup.parse(text)
        noteSaveJobs.values.forEach { it.cancel() }
        noteSaveJobs.clear()
        withContext(Dispatchers.IO) {
            db.replaceAllData(data.statuses, data.todos, data.noteCategories, data.notes)
        }
        localVersion += 1
        reloadFromDb()
        schedulePush()
        toast("已导入 ${data.todos.size} 条待办、${data.notes.size} 篇记事")
    }

    fun counts(): Triple<Int, Int, Int> = runCatching { db.counts() }.getOrDefault(Triple(0, 0, 0))
}
