import Database from '@tauri-apps/plugin-sql'
import type { Status, StatusInput, Todo, TodoInput } from '../types'

const IS_TAURI = typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window
const DB_URL = 'sqlite:plan.db'

const LS_KEYS = {
  statuses: 'shiguang.statuses.v1',
  todos: 'shiguang.todos.v1',
  notes: 'shiguang.notes.v1',
  settings: 'shiguang.settings.v1',
} as const

const DEFAULT_STATUSES: Array<Omit<Status, 'id'>> = [
  { name: '待办', color: '#3b82f6', sortOrder: 0 },
  { name: '进行中', color: '#f59e0b', sortOrder: 1 },
  { name: '已完成', color: '#10b981', sortOrder: 2 },
  { name: '重要', color: '#ef4444', sortOrder: 3 },
  { name: '灵感', color: '#8b5cf6', sortOrder: 4 },
]

let databasePromise: Promise<Database> | null = null

function getDatabase(): Promise<Database> {
  if (!databasePromise) {
    databasePromise = Database.load(DB_URL)
  }
  return databasePromise
}

export function newUid(): string {
  const cryptoObj = typeof crypto !== 'undefined' ? crypto : undefined
  if (cryptoObj?.randomUUID) {
    return cryptoObj.randomUUID().replace(/-/g, '')
  }
  return `${Date.now().toString(16)}${Math.random().toString(16).slice(2, 12)}`
}

function nowIso(): string {
  return new Date().toISOString()
}

function readLocal<T>(key: string, fallback: T): T {
  try {
    const raw = window.localStorage.getItem(key)
    return raw ? (JSON.parse(raw) as T) : fallback
  } catch {
    return fallback
  }
}

function writeLocal(key: string, value: unknown): void {
  window.localStorage.setItem(key, JSON.stringify(value))
}

interface SyncStatus {
  uid: string
  name: string
  color: string
  sortOrder: number
  updatedAt: string
  deleted: boolean
}

interface SyncTodo {
  uid: string
  date: string
  title: string
  statusUid: string | null
  done: boolean
  sortOrder: number
  updatedAt: string
  deleted: boolean
}

interface SyncNote {
  date: string
  content: string
  updatedAt: string
  deleted: boolean
}

export interface SyncSnapshot {
  statuses: SyncStatus[]
  todos: SyncTodo[]
  notes: SyncNote[]
}

export function emptySnapshot(): SyncSnapshot {
  return { statuses: [], todos: [], notes: [] }
}

type LocalStatus = Status & { uid: string; updatedAt: string; deleted: boolean }
type LocalTodo = Todo & { uid: string; updatedAt: string; deleted: boolean }
type LocalNote = { content: string; updatedAt: string; deleted: boolean }

function ensureLocalSeed(): void {
  if (!window.localStorage.getItem(LS_KEYS.statuses)) {
    writeLocal(
      LS_KEYS.statuses,
      DEFAULT_STATUSES.map((status, index) => ({
        ...status,
        id: index + 1,
        uid: newUid(),
        updatedAt: '',
        deleted: false,
      })),
    )
  }
  if (!window.localStorage.getItem(LS_KEYS.todos)) {
    writeLocal(LS_KEYS.todos, [])
  }
  if (!window.localStorage.getItem(LS_KEYS.notes)) {
    writeLocal(LS_KEYS.notes, {})
  }
  if (!window.localStorage.getItem(LS_KEYS.settings)) {
    writeLocal(LS_KEYS.settings, {})
  }
  window.localStorage.removeItem('shiguang.events.v1')
}

/** 兼容旧版本数据：补 uid / updatedAt / deleted，并把旧记事迁移为带元信息的结构 */
function normalizeLocal(): { statuses: LocalStatus[]; todos: LocalTodo[]; notes: Record<string, LocalNote> } {
  ensureLocalSeed()
  const rawStatuses = readLocal<Array<Status & Partial<LocalStatus>>>(LS_KEYS.statuses, [])
  const statuses: LocalStatus[] = rawStatuses.map((item) => ({
    id: item.id,
    name: item.name,
    color: item.color,
    sortOrder: item.sortOrder,
    uid: item.uid || newUid(),
    updatedAt: item.updatedAt || '',
    deleted: Boolean(item.deleted),
  }))

  const rawTodos = readLocal<Array<Todo & Partial<LocalTodo>>>(LS_KEYS.todos, [])
  const todos: LocalTodo[] = rawTodos.map((item) => ({
    id: item.id,
    date: item.date,
    title: item.title,
    statusId: item.statusId ?? null,
    done: Boolean(item.done),
    sortOrder: item.sortOrder,
    uid: item.uid || newUid(),
    updatedAt: item.updatedAt || '',
    deleted: Boolean(item.deleted),
  }))

  const rawNotes = readLocal<Record<string, string | LocalNote>>(LS_KEYS.notes, {})
  const notes: Record<string, LocalNote> = {}
  for (const [date, value] of Object.entries(rawNotes)) {
    notes[date] =
      typeof value === 'string'
        ? { content: value, updatedAt: '', deleted: false }
        : { content: value.content ?? '', updatedAt: value.updatedAt ?? '', deleted: Boolean(value.deleted) }
  }

  writeLocal(LS_KEYS.statuses, statuses)
  writeLocal(LS_KEYS.todos, todos)
  writeLocal(LS_KEYS.notes, notes)
  return { statuses, todos, notes }
}

interface StatusRow {
  id: number
  uid: string
  name: string
  color: string
  sort_order: number
}

interface TodoRow {
  id: number
  uid: string
  date: string
  title: string
  status_id: number | null
  done: number
  sort_order: number
}

function rowToTodo(row: TodoRow): Todo {
  return {
    id: row.id,
    date: row.date,
    title: row.title,
    statusId: row.status_id,
    done: Boolean(row.done),
    sortOrder: row.sort_order,
  }
}

export async function loadStatuses(): Promise<Status[]> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<StatusRow[]>(
      'SELECT id, uid, name, color, sort_order FROM statuses WHERE deleted = 0 ORDER BY sort_order, id',
    )
    return rows.map((row) => ({
      id: row.id,
      name: row.name,
      color: row.color,
      sortOrder: row.sort_order,
    }))
  }

  const { statuses } = normalizeLocal()
  return statuses
    .filter((status) => !status.deleted)
    .map(({ id, name, color, sortOrder }) => ({ id, name, color, sortOrder }))
    .sort((a, b) => a.sortOrder - b.sortOrder || a.id - b.id)
}

export async function saveStatus(input: StatusInput): Promise<number> {
  if (IS_TAURI) {
    const db = await getDatabase()
    if (input.id) {
      await db.execute(
        'UPDATE statuses SET name = $1, color = $2, sort_order = $3, updated_at = $4 WHERE id = $5',
        [input.name, input.color, input.sortOrder, nowIso(), input.id],
      )
      return input.id
    }
    await db.execute(
      'INSERT INTO statuses (uid, name, color, sort_order, updated_at, deleted) VALUES ($1, $2, $3, $4, $5, 0)',
      [newUid(), input.name, input.color, input.sortOrder, nowIso()],
    )
    const rows = await db.select<Array<{ id: number }>>(
      'SELECT id FROM statuses ORDER BY id DESC LIMIT 1',
    )
    return rows[0]?.id ?? 0
  }

  const { statuses } = normalizeLocal()
  if (input.id) {
    const next = statuses.map((status) =>
      status.id === input.id
        ? {
            ...status,
            name: input.name,
            color: input.color,
            sortOrder: input.sortOrder,
            updatedAt: nowIso(),
          }
        : status,
    )
    writeLocal(LS_KEYS.statuses, next)
    return input.id
  }

  const id = statuses.reduce((max, status) => Math.max(max, status.id), 0) + 1
  statuses.push({
    id,
    name: input.name,
    color: input.color,
    sortOrder: input.sortOrder,
    uid: newUid(),
    updatedAt: nowIso(),
    deleted: false,
  })
  writeLocal(LS_KEYS.statuses, statuses)
  return id
}

export async function deleteStatus(id: number): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const stamp = nowIso()
    await db.execute('UPDATE todos SET status_id = NULL, updated_at = $2 WHERE status_id = $1', [
      id,
      stamp,
    ])
    await db.execute('UPDATE statuses SET deleted = 1, updated_at = $2 WHERE id = $1', [id, stamp])
    return
  }

  const { statuses, todos } = normalizeLocal()
  const stamp = nowIso()
  writeLocal(
    LS_KEYS.statuses,
    statuses.map((status) =>
      status.id === id ? { ...status, deleted: true, updatedAt: stamp } : status,
    ),
  )
  writeLocal(
    LS_KEYS.todos,
    todos.map((todo) =>
      todo.statusId === id ? { ...todo, statusId: null, updatedAt: stamp } : todo,
    ),
  )
}

export async function loadTodos(): Promise<Todo[]> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<TodoRow[]>(
      'SELECT id, uid, date, title, status_id, done, sort_order FROM todos WHERE deleted = 0 ORDER BY date, done, sort_order, id',
    )
    return rows.map(rowToTodo)
  }

  const { todos } = normalizeLocal()
  return todos
    .filter((todo) => !todo.deleted)
    .map(({ id, date, title, statusId, done, sortOrder }) => ({
      id,
      date,
      title,
      statusId,
      done,
      sortOrder,
    }))
    .sort(
      (a, b) =>
        a.date.localeCompare(b.date) ||
        Number(a.done) - Number(b.done) ||
        a.sortOrder - b.sortOrder ||
        a.id - b.id,
    )
}

export async function addTodo(input: TodoInput): Promise<Todo> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      'INSERT INTO todos (uid, date, title, status_id, done, sort_order, updated_at, deleted) VALUES ($1, $2, $3, $4, 0, $5, $6, 0)',
      [newUid(), input.date, input.title, input.statusId, input.sortOrder, nowIso()],
    )
    const rows = await db.select<Array<{ id: number }>>('SELECT id FROM todos ORDER BY id DESC LIMIT 1')
    return {
      id: rows[0]?.id ?? 0,
      date: input.date,
      title: input.title,
      statusId: input.statusId,
      done: false,
      sortOrder: input.sortOrder,
    }
  }

  const { todos } = normalizeLocal()
  const todo: LocalTodo = {
    id: todos.reduce((max, item) => Math.max(max, item.id), 0) + 1,
    date: input.date,
    title: input.title,
    statusId: input.statusId,
    done: false,
    sortOrder: input.sortOrder,
    uid: newUid(),
    updatedAt: nowIso(),
    deleted: false,
  }
  todos.push(todo)
  writeLocal(LS_KEYS.todos, todos)
  return {
    id: todo.id,
    date: todo.date,
    title: todo.title,
    statusId: todo.statusId,
    done: todo.done,
    sortOrder: todo.sortOrder,
  }
}

export async function setTodoDone(id: number, done: boolean): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('UPDATE todos SET done = $1, updated_at = $2 WHERE id = $3', [
      done ? 1 : 0,
      nowIso(),
      id,
    ])
    return
  }

  const { todos } = normalizeLocal()
  writeLocal(
    LS_KEYS.todos,
    todos.map((todo) => (todo.id === id ? { ...todo, done, updatedAt: nowIso() } : todo)),
  )
}

export async function setTodoStatus(id: number, statusId: number | null): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('UPDATE todos SET status_id = $1, updated_at = $2 WHERE id = $3', [
      statusId,
      nowIso(),
      id,
    ])
    return
  }

  const { todos } = normalizeLocal()
  writeLocal(
    LS_KEYS.todos,
    todos.map((todo) => (todo.id === id ? { ...todo, statusId, updatedAt: nowIso() } : todo)),
  )
}

export async function deleteTodo(id: number): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('UPDATE todos SET deleted = 1, updated_at = $2 WHERE id = $1', [id, nowIso()])
    return
  }

  const { todos } = normalizeLocal()
  writeLocal(
    LS_KEYS.todos,
    todos.map((todo) => (todo.id === id ? { ...todo, deleted: true, updatedAt: nowIso() } : todo)),
  )
}

export async function loadNotes(): Promise<Record<string, string>> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<Array<{ date: string; content: string }>>(
      'SELECT date, content FROM daily_notes WHERE deleted = 0 ORDER BY date',
    )
    const notes: Record<string, string> = {}
    for (const row of rows) {
      if (row.content.trim()) notes[row.date] = row.content
    }
    return notes
  }

  const { notes } = normalizeLocal()
  const result: Record<string, string> = {}
  for (const [date, note] of Object.entries(notes)) {
    if (!note.deleted && note.content.trim()) result[date] = note.content
  }
  return result
}

export async function saveNote(date: string, content: string): Promise<void> {
  const empty = !content.trim()
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      `INSERT INTO daily_notes (date, content, updated_at, deleted) VALUES ($1, $2, $3, $4)
       ON CONFLICT(date) DO UPDATE SET content = excluded.content,
         updated_at = excluded.updated_at, deleted = excluded.deleted`,
      [date, content, nowIso(), empty ? 1 : 0],
    )
    return
  }

  const { notes } = normalizeLocal()
  notes[date] = { content, updatedAt: nowIso(), deleted: empty }
  writeLocal(LS_KEYS.notes, notes)
}

export async function replaceAllData(
  statuses: Status[],
  todos: Todo[],
  notes: Record<string, string>,
): Promise<void> {
  const stamp = nowIso()
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('DELETE FROM todos')
    await db.execute('DELETE FROM daily_notes')
    await db.execute('DELETE FROM statuses')

    for (const status of statuses) {
      await db.execute(
        'INSERT INTO statuses (id, uid, name, color, sort_order, updated_at, deleted) VALUES ($1, $2, $3, $4, $5, $6, 0)',
        [status.id, newUid(), status.name, status.color, status.sortOrder, stamp],
      )
    }
    for (const todo of todos) {
      await db.execute(
        'INSERT INTO todos (id, uid, date, title, status_id, done, sort_order, updated_at, deleted) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 0)',
        [todo.id, newUid(), todo.date, todo.title, todo.statusId, todo.done ? 1 : 0, todo.sortOrder, stamp],
      )
    }
    for (const [date, content] of Object.entries(notes)) {
      await db.execute(
        'INSERT INTO daily_notes (date, content, updated_at, deleted) VALUES ($1, $2, $3, 0)',
        [date, content, stamp],
      )
    }
    return
  }

  const localNotes: Record<string, LocalNote> = {}
  for (const [date, content] of Object.entries(notes)) {
    localNotes[date] = { content, updatedAt: stamp, deleted: !content.trim() }
  }
  writeLocal(
    LS_KEYS.statuses,
    statuses.map((status) => ({ ...status, uid: newUid(), updatedAt: stamp, deleted: false })),
  )
  writeLocal(
    LS_KEYS.todos,
    todos.map((todo) => ({ ...todo, uid: newUid(), updatedAt: stamp, deleted: false })),
  )
  writeLocal(LS_KEYS.notes, localNotes)
}

export async function exportSnapshot(): Promise<SyncSnapshot> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const statuses = await db.select<
      Array<{
        uid: string
        name: string
        color: string
        sort_order: number
        updated_at: string
        deleted: number
      }>
    >('SELECT uid, name, color, sort_order, updated_at, deleted FROM statuses')
    const todos = await db.select<
      Array<{
        uid: string
        date: string
        title: string
        status_uid: string | null
        done: number
        sort_order: number
        updated_at: string
        deleted: number
      }>
    >(
      `SELECT t.uid, t.date, t.title, s.uid AS status_uid, t.done, t.sort_order,
              t.updated_at, t.deleted
       FROM todos t LEFT JOIN statuses s ON s.id = t.status_id`,
    )
    const notes = await db.select<
      Array<{ date: string; content: string; updated_at: string; deleted: number }>
    >('SELECT date, content, updated_at, deleted FROM daily_notes')
    return {
      statuses: statuses.map((row) => ({
        uid: row.uid,
        name: row.name,
        color: row.color,
        sortOrder: row.sort_order,
        updatedAt: row.updated_at,
        deleted: Boolean(row.deleted),
      })),
      todos: todos.map((row) => ({
        uid: row.uid,
        date: row.date,
        title: row.title,
        statusUid: row.status_uid,
        done: Boolean(row.done),
        sortOrder: row.sort_order,
        updatedAt: row.updated_at,
        deleted: Boolean(row.deleted),
      })),
      notes: notes.map((row) => ({
        date: row.date,
        content: row.content,
        updatedAt: row.updated_at,
        deleted: Boolean(row.deleted),
      })),
    }
  }

  const { statuses, todos, notes } = normalizeLocal()
  return {
    statuses: statuses.map(({ uid, name, color, sortOrder, updatedAt, deleted }) => ({
      uid,
      name,
      color,
      sortOrder,
      updatedAt,
      deleted,
    })),
    todos: todos.map((todo) => ({
      uid: todo.uid,
      date: todo.date,
      title: todo.title,
      statusUid: statuses.find((status) => status.id === todo.statusId)?.uid ?? null,
      done: todo.done,
      sortOrder: todo.sortOrder,
      updatedAt: todo.updatedAt,
      deleted: todo.deleted,
    })),
    notes: Object.entries(notes).map(([date, note]) => ({
      date,
      content: note.content,
      updatedAt: note.updatedAt,
      deleted: note.deleted,
    })),
  }
}

export async function applySnapshot(snapshot: SyncSnapshot, replace = false): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    if (replace) {
      await db.execute('DELETE FROM todos')
      await db.execute('DELETE FROM daily_notes')
      await db.execute('DELETE FROM statuses')
    }
    for (const status of snapshot.statuses) {
      await db.execute(
        `INSERT INTO statuses (uid, name, color, sort_order, updated_at, deleted)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT(uid) DO UPDATE SET name = excluded.name, color = excluded.color,
           sort_order = excluded.sort_order, updated_at = excluded.updated_at,
           deleted = excluded.deleted`,
        [status.uid, status.name, status.color, status.sortOrder, status.updatedAt, status.deleted ? 1 : 0],
      )
    }
    const statusRows = await db.select<Array<{ id: number; uid: string }>>('SELECT id, uid FROM statuses')
    const statusMap = new Map(statusRows.map((row) => [row.uid, row.id]))

    for (const todo of snapshot.todos) {
      const statusId = todo.statusUid ? statusMap.get(todo.statusUid) ?? null : null
      await db.execute(
        `INSERT INTO todos (uid, date, title, status_id, done, sort_order, updated_at, deleted)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
         ON CONFLICT(uid) DO UPDATE SET date = excluded.date, title = excluded.title,
           status_id = excluded.status_id, done = excluded.done,
           sort_order = excluded.sort_order, updated_at = excluded.updated_at,
           deleted = excluded.deleted`,
        [todo.uid, todo.date, todo.title, statusId, todo.done ? 1 : 0, todo.sortOrder, todo.updatedAt, todo.deleted ? 1 : 0],
      )
    }

    for (const note of snapshot.notes) {
      await db.execute(
        `INSERT INTO daily_notes (date, content, updated_at, deleted) VALUES ($1, $2, $3, $4)
         ON CONFLICT(date) DO UPDATE SET content = excluded.content,
           updated_at = excluded.updated_at, deleted = excluded.deleted`,
        [note.date, note.content, note.updatedAt, note.deleted ? 1 : 0],
      )
    }
    return
  }

  let { statuses, todos, notes } = normalizeLocal()
  if (replace) {
    statuses = []
    todos = []
    notes = {}
  }

  const statusByUid = new Map(statuses.map((status) => [status.uid, status]))
  let nextStatusId = statuses.reduce((max, status) => Math.max(max, status.id), 0)
  for (const remote of snapshot.statuses) {
    const existing = statusByUid.get(remote.uid)
    if (existing) {
      existing.name = remote.name
      existing.color = remote.color
      existing.sortOrder = remote.sortOrder
      existing.updatedAt = remote.updatedAt
      existing.deleted = remote.deleted
    } else {
      nextStatusId += 1
      statuses.push({ id: nextStatusId, ...remote })
    }
  }

  const localStatusId = (uid: string | null): number | null =>
    uid ? statuses.find((status) => status.uid === uid)?.id ?? null : null

  const todoByUid = new Map(todos.map((todo) => [todo.uid, todo]))
  let nextTodoId = todos.reduce((max, todo) => Math.max(max, todo.id), 0)
  for (const remote of snapshot.todos) {
    const statusId = localStatusId(remote.statusUid)
    const existing = todoByUid.get(remote.uid)
    if (existing) {
      existing.date = remote.date
      existing.title = remote.title
      existing.statusId = statusId
      existing.done = remote.done
      existing.sortOrder = remote.sortOrder
      existing.updatedAt = remote.updatedAt
      existing.deleted = remote.deleted
    } else {
      nextTodoId += 1
      todos.push({
        id: nextTodoId,
        date: remote.date,
        title: remote.title,
        statusId,
        done: remote.done,
        sortOrder: remote.sortOrder,
        uid: remote.uid,
        updatedAt: remote.updatedAt,
        deleted: remote.deleted,
      })
    }
  }

  for (const remote of snapshot.notes) {
    notes[remote.date] = {
      content: remote.content,
      updatedAt: remote.updatedAt,
      deleted: remote.deleted,
    }
  }

  writeLocal(LS_KEYS.statuses, statuses)
  writeLocal(LS_KEYS.todos, todos)
  writeLocal(LS_KEYS.notes, notes)
}

export async function getSetting(key: string, fallback: string): Promise<string> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<Array<{ value: string }>>(
      'SELECT value FROM settings WHERE key = $1',
      [key],
    )
    return rows[0]?.value ?? fallback
  }

  ensureLocalSeed()
  const settings = readLocal<Record<string, string>>(LS_KEYS.settings, {})
  return settings[key] ?? fallback
}

export async function setSetting(key: string, value: string): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      'INSERT INTO settings (key, value) VALUES ($1, $2) ON CONFLICT(key) DO UPDATE SET value = excluded.value',
      [key, value],
    )
    return
  }

  ensureLocalSeed()
  const settings = readLocal<Record<string, string>>(LS_KEYS.settings, {})
  settings[key] = value
  writeLocal(LS_KEYS.settings, settings)
}

export async function deleteSetting(key: string): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('DELETE FROM settings WHERE key = $1', [key])
    return
  }

  ensureLocalSeed()
  const settings = readLocal<Record<string, string>>(LS_KEYS.settings, {})
  delete settings[key]
  writeLocal(LS_KEYS.settings, settings)
}
