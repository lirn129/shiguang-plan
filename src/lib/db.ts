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

function ensureLocalSeed(): void {
  if (!window.localStorage.getItem(LS_KEYS.statuses)) {
    writeLocal(
      LS_KEYS.statuses,
      DEFAULT_STATUSES.map((status, index) => ({ ...status, id: index + 1 })),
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
  // The event model was replaced by daily todos.
  window.localStorage.removeItem('shiguang.events.v1')
}

interface StatusRow {
  id: number
  name: string
  color: string
  sort_order: number
}

interface TodoRow {
  id: number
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
      'SELECT id, name, color, sort_order FROM statuses ORDER BY sort_order, id',
    )
    return rows.map((row) => ({
      id: row.id,
      name: row.name,
      color: row.color,
      sortOrder: row.sort_order,
    }))
  }

  ensureLocalSeed()
  return readLocal<Status[]>(LS_KEYS.statuses, []).sort(
    (a, b) => a.sortOrder - b.sortOrder || a.id - b.id,
  )
}

export async function saveStatus(input: StatusInput): Promise<number> {
  if (IS_TAURI) {
    const db = await getDatabase()
    if (input.id) {
      await db.execute(
        'UPDATE statuses SET name = $1, color = $2, sort_order = $3 WHERE id = $4',
        [input.name, input.color, input.sortOrder, input.id],
      )
      return input.id
    }
    const result = await db.execute(
      'INSERT INTO statuses (name, color, sort_order) VALUES ($1, $2, $3)',
      [input.name, input.color, input.sortOrder],
    )
    return Number(result.lastInsertId)
  }

  ensureLocalSeed()
  const statuses = readLocal<Status[]>(LS_KEYS.statuses, [])
  if (input.id) {
    const next = statuses.map((status) =>
      status.id === input.id
        ? { ...status, name: input.name, color: input.color, sortOrder: input.sortOrder }
        : status,
    )
    writeLocal(LS_KEYS.statuses, next)
    return input.id
  }

  const id = statuses.reduce((max, status) => Math.max(max, status.id), 0) + 1
  statuses.push({ id, name: input.name, color: input.color, sortOrder: input.sortOrder })
  writeLocal(LS_KEYS.statuses, statuses)
  return id
}

export async function deleteStatus(id: number): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('UPDATE todos SET status_id = NULL WHERE status_id = $1', [id])
    await db.execute('DELETE FROM statuses WHERE id = $1', [id])
    return
  }

  ensureLocalSeed()
  const statuses = readLocal<Status[]>(LS_KEYS.statuses, []).filter((status) => status.id !== id)
  const todos = readLocal<Todo[]>(LS_KEYS.todos, []).map((todo) =>
    todo.statusId === id ? { ...todo, statusId: null } : todo,
  )
  writeLocal(LS_KEYS.statuses, statuses)
  writeLocal(LS_KEYS.todos, todos)
}

export async function loadTodos(): Promise<Todo[]> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<TodoRow[]>(
      'SELECT id, date, title, status_id, done, sort_order FROM todos ORDER BY date, done, sort_order, id',
    )
    return rows.map(rowToTodo)
  }

  ensureLocalSeed()
  return readLocal<Todo[]>(LS_KEYS.todos, []).sort(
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
    const result = await db.execute(
      'INSERT INTO todos (date, title, status_id, done, sort_order) VALUES ($1, $2, $3, 0, $4)',
      [input.date, input.title, input.statusId, input.sortOrder],
    )
    return {
      id: Number(result.lastInsertId),
      date: input.date,
      title: input.title,
      statusId: input.statusId,
      done: false,
      sortOrder: input.sortOrder,
    }
  }

  ensureLocalSeed()
  const todos = readLocal<Todo[]>(LS_KEYS.todos, [])
  const todo: Todo = {
    id: todos.reduce((max, item) => Math.max(max, item.id), 0) + 1,
    date: input.date,
    title: input.title,
    statusId: input.statusId,
    done: false,
    sortOrder: input.sortOrder,
  }
  todos.push(todo)
  writeLocal(LS_KEYS.todos, todos)
  return todo
}

export async function setTodoDone(id: number, done: boolean): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      "UPDATE todos SET done = $1, updated_at = datetime('now') WHERE id = $2",
      [done ? 1 : 0, id],
    )
    return
  }

  ensureLocalSeed()
  const todos = readLocal<Todo[]>(LS_KEYS.todos, []).map((todo) =>
    todo.id === id ? { ...todo, done } : todo,
  )
  writeLocal(LS_KEYS.todos, todos)
}

export async function setTodoStatus(id: number, statusId: number | null): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      "UPDATE todos SET status_id = $1, updated_at = datetime('now') WHERE id = $2",
      [statusId, id],
    )
    return
  }

  ensureLocalSeed()
  const todos = readLocal<Todo[]>(LS_KEYS.todos, []).map((todo) =>
    todo.id === id ? { ...todo, statusId } : todo,
  )
  writeLocal(LS_KEYS.todos, todos)
}

export async function replaceAllData(
  statuses: Status[],
  todos: Todo[],
  notes: Record<string, string>,
): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('DELETE FROM todos')
    await db.execute('DELETE FROM daily_notes')
    await db.execute('DELETE FROM statuses')

    for (const status of statuses) {
      await db.execute(
        'INSERT INTO statuses (id, name, color, sort_order) VALUES ($1, $2, $3, $4)',
        [status.id, status.name, status.color, status.sortOrder],
      )
    }
    for (const todo of todos) {
      await db.execute(
        'INSERT INTO todos (id, date, title, status_id, done, sort_order) VALUES ($1, $2, $3, $4, $5, $6)',
        [todo.id, todo.date, todo.title, todo.statusId, todo.done ? 1 : 0, todo.sortOrder],
      )
    }
    for (const [date, content] of Object.entries(notes)) {
      await db.execute('INSERT INTO daily_notes (date, content) VALUES ($1, $2)', [
        date,
        content,
      ])
    }
    return
  }

  ensureLocalSeed()
  writeLocal(LS_KEYS.statuses, statuses)
  writeLocal(LS_KEYS.todos, todos)
  writeLocal(LS_KEYS.notes, notes)
}

export async function deleteTodo(id: number): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('DELETE FROM todos WHERE id = $1', [id])
    return
  }

  ensureLocalSeed()
  writeLocal(
    LS_KEYS.todos,
    readLocal<Todo[]>(LS_KEYS.todos, []).filter((todo) => todo.id !== id),
  )
}

export async function loadNotes(): Promise<Record<string, string>> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<Array<{ date: string; content: string }>>(
      'SELECT date, content FROM daily_notes ORDER BY date',
    )
    const notes: Record<string, string> = {}
    for (const row of rows) {
      if (row.content.trim()) notes[row.date] = row.content
    }
    return notes
  }

  ensureLocalSeed()
  return readLocal<Record<string, string>>(LS_KEYS.notes, {})
}

export async function saveNote(date: string, content: string): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    if (!content.trim()) {
      await db.execute('DELETE FROM daily_notes WHERE date = $1', [date])
      return
    }
    await db.execute(
      `INSERT INTO daily_notes (date, content) VALUES ($1, $2)
       ON CONFLICT(date) DO UPDATE SET content = excluded.content, updated_at = datetime('now')`,
      [date, content],
    )
    return
  }

  ensureLocalSeed()
  const notes = readLocal<Record<string, string>>(LS_KEYS.notes, {})
  if (!content.trim()) {
    delete notes[date]
  } else {
    notes[date] = content
  }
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
