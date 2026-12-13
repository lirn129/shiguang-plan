package cc.limy.plan.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.limy.plan.data.ApiException
import cc.limy.plan.data.AuthExpiredException
import cc.limy.plan.data.Backup
import cc.limy.plan.data.COLOR_THEMES
import cc.limy.plan.data.ColorTheme
import cc.limy.plan.data.Db
import cc.limy.plan.data.Prefs
import cc.limy.plan.data.Session
import cc.limy.plan.data.Status
import cc.limy.plan.data.StorageMode
import cc.limy.plan.data.SyncApi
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
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class ViewMode { HOME, WEEK, MONTH, YEAR }
enum class SyncState { IDLE, SYNCING, ERROR }

data class UiState(
    val ready: Boolean = false,
    val locked: Boolean = false,
    val statuses: List<Status> = emptyList(),
    val todos: List<Todo> = emptyList(),
    val notes: Map<String, String> = emptyMap(),
    val year: Int = LocalDate.now().year,
    val month: Int = LocalDate.now().monthValue,
    val weekStart: LocalDate = weekStartOf(LocalDate.now()),
    val view: ViewMode = ViewMode.HOME,
    val selectedDate: String? = null,
    val dayTab: String = "todos",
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

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val db = Db(app)
    private val api = SyncApi()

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
                Triple(db.loadStatuses(), db.loadTodos(), db.loadNotes())
            }
            _state.update {
                it.copy(
                    ready = true,
                    locked = prefs.pinEnabled,
                    statuses = data.first,
                    todos = data.second,
                    notes = data.third,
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

    private suspend fun reloadFromDb() {
        val data = withContext(Dispatchers.IO) {
            Triple(db.loadStatuses(), db.loadTodos(), db.loadNotes())
        }
        _state.update { it.copy(statuses = data.first, todos = data.second, notes = data.third) }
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
        _state.update { it.copy(view = view, selectedDate = null, weekStart = weekStart, searchOpen = false) }
    }

    fun navigate(delta: Int) {
        val current = _state.value
        when (current.view) {
            ViewMode.HOME -> Unit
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

    fun openDay(date: LocalDate, tab: String = "todos") = _state.update {
        it.copy(
            selectedDate = date.toString(),
            dayTab = tab,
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

    // ---------- data mutations ----------
    private fun mutate(block: () -> Unit) {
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

    fun saveNote(date: String, content: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.saveNote(date, content) }
            _state.update {
                val notes = it.notes.toMutableMap()
                if (content.isBlank()) notes.remove(date) else notes[date] = content
                it.copy(notes = notes)
            }
            schedulePush()
        }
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
            try {
                val local = withContext(Dispatchers.IO) { db.exportSnapshot() }
                val result = SyncEngine.sync(api, session.server, session.token, local)
                if (result.pushed || result.replace || result.localChanged) {
                    withContext(Dispatchers.IO) { db.applySnapshot(result.snapshot, result.replace) }
                    reloadFromDb()
                }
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
                            result.pushed -> "已同步到服务器"
                            result.localChanged || result.replace -> "已获取服务器更新"
                            else -> "已是最新"
                        },
                    )
                }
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
    fun backupJson(): String = Backup.export(_state.value.statuses, _state.value.todos, _state.value.notes)

    suspend fun importBackup(text: String) {
        val data = Backup.parse(text)
        withContext(Dispatchers.IO) { db.replaceAllData(data.statuses, data.todos, data.notes) }
        reloadFromDb()
        schedulePush()
        toast("已导入 ${data.todos.size} 条待办、${data.notes.size} 篇记事")
    }

    fun counts(): Triple<Int, Int, Int> = runCatching { db.counts() }.getOrDefault(Triple(0, 0, 0))
}
