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
  syncAttachmentFiles,
  syncWithServer,
  loginUser,
  registerUser,
  type RemoteSession,
  type StorageMode,
} from '../lib/sync'
import { applySnapshot, exportSnapshot } from '../lib/db'
import { makeBackup, parseBackup, type BackupData } from '../lib/backup'
import {
  initAttachmentStorage,
  saveAttachmentFromBase64,
  saveImageAttachment,
} from '../lib/attachments'
import { markdownToNoteHtml, sanitizeNoteHtml } from '../lib/noteHtml'
import { saveBackupFile } from '../lib/backupFile'
import { createPasswordConfig, verifyPassword } from '../lib/password'
import { DEFAULT_COLOR_THEME, isColorTheme } from '../lib/themes'
import type {
  ColorTheme,
  ConfirmRequest,
  LockConfig,
  Note,
  NoteCategory,
  NoteInput,
  NotesLayout,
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
  noteCategories: [] as NoteCategory[],
  notes: [] as Note[],
  notesLayout: 'three' as NotesLayout,
  notesCategoryFilter: 'all' as 'all' | 'favorite' | 'uncategorized' | number,
  activeNoteId: null as number | null,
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
    await initAttachmentStorage()
    const [theme, colorTheme, lockHash, lockSalt, lockIterations, notesLayout] = await Promise.all([
      db.getSetting('theme', ''),
      db.getSetting('colorTheme', ''),
      db.getSetting('lock.hash', ''),
      db.getSetting('lock.salt', ''),
      db.getSetting('lock.iterations', ''),
      db.getSetting('notes.layout', ''),
    ])
    state.notesLayout = notesLayout === 'two' ? 'two' : 'three'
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
    if (!(await db.getSetting('notes.html.v1', ''))) {
      await migrateNotesToHtml()
      await db.setSetting('notes.html.v1', '1')
    }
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
  const [statuses, todos, noteCategories, notes] = await Promise.all([
    db.loadStatuses(),
    db.loadTodos(),
    db.loadNoteCategories(),
    db.loadNotes(),
  ])
  state.statuses = statuses
  state.todos = todos
  state.noteCategories = noteCategories
  // 尚未落盘的本地记事编辑优先于刚读取的数据，避免同步刷新覆盖正在输入的内容
  const pendingNotes = new Map<number, Note>()
  for (const id of noteSaveTimers.keys()) {
    const note = state.notes.find((item) => item.id === id)
    if (note) pendingNotes.set(id, note)
  }
  state.notes = notes.map((note) => pendingNotes.get(note.id) ?? note)
  for (const [id, note] of pendingNotes) {
    if (!state.notes.some((item) => item.id === id)) state.notes.push(note)
  }
}

async function migrateNotesToHtml(): Promise<void> {
  const notes = await db.loadNotes()
  const stamp = new Date().toISOString()
  let changed = false
  for (const note of notes) {
    if (!note.content.trim()) continue
    const html = markdownToNoteHtml(note.content)
    if (html !== note.content) {
      await db.saveNote({ ...note, content: html, updatedAt: stamp })
      changed = true
    }
  }
  if (changed) await refresh()
}

function noteNow(): string {
  return new Date().toISOString()
}

function bumpLocalVersion(): void {
  localVersion += 1
}

const noteSaveTimers = new Map<number, number>()

function scheduleNotePersist(id: number): void {
  const existing = noteSaveTimers.get(id)
  if (existing !== undefined) window.clearTimeout(existing)
  noteSaveTimers.set(
    id,
    window.setTimeout(() => {
      noteSaveTimers.delete(id)
      void flushNote(id)
    }, 350),
  )
}

async function flushNote(id: number): Promise<void> {
  const note = state.notes.find((item) => item.id === id)
  if (!note) return
  try {
    await db.saveNote(note)
    scheduleSync()
  } catch (error) {
    notify(`保存记事失败：${errorText(error)}`)
  }
}

export async function flushAllNotes(): Promise<void> {
  const ids = [...noteSaveTimers.keys()]
  for (const id of ids) {
    const timer = noteSaveTimers.get(id)
    if (timer !== undefined) window.clearTimeout(timer)
    noteSaveTimers.delete(id)
  }
  for (const id of ids) await flushNote(id)
}

export function noteById(id: number | null): Note | undefined {
  if (id === null) return undefined
  return state.notes.find((note) => note.id === id)
}

export function categoryById(id: number | null): NoteCategory | undefined {
  if (id === null) return undefined
  return state.noteCategories.find((category) => category.id === id)
}

export function descendantCategoryIds(id: number): number[] {
  const result: number[] = []
  const stack = [id]
  const seen = new Set<number>()
  while (stack.length) {
    const current = stack.pop() as number
    if (seen.has(current)) continue
    seen.add(current)
    result.push(current)
    for (const category of state.noteCategories) {
      if (category.parentId === current) stack.push(category.id)
    }
  }
  return result
}

export function notesCountInCategory(id: number): number {
  const ids = new Set(descendantCategoryIds(id))
  return state.notes.filter((note) => note.categoryId !== null && ids.has(note.categoryId)).length
}

export function setNotesLayout(layout: NotesLayout): void {
  state.notesLayout = layout
  void db.setSetting('notes.layout', layout)
}

export function setNotesCategoryFilter(filter: 'all' | 'favorite' | 'uncategorized' | number): void {
  state.notesCategoryFilter = filter
}

export function selectNote(id: number | null): void {
  state.activeNoteId = id
}

export function openNote(id: number): void {
  const note = state.notes.find((item) => item.id === id)
  if (!note) return
  state.view = 'notes'
  state.selectedDate = null
  state.pendingDayTab = null
  state.notesCategoryFilter = 'all'
  state.activeNoteId = id
}

export async function newNote(categoryId?: number | null): Promise<Note | null> {
  let targetCategory: number | null
  if (categoryId !== undefined) {
    targetCategory = categoryId
  } else if (typeof state.notesCategoryFilter === 'number') {
    targetCategory = state.notesCategoryFilter
  } else if (state.notesCategoryFilter === 'uncategorized') {
    targetCategory = null
  } else {
    targetCategory = null
  }
  try {
    const note = await db.addNote({
      title: '',
      content: '',
      categoryId: targetCategory,
      tags: [],
      pinned: false,
      favorite: false,
    })
    state.notes.push(note)
    bumpLocalVersion()
    if (
      state.notesCategoryFilter === 'favorite' ||
      (typeof state.notesCategoryFilter === 'number' && state.notesCategoryFilter !== targetCategory) ||
      (state.notesCategoryFilter === 'uncategorized' && targetCategory !== null)
    ) {
      state.notesCategoryFilter = targetCategory !== null ? targetCategory : 'uncategorized'
    }
    state.activeNoteId = note.id
    state.view = 'notes'
    state.selectedDate = null
    state.pendingDayTab = null
    scheduleSync()
    return note
  } catch (error) {
    notify(`新建记事失败：${errorText(error)}`)
    return null
  }
}

export function updateNote(id: number, patch: Partial<NoteInput>): void {
  const note = state.notes.find((item) => item.id === id)
  if (!note) return
  const safePatch =
    patch.content !== undefined ? { ...patch, content: sanitizeNoteHtml(patch.content) } : patch
  Object.assign(note, safePatch)
  note.updatedAt = noteNow()
  bumpLocalVersion()
  scheduleNotePersist(id)
}

export async function addNoteImage(file: File): Promise<{ id: string; alt: string } | null> {
  try {
    const saved = await saveImageAttachment(file)
    await db.addAttachment({ uid: saved.id, mime: saved.mime, size: saved.size })
    scheduleSync()
    return { id: saved.id, alt: file.name.replace(/\.[^.]+$/, '').slice(0, 60) }
  } catch (error) {
    notify(`添加图片失败：${errorText(error)}`)
    return null
  }
}

export async function removeNote(id: number): Promise<void> {
  const timer = noteSaveTimers.get(id)
  if (timer !== undefined) {
    window.clearTimeout(timer)
    noteSaveTimers.delete(id)
  }
  try {
    await db.deleteNote(id)
    state.notes = state.notes.filter((note) => note.id !== id)
    if (state.activeNoteId === id) state.activeNoteId = null
    bumpLocalVersion()
    scheduleSync()
    notify('记事已删除')
  } catch (error) {
    notify(`删除记事失败：${errorText(error)}`)
  }
}

export async function addNoteCategory(name: string, parentId: number | null): Promise<boolean> {
  const trimmed = name.trim()
  if (!trimmed) {
    notify('请填写分类名称')
    return false
  }
  const siblings = state.noteCategories.filter((category) => category.parentId === parentId)
  const sortOrder = siblings.reduce((max, category) => Math.max(max, category.sortOrder), -1) + 1
  try {
    const category = await db.addNoteCategory({ name: trimmed, parentId, sortOrder })
    state.noteCategories.push(category)
    bumpLocalVersion()
    scheduleSync()
    notify('分类已创建')
    return true
  } catch (error) {
    notify(`创建分类失败：${errorText(error)}`)
    return false
  }
}

export async function updateNoteCategory(
  id: number,
  name: string,
  parentId: number | null,
): Promise<boolean> {
  const trimmed = name.trim()
  if (!trimmed) {
    notify('请填写分类名称')
    return false
  }
  const category = state.noteCategories.find((item) => item.id === id)
  if (!category) return false
  if (parentId !== null && descendantCategoryIds(id).includes(parentId)) {
    notify('不能把分类移动到它自己或子分类下')
    return false
  }
  try {
    const updated: NoteCategory = { ...category, name: trimmed, parentId }
    await db.saveNoteCategory(updated, noteNow())
    bumpLocalVersion()
    await refresh()
    scheduleSync()
    notify('分类已更新')
    return true
  } catch (error) {
    notify(`更新分类失败：${errorText(error)}`)
    return false
  }
}

export function removeNoteCategory(id: number): void {
  const category = state.noteCategories.find((item) => item.id === id)
  if (!category) return
  const ids = descendantCategoryIds(id)
  const childCount = ids.length - 1
  const idSet = new Set(ids)
  const noteCount = state.notes.filter(
    (note) => note.categoryId !== null && idSet.has(note.categoryId),
  ).length
  const suffix = childCount > 0 ? `及其 ${childCount} 个子分类` : ''
  const message =
    noteCount > 0
      ? `删除分类「${category.name}」${suffix}后，该分类下的 ${noteCount} 篇记事将移动到「未分类」。`
      : `确定删除分类「${category.name}」${suffix}吗？`
  requestConfirm(
    {
      title: '删除分类',
      message,
      confirmText: '删除',
    },
    () => {
      void applyRemoveNoteCategory(ids, noteCount)
    },
  )
}

async function applyRemoveNoteCategory(ids: number[], movedNotes: number): Promise<void> {
  try {
    await db.deleteNoteCategories(ids)
    if (typeof state.notesCategoryFilter === 'number' && ids.includes(state.notesCategoryFilter)) {
      state.notesCategoryFilter = 'uncategorized'
    }
    bumpLocalVersion()
    await refresh()
    scheduleSync()
    notify(movedNotes > 0 ? `分类已删除，${movedNotes} 篇记事已移至未分类` : '分类已删除')
  } catch (error) {
    notify(`删除分类失败：${errorText(error)}`)
  }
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
    bumpLocalVersion()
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
  bumpLocalVersion()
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
  bumpLocalVersion()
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
    bumpLocalVersion()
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
  if (view === 'home' || view === 'year' || view === 'week' || view === 'notes') {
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
  if (state.view === 'home' || state.view === 'notes') return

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
// 本地数据版本号：每次本地修改递增，用于避免同步结果覆盖同步期间的新编辑
let localVersion = 0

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
  const startVersion = localVersion
  try {
    await flushAllNotes()
    const local = await exportSnapshot()
    const result = await syncWithServer(state.session.server, state.session.token, local)
    // 同步期间如果又修改了本地数据，不覆盖本地状态，稍后重新同步合并
    const changedDuringSync = localVersion !== startVersion
    if (!changedDuringSync && (result.pushed || result.replace || result.localChanged)) {
      await applySnapshot(result.snapshot, result.replace)
      await refresh()
    }
    await syncAttachmentFiles(state.session.server, state.session.token, result.snapshot.attachments)
    if (!changedDuringSync && noteSaveTimers.size > 0) {
      syncAgain = true
    }
    const next: RemoteSession = { ...state.session, revision: result.revision }
    state.session = next
    saveSession(next)
    state.syncStatus = 'idle'
    state.lastSyncAt = new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
    if (changedDuringSync) {
      syncAgain = true
      state.syncMessage = '正在同步最新改动…'
    } else {
      state.syncMessage = result.pushed
        ? '已同步到服务器'
        : result.localChanged || result.replace
          ? '已获取服务器更新'
          : '已是最新'
    }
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
    const backup = await makeBackup(
      state.statuses,
      state.todos,
      state.noteCategories,
      state.notes,
      await db.loadAttachments(),
    )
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
  const noteCount = backup.notes.length
  requestConfirm(
    {
      title: '导入备份',
      message:
        `将导入 ${backup.statuses.length} 个状态、${todoCount} 条待办、${backup.noteCategories.length} 个记事分类、${noteCount} 篇记事、${backup.attachments.length} 个图片附件，并覆盖当前全部数据。` +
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
    for (const timer of noteSaveTimers.values()) window.clearTimeout(timer)
    noteSaveTimers.clear()
    for (const attachment of backup.attachments) {
      await saveAttachmentFromBase64(attachment.id, attachment.data)
    }
    await db.replaceAllData(
      backup.statuses,
      backup.todos,
      backup.noteCategories,
      backup.notes,
      backup.attachments.map((attachment) => ({
        uid: attachment.id,
        mime: attachment.mime,
        size: attachment.size,
        createdAt: attachment.createdAt,
        updatedAt: attachment.updatedAt,
        deleted: false,
      })),
    )
    closeDayPanel()
    bumpLocalVersion()
    await refresh()
    scheduleSync()
    state.dataTransferOpen = false
    notify(
      `已导入 ${backup.todos.length} 条待办、${backup.notes.length} 篇记事${backup.attachments.length ? `、${backup.attachments.length} 张图片` : ''}`,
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
  bumpLocalVersion()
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
  bumpLocalVersion()
  await refresh()
  scheduleSync()
}

export async function removeStatus(id: number): Promise<void> {
  await db.deleteStatus(id)
  bumpLocalVersion()
  await refresh()
  scheduleSync()
  notify('状态已删除')
}
