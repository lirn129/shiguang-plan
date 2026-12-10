import { reactive } from 'vue'
import * as db from '../lib/db'
import { addDaysKey, addMonths, pad2, parseKey, todayKey, weekStartKey } from '../lib/date'
import {
  AuthExpiredError,
  clearSession,
  loadMode,
  loadServer,
  loadSession,
  saveMode,
  saveServer,
  saveSession,
  syncWithServer,
  loginUser,
  registerUser,
  type RemoteSession,
  type StorageMode,
} from '../lib/sync'
import { applySnapshot, exportSnapshot } from '../lib/db'
import { makeBackup, parseBackup, type BackupData } from '../lib/backup'
import { saveBackupFile } from '../lib/backupFile'
import { createPasswordConfig, verifyPassword } from '../lib/password'
import { DEFAULT_COLOR_THEME, isColorTheme } from '../lib/themes'
import type {
  ColorTheme,
  ConfirmRequest,
  LockConfig,
  Status,
  ThemeMode,
  Todo,
  ViewMode,
} from '../types'

const now = parseKey(todayKey())

export const state = reactive({
  ready: false,
  error: '',
  year: now.getFullYear(),
  month: now.getMonth() + 1,
  weekStart: weekStartKey(todayKey()),
  view: 'home' as ViewMode,
  selectedDate: null as string | null,
  statuses: [] as Status[],
  todos: [] as Todo[],
  notes: {} as Record<string, string>,
  pendingDayTab: null as 'todos' | 'note' | null,
  theme: 'light' as ThemeMode,
  colorTheme: DEFAULT_COLOR_THEME as ColorTheme,
  themeSettingsOpen: false,
  lock: {
    enabled: false,
    hash: '',
    salt: '',
    iterations: 120000,
  } as LockConfig,
  locked: false,
  passwordSettingsOpen: false,
  dataTransferOpen: false,
  statusManagerOpen: false,
  toast: '',
  confirm: null as ConfirmRequest | null,
  searchOpen: false,
  storageMode: 'local' as StorageMode,
  serverUrl: '',
  session: null as RemoteSession | null,
  syncStatus: 'idle' as 'idle' | 'syncing' | 'error',
  syncMessage: '',
  lastSyncAt: '',
  authOpen: false,
  syncSettingsOpen: false,
})

let toastTimer: number | undefined

export function notify(message: string): void {
  state.toast = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    state.toast = ''
  }, 2200)
}

function errorText(error: unknown): string {
  return error instanceof Error ? error.message : String(error)
}

export function applyTheme(theme: ThemeMode): void {
  state.theme = theme
  document.documentElement.dataset.theme = theme
  document.documentElement.style.colorScheme = theme
  const meta = document.querySelector('meta[name="theme-color"]')
  meta?.setAttribute('content', theme === 'dark' ? '#0b0d12' : '#eef1f6')

  if (typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window) {
    import('@tauri-apps/api/window')
      .then(({ getCurrentWindow }) => getCurrentWindow().setTheme(theme))
      .catch(() => undefined)
  }
}

export function applyColorTheme(colorTheme: ColorTheme): void {
  state.colorTheme = colorTheme
  document.documentElement.dataset.accent = colorTheme
}

export function setTheme(theme: ThemeMode): void {
  applyTheme(theme)
  void db.setSetting('theme', theme)
}

export function setColorTheme(colorTheme: ColorTheme): void {
  applyColorTheme(colorTheme)
  void db.setSetting('colorTheme', colorTheme)
}

export async function initPlan(): Promise<void> {
  try {
    const [theme, colorTheme, lockHash, lockSalt, lockIterations] = await Promise.all([
      db.getSetting('theme', ''),
      db.getSetting('colorTheme', ''),
      db.getSetting('lock.hash', ''),
      db.getSetting('lock.salt', ''),
      db.getSetting('lock.iterations', ''),
    ])
    const prefersDark = window.matchMedia('(prefers-color-scheme: dark)').matches
    applyTheme(theme === 'light' || theme === 'dark' ? theme : prefersDark ? 'dark' : 'light')
    applyColorTheme(isColorTheme(colorTheme) ? colorTheme : DEFAULT_COLOR_THEME)

    state.lock = {
      enabled: Boolean(lockHash && lockSalt),
      hash: lockHash,
      salt: lockSalt,
      iterations: Number(lockIterations) || 120000,
    }
    state.locked = state.lock.enabled
    state.view = 'home'
    state.storageMode = loadMode()
    state.serverUrl = loadServer()
    state.session = loadSession()
    await refresh()
    if (state.storageMode === 'remote') {
      if (!state.session) {
        state.authOpen = true
      } else {
        void syncNow()
        startAutoSync()
      }
    }
  } catch (error) {
    state.error = errorText(error)
  } finally {
    state.ready = true
  }
}

export async function refresh(): Promise<void> {
  const [statuses, todos, notes] = await Promise.all([
    db.loadStatuses(),
    db.loadTodos(),
    db.loadNotes(),
  ])
  state.statuses = statuses
  state.todos = todos
  state.notes = notes
}

export async function saveDailyNote(date: string, content: string): Promise<void> {
  await db.saveNote(date, content)
  if (content.trim()) {
    state.notes[date] = content
  } else {
    delete state.notes[date]
  }
  scheduleSync()
}

export function noteFor(date: string): string {
  return state.notes[date] ?? ''
}

export function statusById(id: number | null): Status | undefined {
  if (id === null) return undefined
  return state.statuses.find((status) => status.id === id)
}

export function todoColor(statusId: number | null): string {
  return statusById(statusId)?.color ?? '#94a3b8'
}

export function todosFor(date: string): Todo[] {
  return state.todos
    .filter((todo) => todo.date === date)
    .sort(
      (a, b) =>
        Number(a.done) - Number(b.done) ||
        a.sortOrder - b.sortOrder ||
        a.id - b.id,
    )
}

export async function addTodo(
  date: string,
  title: string,
  statusId: number | null,
): Promise<Todo | null> {
  const trimmed = title.trim()
  if (!trimmed) return null

  const sortOrder =
    state.todos
      .filter((todo) => todo.date === date)
      .reduce((max, todo) => Math.max(max, todo.sortOrder), 0) + 1

  try {
    const todo = await db.addTodo({ date, title: trimmed, statusId, sortOrder })
    state.todos.push(todo)
    scheduleSync()
    return todo
  } catch (error) {
    notify(`添加失败：${errorText(error)}`)
    return null
  }
}

export async function setTodoDone(id: number, done: boolean): Promise<void> {
  const todo = state.todos.find((item) => item.id === id)
  if (!todo) return
  const previous = todo.done
  todo.done = done
  try {
    await db.setTodoDone(id, done)
    scheduleSync()
  } catch (error) {
    todo.done = previous
    notify(`更新失败：${errorText(error)}`)
  }
}

export async function setTodoStatus(id: number, statusId: number | null): Promise<void> {
  const todo = state.todos.find((item) => item.id === id)
  if (!todo) return
  const previous = todo.statusId
  todo.statusId = statusId
  try {
    await db.setTodoStatus(id, statusId)
    scheduleSync()
  } catch (error) {
    todo.statusId = previous
    notify(`更新失败：${errorText(error)}`)
  }
}

export async function removeTodo(id: number): Promise<void> {
  try {
    await db.deleteTodo(id)
    state.todos = state.todos.filter((todo) => todo.id !== id)
    scheduleSync()
    notify('待办已删除')
  } catch (error) {
    notify(`删除失败：${errorText(error)}`)
  }
}

export function toggleTheme(): void {
  setTheme(state.theme === 'dark' ? 'light' : 'dark')
}

export function setView(view: ViewMode): void {
  const previousView = state.view
  const previousSelected = state.selectedDate
  state.view = view
  if (view === 'home' || view === 'year' || view === 'week') {
    state.selectedDate = null
    state.pendingDayTab = null
  }
  if (view === 'week' && previousView !== 'week') {
    const anchor =
      previousSelected ||
      (state.year === now.getFullYear() && state.month === now.getMonth() + 1
        ? todayKey()
        : `${state.year}-${pad2(state.month)}-01`)
    state.weekStart = weekStartKey(anchor)
    const start = parseKey(state.weekStart)
    state.year = start.getFullYear()
    state.month = start.getMonth() + 1
  }
}

export function goHome(): void {
  setView('home')
}

export function navigate(delta: number): void {
  if (state.view === 'home') return

  if (state.view === 'year') {
    state.year += delta
    if (state.selectedDate && Number(state.selectedDate.slice(0, 4)) !== state.year) {
      state.selectedDate = null
    }
    return
  }

  if (state.view === 'week') {
    state.weekStart = addDaysKey(state.weekStart, delta * 7)
    const start = parseKey(state.weekStart)
    state.year = start.getFullYear()
    state.month = start.getMonth() + 1
    state.selectedDate = null
    state.pendingDayTab = null
    return
  }

  const next = addMonths(state.year, state.month, delta)
  state.year = next.year
  state.month = next.month
  state.selectedDate = null
  state.pendingDayTab = null
}

export function goToday(): void {
  const today = parseKey(todayKey())
  state.year = today.getFullYear()
  state.month = today.getMonth() + 1
  state.weekStart = weekStartKey(todayKey())
  if (state.view === 'month' || state.view === 'week') {
    state.selectedDate = todayKey()
    state.pendingDayTab = 'todos'
  }
}

export function selectDate(key: string): void {
  const date = parseKey(key)
  state.year = date.getFullYear()
  state.month = date.getMonth() + 1
  if (state.view === 'week') state.weekStart = weekStartKey(key)
  state.selectedDate = key
}

export function openDate(key: string): void {
  const date = parseKey(key)
  state.year = date.getFullYear()
  state.month = date.getMonth() + 1
  if (state.view === 'week') {
    state.weekStart = weekStartKey(key)
  } else {
    state.view = 'month'
  }
  state.selectedDate = key
  state.pendingDayTab = 'todos'
}

export function openDayTodo(key: string): void {
  openDate(key)
}

export function openDayNote(key: string): void {
  openDate(key)
  state.pendingDayTab = 'note'
}

export function openMonth(year: number, month: number): void {
  state.year = year
  state.month = month
  state.selectedDate = null
  state.pendingDayTab = null
  state.view = 'month'
}

export function closeDayPanel(): void {
  state.selectedDate = null
  state.pendingDayTab = null
}

let syncTimer: number | undefined
let syncPoll: number | undefined
let syncing = false
let syncAgain = false

// 本地改动后尽快推送；同时轮询服务器，让另一台设备的改动自动出现
const PUSH_DEBOUNCE = 500
const PULL_INTERVAL = 20000

function scheduleSync(): void {
  if (state.storageMode !== 'remote' || !state.session) return
  window.clearTimeout(syncTimer)
  syncTimer = window.setTimeout(() => {
    void syncNow()
  }, PUSH_DEBOUNCE)
}

export function startAutoSync(): void {
  if (state.storageMode !== 'remote' || !state.session) return
  if (syncPoll) window.clearInterval(syncPoll)
  syncPoll = window.setInterval(() => {
    if (state.storageMode !== 'remote' || !state.session || state.locked) return
    if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return
    void syncNow()
  }, PULL_INTERVAL)
}

export function stopAutoSync(): void {
  if (syncPoll) {
    window.clearInterval(syncPoll)
    syncPoll = undefined
  }
}

function handleWake(): void {
  if (state.storageMode !== 'remote' || !state.session || state.locked) return
  void syncNow()
}

if (typeof window !== 'undefined') {
  window.addEventListener('focus', handleWake)
  window.addEventListener('online', handleWake)
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') handleWake()
  })
}

export async function syncNow(): Promise<void> {
  if (!state.session) return
  if (state.storageMode !== 'remote') return
  if (syncing) {
    syncAgain = true
    return
  }
  syncing = true
  state.syncStatus = 'syncing'
  state.syncMessage = ''
  try {
    const local = await exportSnapshot()
    const result = await syncWithServer(state.session.server, state.session.token, local)
    if (result.pushed || result.replace || result.localChanged) {
      await applySnapshot(result.snapshot, result.replace)
      await refresh()
    }
    const next: RemoteSession = { ...state.session, revision: result.revision }
    state.session = next
    saveSession(next)
    state.syncStatus = 'idle'
    state.lastSyncAt = new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
    state.syncMessage = result.pushed
      ? '已同步到服务器'
      : result.localChanged || result.replace
        ? '已获取服务器更新'
        : '已是最新'
  } catch (error) {
    if (error instanceof AuthExpiredError) {
      clearSession()
      state.session = null
      state.authOpen = true
      state.syncStatus = 'error'
      state.syncMessage = '登录已过期，请重新登录'
    } else {
      state.syncStatus = 'error'
      state.syncMessage = errorText(error)
    }
  } finally {
    syncing = false
    if (syncAgain) {
      syncAgain = false
      window.setTimeout(() => void syncNow(), 200)
    }
  }
}

export function setStorageMode(mode: StorageMode): void {
  state.storageMode = mode
  saveMode(mode)
  if (mode === 'remote') {
    state.syncSettingsOpen = false
    if (!state.session) {
      state.authOpen = true
    } else {
      void syncNow()
      startAutoSync()
    }
  } else {
    stopAutoSync()
    state.authOpen = false
    state.syncStatus = 'idle'
    state.syncMessage = ''
  }
}

export function setServerUrl(url: string): void {
  state.serverUrl = url.trim().replace(/\/+$/, '')
  saveServer(state.serverUrl)
}

export async function loginRemote(server: string, username: string, password: string): Promise<void> {
  const result = await loginUser(server, username, password)
  setServerUrl(server)
  state.session = {
    server: state.serverUrl,
    token: result.token,
    username: result.username,
    revision: 0,
  }
  saveSession(state.session)
  state.storageMode = 'remote'
  saveMode('remote')
  state.authOpen = false
  state.syncStatus = 'idle'
  await syncNow()
  startAutoSync()
}

export async function registerRemote(server: string, username: string, password: string): Promise<void> {
  const result = await registerUser(server, username, password)
  setServerUrl(server)
  state.session = {
    server: state.serverUrl,
    token: result.token,
    username: result.username,
    revision: 0,
  }
  saveSession(state.session)
  state.storageMode = 'remote'
  saveMode('remote')
  state.authOpen = false
  state.syncStatus = 'idle'
  await syncNow()
  startAutoSync()
}

export function logoutRemote(): void {
  clearSession()
  state.session = null
  state.syncStatus = 'idle'
  state.syncMessage = ''
  state.lastSyncAt = ''
  stopAutoSync()
  state.syncSettingsOpen = false
  if (state.storageMode === 'remote') state.authOpen = true
}

export function openSyncSettings(): void {
  state.syncSettingsOpen = true
}

export function closeSyncSettings(): void {
  state.syncSettingsOpen = false
}

export function openAuth(): void {
  state.syncSettingsOpen = false
  state.authOpen = true
}

export function closeAuth(): void {
  if (state.session) state.authOpen = false
}

async function verifyLockPassword(password: string): Promise<boolean> {
  if (!state.lock.enabled) return true
  try {
    return await verifyPassword(
      password,
      state.lock.salt,
      state.lock.iterations,
      state.lock.hash,
    )
  } catch {
    return false
  }
}

export async function unlockWithPassword(password: string): Promise<boolean> {
  const ok = await verifyLockPassword(password)
  if (ok) state.locked = false
  return ok
}

export async function setStartupPassword(password: string): Promise<boolean> {
  if (password.length < 4) {
    notify('启动密码至少 4 位')
    return false
  }
  try {
    const config = await createPasswordConfig(password)
    await Promise.all([
      db.setSetting('lock.hash', config.hash),
      db.setSetting('lock.salt', config.salt),
      db.setSetting('lock.iterations', String(config.iterations)),
    ])
    state.lock = { enabled: true, ...config }
    notify('启动密码已启用')
    return true
  } catch (error) {
    notify(`设置失败：${errorText(error)}`)
    return false
  }
}

export async function changeStartupPassword(
  current: string,
  next: string,
): Promise<boolean> {
  if (next.length < 4) {
    notify('启动密码至少 4 位')
    return false
  }
  if (!(await verifyLockPassword(current))) return false
  try {
    const config = await createPasswordConfig(next)
    await Promise.all([
      db.setSetting('lock.hash', config.hash),
      db.setSetting('lock.salt', config.salt),
      db.setSetting('lock.iterations', String(config.iterations)),
    ])
    state.lock = { enabled: true, ...config }
    notify('启动密码已更新')
    return true
  } catch (error) {
    notify(`修改失败：${errorText(error)}`)
    return false
  }
}

export async function disableStartupPassword(current: string): Promise<boolean> {
  if (!(await verifyLockPassword(current))) return false
  try {
    await Promise.all([
      db.deleteSetting('lock.hash'),
      db.deleteSetting('lock.salt'),
      db.deleteSetting('lock.iterations'),
    ])
    state.lock = { enabled: false, hash: '', salt: '', iterations: 120000 }
    state.locked = false
    notify('启动密码已关闭')
    return true
  } catch (error) {
    notify(`关闭失败：${errorText(error)}`)
    return false
  }
}

export function openPasswordSettings(): void {
  state.passwordSettingsOpen = true
}

export function closePasswordSettings(): void {
  state.passwordSettingsOpen = false
}

export function openThemeSettings(): void {
  state.themeSettingsOpen = true
}

export function closeThemeSettings(): void {
  state.themeSettingsOpen = false
}

export function openDataTransfer(): void {
  state.dataTransferOpen = true
}

export function closeDataTransfer(): void {
  state.dataTransferOpen = false
}

export async function exportData(): Promise<void> {
  try {
    const backup = makeBackup(state.statuses, state.todos, state.notes)
    const saved = await saveBackupFile(backup)
    if (saved) notify('备份已导出')
  } catch (error) {
    notify(`导出失败：${errorText(error)}`)
  }
}

export async function importDataFromText(text: string): Promise<void> {
  let backup: BackupData
  try {
    backup = parseBackup(text)
  } catch (error) {
    notify(`导入失败：${errorText(error)}`)
    return
  }

  const todoCount = backup.todos.length
  const noteCount = Object.keys(backup.notes).length
  requestConfirm(
    {
      title: '导入备份',
      message:
        `将导入 ${backup.statuses.length} 个状态、${todoCount} 条待办、${noteCount} 篇记事，并覆盖当前全部数据。` +
        (state.storageMode === 'remote'
          ? '当前开启了远程同步，导入后这些数据会与云端合并，可能出现重复；建议先切换到「仅本机」再导入。'
          : '') +
        '此操作无法撤销。',
      confirmText: '覆盖导入',
    },
    () => {
      void applyImport(backup)
    },
  )
}

async function applyImport(backup: BackupData): Promise<void> {
  try {
    await db.replaceAllData(backup.statuses, backup.todos, backup.notes)
    closeDayPanel()
    await refresh()
    scheduleSync()
    state.dataTransferOpen = false
    notify(
      `已导入 ${backup.todos.length} 条待办、${Object.keys(backup.notes).length} 篇记事`,
    )
  } catch (error) {
    notify(`导入失败：${errorText(error)}`)
  }
}

export function openSearch(): void {
  state.searchOpen = true
}

export function closeSearch(): void {
  state.searchOpen = false
}

export function openStatusManager(): void {
  state.statusManagerOpen = true
}

export function closeStatusManager(): void {
  state.statusManagerOpen = false
}

export function requestConfirm(
  options: { title?: string; message: string; confirmText?: string },
  action: () => void,
): void {
  state.confirm = {
    title: options.title ?? '请确认',
    message: options.message,
    confirmText: options.confirmText ?? '确认',
    action,
  }
}

export function cancelConfirm(): void {
  state.confirm = null
}

export function resolveConfirm(): void {
  const pending = state.confirm
  state.confirm = null
  pending?.action()
}

export async function addStatus(name: string, color: string): Promise<void> {
  const trimmed = name.trim()
  if (!trimmed) {
    notify('请填写状态名称')
    return
  }
  const sortOrder = state.statuses.reduce((max, status) => Math.max(max, status.sortOrder), -1) + 1
  await db.saveStatus({ id: null, name: trimmed, color, sortOrder })
  await refresh()
  scheduleSync()
  notify('状态已添加')
}

export async function updateStatus(status: Status): Promise<void> {
  const trimmed = status.name.trim()
  if (!trimmed) {
    notify('状态名称不能为空')
    return
  }
  await db.saveStatus({
    id: status.id,
    name: trimmed,
    color: status.color,
    sortOrder: status.sortOrder,
  })
  await refresh()
  scheduleSync()
}

export async function removeStatus(id: number): Promise<void> {
  await db.deleteStatus(id)
  await refresh()
  scheduleSync()
  notify('状态已删除')
}
