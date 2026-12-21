import Database from '@tauri-apps/plugin-sql'
import type {
  Note,
  NoteCategory,
  NoteInput,
  Status,
  StatusInput,
  Todo,
  TodoInput,
} from '../types'

const IS_TAURI = typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window
const DB_URL = 'sqlite:plan.db'

const LS_KEYS = {
  statuses: 'shiguang.statuses.v1',
  todos: 'shiguang.todos.v1',
  notes: 'shiguang.notes.v2',
  noteCategories: 'shiguang.noteCategories.v1',
  attachments: 'shiguang.attachments.v1',
  settings: 'shiguang.settings.v1',
} as const

const LEGACY_NOTES_KEY = 'shiguang.notes.v1'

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

export interface SyncNoteCategory {
  uid: string
  name: string
  parentUid: string | null
  sortOrder: number
  updatedAt: string
  deleted: boolean
}

export interface SyncNote {
  uid: string
  categoryUid: string | null
  title: string
  content: string
  contentFormat: 'html' | 'markdown'
  tags: string[]
  pinned: boolean
  favorite: boolean
  createdAt: string
  updatedAt: string
  deleted: boolean
}

export interface SyncAttachment {
  uid: string
  mime: string
  size: number
  createdAt: string
  updatedAt: string
  deleted: boolean
}

export interface SyncSnapshot {
  statuses: SyncStatus[]
  todos: SyncTodo[]
  noteCategories: SyncNoteCategory[]
  notes: SyncNote[]
  attachments: SyncAttachment[]
}

export function emptySnapshot(): SyncSnapshot {
  return { statuses: [], todos: [], noteCategories: [], notes: [], attachments: [] }
}

type LocalStatus = Status & { uid: string; updatedAt: string; deleted: boolean }
type LocalTodo = Todo & { uid: string; updatedAt: string; deleted: boolean }
type LocalNoteCategory = NoteCategory & { uid: string; updatedAt: string; deleted: boolean }
type LocalNote = Note & { uid: string; deleted: boolean }
type LocalAttachment = SyncAttachment

function migrateLegacyLocalNotes(): LocalNote[] | null {
  const raw = window.localStorage.getItem(LEGACY_NOTES_KEY)
  if (raw === null) return null
  let parsed: Record<string, string | { content?: string; updatedAt?: string; deleted?: boolean }> = {}
  try {
    parsed = JSON.parse(raw) as typeof parsed
  } catch {
    parsed = {}
  }
  const migrated: LocalNote[] = []
  let nextId = 1
  for (const [date, value] of Object.entries(parsed)) {
    const content = typeof value === 'string' ? value : value?.content ?? ''
    const updatedAt = typeof value === 'string' ? '' : value?.updatedAt ?? ''
    const deleted = typeof value === 'string' ? false : Boolean(value?.deleted)
    if (!content.trim() && !deleted) continue
    const stamp = updatedAt || nowIso()
    migrated.push({
      id: nextId,
      uid: `legacy-${date}`,
      title: date,
      content,
      categoryId: null,
      tags: [],
      pinned: false,
      favorite: false,
      createdAt: stamp,
      updatedAt: stamp,
      deleted,
    })
    nextId += 1
  }
  writeLocal(LS_KEYS.notes, migrated)
  return migrated
}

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
    const migrated = migrateLegacyLocalNotes()
    if (!migrated) writeLocal(LS_KEYS.notes, [])
  }
  if (!window.localStorage.getItem(LS_KEYS.noteCategories)) {
    writeLocal(LS_KEYS.noteCategories, [])
  }
  if (!window.localStorage.getItem(LS_KEYS.attachments)) {
    writeLocal(LS_KEYS.attachments, [])
  }
  if (!window.localStorage.getItem(LS_KEYS.settings)) {
    writeLocal(LS_KEYS.settings, {})
  }
  window.localStorage.removeItem('shiguang.events.v1')
}

function normalizeLocal(): {
  statuses: LocalStatus[]
  todos: LocalTodo[]
  noteCategories: LocalNoteCategory[]
  notes: LocalNote[]
  attachments: LocalAttachment[]
} {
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

  const rawCategories = readLocal<Array<Partial<LocalNoteCategory> & { name: string }>>(
    LS_KEYS.noteCategories,
    [],
  )
  const noteCategories: LocalNoteCategory[] = rawCategories.map((item, index) => ({
    id: item.id ?? index + 1,
    name: item.name,
    parentId: item.parentId ?? null,
    sortOrder: item.sortOrder ?? index,
    uid: item.uid || newUid(),
    updatedAt: item.updatedAt || '',
    deleted: Boolean(item.deleted),
  }))

  const rawNotes = readLocal<Array<Partial<LocalNote>>>(
    LS_KEYS.notes,
    [],
  )
  const notes: LocalNote[] = (Array.isArray(rawNotes) ? rawNotes : []).map((item, index) => ({
    id: item.id ?? index + 1,
    title: item.title ?? '',
    content: item.content ?? '',
    categoryId: item.categoryId ?? null,
    tags: Array.isArray(item.tags) ? item.tags.filter((tag) => typeof tag === 'string') : [],
    pinned: Boolean(item.pinned),
    favorite: Boolean(item.favorite),
    createdAt: item.createdAt || item.updatedAt || '',
    updatedAt: item.updatedAt || '',
    uid: item.uid || newUid(),
    deleted: Boolean(item.deleted),
  }))

  const rawAttachments = readLocal<Array<Partial<LocalAttachment>>>(LS_KEYS.attachments, [])
  const attachments: LocalAttachment[] = (Array.isArray(rawAttachments) ? rawAttachments : [])
    .filter((item): item is Partial<LocalAttachment> & { uid: string } => typeof item.uid === 'string' && item.uid.length > 0)
    .map((item) => ({
      uid: item.uid,
      mime: item.mime ?? '',
      size: Number(item.size) || 0,
      createdAt: item.createdAt ?? '',
      updatedAt: item.updatedAt ?? '',
      deleted: Boolean(item.deleted),
    }))

  writeLocal(LS_KEYS.statuses, statuses)
  writeLocal(LS_KEYS.todos, todos)
  writeLocal(LS_KEYS.noteCategories, noteCategories)
  writeLocal(LS_KEYS.notes, notes)
  writeLocal(LS_KEYS.attachments, attachments)
  return { statuses, todos, noteCategories, notes, attachments }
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

interface NoteCategoryRow {
  id: number
  uid: string
  name: string
  parent_id: number | null
  sort_order: number
  updated_at: string
  deleted: number
}

interface NoteRow {
  id: number
  uid: string
  title: string
  content: string
  category_id: number | null
  tags: string
  pinned: number
  favorite: number
  created_at: string
  updated_at: string
  deleted: number
}

interface AttachmentRow {
  uid: string
  mime: string
  size: number
  created_at: string
  updated_at: string
  deleted: number
}

function rowToAttachment(row: AttachmentRow): SyncAttachment {
  return {
    uid: row.uid,
    mime: row.mime,
    size: row.size,
    createdAt: row.created_at || row.updated_at || '',
    updatedAt: row.updated_at || '',
    deleted: Boolean(row.deleted),
  }
}

function parseTags(raw: string): string[] {
  try {
    const value = JSON.parse(raw)
    return Array.isArray(value) ? value.filter((tag): tag is string => typeof tag === 'string') : []
  } catch {
    return []
  }
}

function rowToNote(row: NoteRow): Note {
  return {
    id: row.id,
    title: row.title,
    content: row.content,
    categoryId: row.category_id,
    tags: parseTags(row.tags),
    pinned: Boolean(row.pinned),
    favorite: Boolean(row.favorite),
    createdAt: row.created_at || row.updated_at || '',
    updatedAt: row.updated_at || '',
  }
}

function rowToCategory(row: NoteCategoryRow): NoteCategory {
  return {
    id: row.id,
    name: row.name,
    parentId: row.parent_id,
    sortOrder: row.sort_order,
  }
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

export async function loadNoteCategories(): Promise<NoteCategory[]> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<NoteCategoryRow[]>(
      'SELECT id, uid, name, parent_id, sort_order, updated_at, deleted FROM note_categories WHERE deleted = 0 ORDER BY sort_order, id',
    )
    return rows.map(rowToCategory)
  }

  const { noteCategories } = normalizeLocal()
  return noteCategories
    .filter((category) => !category.deleted)
    .map(({ id, name, parentId, sortOrder }) => ({ id, name, parentId, sortOrder }))
    .sort((a, b) => a.sortOrder - b.sortOrder || a.id - b.id)
}

export async function loadNotes(): Promise<Note[]> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<NoteRow[]>(
      `SELECT id, uid, title, content, category_id, tags, pinned, favorite, created_at, updated_at, deleted
       FROM notes WHERE deleted = 0`,
    )
    return rows.map(rowToNote)
  }

  const { notes } = normalizeLocal()
  return notes
    .filter((note) => !note.deleted)
    .map(({ id, title, content, categoryId, tags, pinned, favorite, createdAt, updatedAt }) => ({
      id,
      title,
      content,
      categoryId,
      tags,
      pinned,
      favorite,
      createdAt,
      updatedAt,
    }))
}

export async function addNote(input: NoteInput): Promise<Note> {
  const stamp = nowIso()
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      `INSERT INTO notes (uid, category_id, title, content, tags, pinned, favorite, created_at, updated_at, deleted)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 0)`,
      [
        newUid(),
        input.categoryId,
        input.title,
        input.content,
        JSON.stringify(input.tags),
        input.pinned ? 1 : 0,
        input.favorite ? 1 : 0,
        stamp,
        stamp,
      ],
    )
    const rows = await db.select<Array<{ id: number }>>('SELECT id FROM notes ORDER BY id DESC LIMIT 1')
    return {
      id: rows[0]?.id ?? 0,
      ...input,
      createdAt: stamp,
      updatedAt: stamp,
    }
  }

  const { notes } = normalizeLocal()
  const note: LocalNote = {
    id: notes.reduce((max, item) => Math.max(max, item.id), 0) + 1,
    ...input,
    uid: newUid(),
    createdAt: stamp,
    updatedAt: stamp,
    deleted: false,
  }
  notes.push(note)
  writeLocal(LS_KEYS.notes, notes)
  const { uid: _uid, deleted: _deleted, ...plain } = note
  void _uid
  void _deleted
  return plain
}

export async function saveNote(note: Note): Promise<void> {
  const stamp = note.updatedAt || nowIso()
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      `UPDATE notes SET title = $1, content = $2, category_id = $3, tags = $4,
         pinned = $5, favorite = $6, updated_at = $7 WHERE id = $8`,
      [
        note.title,
        note.content,
        note.categoryId,
        JSON.stringify(note.tags),
        note.pinned ? 1 : 0,
        note.favorite ? 1 : 0,
        stamp,
        note.id,
      ],
    )
    return
  }

  const { notes } = normalizeLocal()
  writeLocal(
    LS_KEYS.notes,
    notes.map((item) =>
      item.id === note.id
        ? {
            ...item,
            title: note.title,
            content: note.content,
            categoryId: note.categoryId,
            tags: note.tags,
            pinned: note.pinned,
            favorite: note.favorite,
            createdAt: note.createdAt || item.createdAt,
            updatedAt: stamp,
          }
        : item,
    ),
  )
}

export async function deleteNote(id: number): Promise<void> {
  const stamp = nowIso()
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('UPDATE notes SET deleted = 1, updated_at = $1 WHERE id = $2', [stamp, id])
    return
  }

  const { notes } = normalizeLocal()
  writeLocal(
    LS_KEYS.notes,
    notes.map((note) =>
      note.id === id ? { ...note, deleted: true, updatedAt: stamp } : note,
    ),
  )
}

export async function addNoteCategory(input: {
  name: string
  parentId: number | null
  sortOrder: number
  updatedAt?: string
}): Promise<NoteCategory> {
  const stamp = input.updatedAt || nowIso()
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      `INSERT INTO note_categories (uid, name, parent_id, sort_order, updated_at, deleted)
       VALUES ($1, $2, $3, $4, $5, 0)`,
      [newUid(), input.name, input.parentId, input.sortOrder, stamp],
    )
    const rows = await db.select<Array<{ id: number }>>(
      'SELECT id FROM note_categories ORDER BY id DESC LIMIT 1',
    )
    return {
      id: rows[0]?.id ?? 0,
      name: input.name,
      parentId: input.parentId,
      sortOrder: input.sortOrder,
    }
  }

  const { noteCategories } = normalizeLocal()
  const category: LocalNoteCategory = {
    id: noteCategories.reduce((max, item) => Math.max(max, item.id), 0) + 1,
    name: input.name,
    parentId: input.parentId,
    sortOrder: input.sortOrder,
    uid: newUid(),
    updatedAt: stamp,
    deleted: false,
  }
  noteCategories.push(category)
  writeLocal(LS_KEYS.noteCategories, noteCategories)
  return { id: category.id, name: category.name, parentId: category.parentId, sortOrder: category.sortOrder }
}

export async function saveNoteCategory(category: NoteCategory, updatedAt?: string): Promise<void> {
  const stamp = updatedAt || nowIso()
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      'UPDATE note_categories SET name = $1, parent_id = $2, sort_order = $3, updated_at = $4 WHERE id = $5',
      [category.name, category.parentId, category.sortOrder, stamp, category.id],
    )
    return
  }

  const { noteCategories } = normalizeLocal()
  writeLocal(
    LS_KEYS.noteCategories,
    noteCategories.map((item) =>
      item.id === category.id
        ? {
            ...item,
            name: category.name,
            parentId: category.parentId,
            sortOrder: category.sortOrder,
            updatedAt: stamp,
          }
        : item,
    ),
  )
}

export async function deleteNoteCategories(ids: number[]): Promise<void> {
  if (!ids.length) return
  const stamp = nowIso()
  if (IS_TAURI) {
    const db = await getDatabase()
    for (const id of ids) {
      await db.execute('UPDATE notes SET category_id = NULL, updated_at = $1 WHERE category_id = $2', [
        stamp,
        id,
      ])
      await db.execute('UPDATE note_categories SET deleted = 1, updated_at = $1 WHERE id = $2', [
        stamp,
        id,
      ])
    }
    return
  }

  const { notes, noteCategories } = normalizeLocal()
  const idSet = new Set(ids)
  writeLocal(
    LS_KEYS.notes,
    notes.map((note) =>
      note.categoryId !== null && idSet.has(note.categoryId)
        ? { ...note, categoryId: null, updatedAt: stamp }
        : note,
    ),
  )
  writeLocal(
    LS_KEYS.noteCategories,
    noteCategories.map((category) =>
      idSet.has(category.id) ? { ...category, deleted: true, updatedAt: stamp } : category,
    ),
  )
}

export async function addAttachment(input: {
  uid: string
  mime: string
  size: number
  createdAt?: string
  updatedAt?: string
  deleted?: boolean
}): Promise<void> {
  const stamp = input.updatedAt || nowIso()
  const createdAt = input.createdAt || stamp
  const deleted = input.deleted ? 1 : 0
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute(
      `INSERT INTO attachments (uid, mime, size, created_at, updated_at, deleted)
       VALUES ($1, $2, $3, $4, $5, $6)
       ON CONFLICT(uid) DO UPDATE SET mime = excluded.mime, size = excluded.size,
         created_at = excluded.created_at, updated_at = excluded.updated_at,
         deleted = excluded.deleted`,
      [input.uid, input.mime, input.size, createdAt, stamp, deleted],
    )
    return
  }
  const { attachments } = normalizeLocal()
  const next: LocalAttachment = {
    uid: input.uid,
    mime: input.mime,
    size: input.size,
    createdAt,
    updatedAt: stamp,
    deleted: Boolean(input.deleted),
  }
  const existingIndex = attachments.findIndex((item) => item.uid === input.uid)
  if (existingIndex >= 0) attachments[existingIndex] = next
  else attachments.push(next)
  writeLocal(LS_KEYS.attachments, attachments)
}

export async function loadAttachments(): Promise<SyncAttachment[]> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<AttachmentRow[]>(
      'SELECT uid, mime, size, created_at, updated_at, deleted FROM attachments WHERE deleted = 0 ORDER BY updated_at DESC, uid',
    )
    return rows.map(rowToAttachment)
  }
  return normalizeLocal().attachments.filter((item) => !item.deleted)
}

export async function removeAttachmentMeta(uid: string): Promise<void> {
  await addAttachment({ uid, mime: '', size: 0, updatedAt: nowIso(), deleted: true })
}

export async function replaceAllData(
  statuses: Status[],
  todos: Todo[],
  noteCategories: NoteCategory[],
  notes: Note[],
  attachments: SyncAttachment[] = [],
): Promise<void> {
  const stamp = nowIso()
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('DELETE FROM notes')
    await db.execute('DELETE FROM note_categories')
    await db.execute('DELETE FROM todos')
    await db.execute('DELETE FROM statuses')
    await db.execute('UPDATE attachments SET deleted = 1, updated_at = ?', [stamp])

    for (const status of statuses) {
      await db.execute(
        'INSERT INTO statuses (id, uid, name, color, sort_order, updated_at, deleted) VALUES ($1, $2, $3, $4, $5, $6, 0)',
        [status.id, newUid(), status.name, status.color, status.sortOrder, stamp],
      )
    }
    for (const todo of todos) {
      await db.execute(
        'INSERT INTO todos (uid, date, title, status_id, done, sort_order, updated_at, deleted) VALUES ($1, $2, $3, $4, $5, $6, $7, 0)',
        [newUid(), todo.date, todo.title, todo.statusId, todo.done ? 1 : 0, todo.sortOrder, stamp],
      )
    }

    const categoryMap = new Map<number, number>()
    for (const category of noteCategories) {
      await db.execute(
        'INSERT INTO note_categories (uid, name, parent_id, sort_order, updated_at, deleted) VALUES ($1, $2, NULL, $3, $4, 0)',
        [newUid(), category.name, category.sortOrder, stamp],
      )
      const rows = await db.select<Array<{ id: number }>>(
        'SELECT id FROM note_categories ORDER BY id DESC LIMIT 1',
      )
      if (rows[0]) categoryMap.set(category.id, rows[0].id)
    }
    for (const category of noteCategories) {
      const localId = categoryMap.get(category.id)
      if (!localId) continue
      const parentId = category.parentId !== null ? categoryMap.get(category.parentId) ?? null : null
      await db.execute('UPDATE note_categories SET parent_id = $1 WHERE id = $2', [parentId, localId])
    }
    for (const note of notes) {
      const categoryId = note.categoryId !== null ? categoryMap.get(note.categoryId) ?? null : null
      await db.execute(
        `INSERT INTO notes (uid, category_id, title, content, tags, pinned, favorite, created_at, updated_at, deleted)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 0)`,
        [
          newUid(),
          categoryId,
          note.title,
          note.content,
          JSON.stringify(note.tags),
          note.pinned ? 1 : 0,
          note.favorite ? 1 : 0,
          note.createdAt || stamp,
          stamp,
        ],
      )
    }
    for (const attachment of attachments) {
      await db.execute(
        `INSERT INTO attachments (uid, mime, size, created_at, updated_at, deleted)
         VALUES ($1, $2, $3, $4, $5, 0)
         ON CONFLICT(uid) DO UPDATE SET mime = excluded.mime, size = excluded.size,
           created_at = excluded.created_at, updated_at = excluded.updated_at, deleted = 0`,
        [attachment.uid, attachment.mime, attachment.size, attachment.createdAt || stamp, stamp],
      )
    }
    return
  }

  const { noteCategories: oldCategories, notes: oldNotes, attachments: oldAttachments } = normalizeLocal()
  void oldCategories
  void oldNotes

  const categoryMap = new Map<number, number>()
  const nextCategories: LocalNoteCategory[] = []
  let nextCategoryId = 0
  for (const category of noteCategories) {
    nextCategoryId += 1
    categoryMap.set(category.id, nextCategoryId)
    nextCategories.push({
      id: nextCategoryId,
      name: category.name,
      parentId: null,
      sortOrder: category.sortOrder,
      uid: newUid(),
      updatedAt: stamp,
      deleted: false,
    })
  }
  for (const category of noteCategories) {
    const localId = categoryMap.get(category.id)
    const local = nextCategories.find((item) => item.id === localId)
    if (local) {
      local.parentId = category.parentId !== null ? categoryMap.get(category.parentId) ?? null : null
    }
  }

  const nextNotes: LocalNote[] = notes.map((note, index) => ({
    id: index + 1,
    title: note.title,
    content: note.content,
    categoryId: note.categoryId !== null ? categoryMap.get(note.categoryId) ?? null : null,
    tags: note.tags,
    pinned: note.pinned,
    favorite: note.favorite,
    createdAt: note.createdAt || stamp,
    updatedAt: stamp,
    uid: newUid(),
    deleted: false,
  }))

  writeLocal(
    LS_KEYS.statuses,
    statuses.map((status) => ({ ...status, uid: newUid(), updatedAt: stamp, deleted: false })),
  )
  writeLocal(
    LS_KEYS.todos,
    todos.map((todo) => ({ ...todo, uid: newUid(), updatedAt: stamp, deleted: false })),
  )
  const nextAttachments: LocalAttachment[] = oldAttachments.map((item) => ({
    ...item,
    deleted: true,
    updatedAt: stamp,
  }))
  for (const attachment of attachments) {
    const next: LocalAttachment = {
      uid: attachment.uid,
      mime: attachment.mime,
      size: attachment.size,
      createdAt: attachment.createdAt || stamp,
      updatedAt: stamp,
      deleted: false,
    }
    const index = nextAttachments.findIndex((item) => item.uid === attachment.uid)
    if (index >= 0) nextAttachments[index] = next
    else nextAttachments.push(next)
  }

  writeLocal(LS_KEYS.noteCategories, nextCategories)
  writeLocal(LS_KEYS.notes, nextNotes)
  writeLocal(LS_KEYS.attachments, nextAttachments)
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
    const categoryRows = await db.select<
      Array<{
        id: number
        uid: string
        name: string
        parent_id: number | null
        sort_order: number
        updated_at: string
        deleted: number
      }>
    >('SELECT id, uid, name, parent_id, sort_order, updated_at, deleted FROM note_categories')
    const categoryUidById = new Map(categoryRows.map((row) => [row.id, row.uid]))
    const notes = await db.select<
      Array<{
        uid: string
        category_uid: string | null
        title: string
        content: string
        tags: string
        pinned: number
        favorite: number
        created_at: string
        updated_at: string
        deleted: number
      }>
    >(
      `SELECT n.uid, c.uid AS category_uid, n.title, n.content, n.tags, n.pinned, n.favorite,
              n.created_at, n.updated_at, n.deleted
       FROM notes n LEFT JOIN note_categories c ON c.id = n.category_id`,
    )
    const attachmentRows = await db.select<AttachmentRow[]>(
      'SELECT uid, mime, size, created_at, updated_at, deleted FROM attachments',
    )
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
      noteCategories: categoryRows.map((row) => ({
        uid: row.uid,
        name: row.name,
        parentUid: row.parent_id !== null ? categoryUidById.get(row.parent_id) ?? null : null,
        sortOrder: row.sort_order,
        updatedAt: row.updated_at,
        deleted: Boolean(row.deleted),
      })),
      notes: notes.map((row) => ({
        uid: row.uid,
        categoryUid: row.category_uid,
        title: row.title,
        content: row.content,
        contentFormat: 'html',
        tags: parseTags(row.tags),
        pinned: Boolean(row.pinned),
        favorite: Boolean(row.favorite),
        createdAt: row.created_at || row.updated_at || '',
        updatedAt: row.updated_at,
        deleted: Boolean(row.deleted),
      })),
      attachments: attachmentRows.map(rowToAttachment),
    }
  }

  const { statuses, todos, noteCategories, notes, attachments } = normalizeLocal()
  const categoryUidById = new Map(noteCategories.map((category) => [category.id, category.uid]))
  const statusUidById = new Map(statuses.map((status) => [status.id, status.uid]))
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
      statusUid: todo.statusId !== null ? statusUidById.get(todo.statusId) ?? null : null,
      done: todo.done,
      sortOrder: todo.sortOrder,
      updatedAt: todo.updatedAt,
      deleted: todo.deleted,
    })),
    noteCategories: noteCategories.map((category) => ({
      uid: category.uid,
      name: category.name,
      parentUid: category.parentId !== null ? categoryUidById.get(category.parentId) ?? null : null,
      sortOrder: category.sortOrder,
      updatedAt: category.updatedAt,
      deleted: category.deleted,
    })),
    notes: notes.map((note) => ({
      uid: note.uid,
      categoryUid: note.categoryId !== null ? categoryUidById.get(note.categoryId) ?? null : null,
      title: note.title,
      content: note.content,
      contentFormat: 'html',
      tags: note.tags,
      pinned: note.pinned,
      favorite: note.favorite,
      createdAt: note.createdAt,
      updatedAt: note.updatedAt,
      deleted: note.deleted,
    })),
    attachments,
  }
}

export async function applySnapshot(snapshot: SyncSnapshot, replace = false): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    if (replace) {
      await db.execute('DELETE FROM notes')
      await db.execute('DELETE FROM note_categories')
      await db.execute('DELETE FROM todos')
      await db.execute('DELETE FROM statuses')
      await db.execute('DELETE FROM attachments')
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

    for (const category of snapshot.noteCategories) {
      await db.execute(
        `INSERT INTO note_categories (uid, name, parent_id, sort_order, updated_at, deleted)
         VALUES ($1, $2, NULL, $3, $4, $5)
         ON CONFLICT(uid) DO UPDATE SET name = excluded.name, sort_order = excluded.sort_order,
           updated_at = excluded.updated_at, deleted = excluded.deleted`,
        [category.uid, category.name, category.sortOrder, category.updatedAt, category.deleted ? 1 : 0],
      )
    }
    const categoryRows = await db.select<Array<{ id: number; uid: string }>>(
      'SELECT id, uid FROM note_categories',
    )
    const categoryMap = new Map(categoryRows.map((row) => [row.uid, row.id]))
    for (const category of snapshot.noteCategories) {
      const parentId = category.parentUid ? categoryMap.get(category.parentUid) ?? null : null
      await db.execute('UPDATE note_categories SET parent_id = $1 WHERE uid = $2', [
        parentId,
        category.uid,
      ])
    }

    for (const note of snapshot.notes) {
      const categoryId = note.categoryUid ? categoryMap.get(note.categoryUid) ?? null : null
      await db.execute(
        `INSERT INTO notes (uid, category_id, title, content, tags, pinned, favorite, created_at, updated_at, deleted)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10)
         ON CONFLICT(uid) DO UPDATE SET category_id = excluded.category_id, title = excluded.title,
           content = excluded.content, tags = excluded.tags, pinned = excluded.pinned,
           favorite = excluded.favorite, created_at = excluded.created_at,
           updated_at = excluded.updated_at, deleted = excluded.deleted`,
        [
          note.uid,
          categoryId,
          note.title,
          note.content,
          JSON.stringify(note.tags),
          note.pinned ? 1 : 0,
          note.favorite ? 1 : 0,
          note.createdAt || note.updatedAt || '',
          note.updatedAt,
          note.deleted ? 1 : 0,
        ],
      )
    }
    for (const attachment of snapshot.attachments) {
      await db.execute(
        `INSERT INTO attachments (uid, mime, size, created_at, updated_at, deleted)
         VALUES ($1, $2, $3, $4, $5, $6)
         ON CONFLICT(uid) DO UPDATE SET mime = excluded.mime, size = excluded.size,
           created_at = excluded.created_at, updated_at = excluded.updated_at,
           deleted = excluded.deleted`,
        [
          attachment.uid,
          attachment.mime,
          attachment.size,
          attachment.createdAt || attachment.updatedAt || '',
          attachment.updatedAt,
          attachment.deleted ? 1 : 0,
        ],
      )
    }
    return
  }

  let { statuses, todos, noteCategories, notes, attachments } = normalizeLocal()
  if (replace) {
    statuses = []
    todos = []
    noteCategories = []
    notes = []
    attachments = []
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
      const created = { id: nextStatusId, ...remote }
      statuses.push(created)
      statusByUid.set(remote.uid, created)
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
      const created = {
        id: nextTodoId,
        date: remote.date,
        title: remote.title,
        statusId,
        done: remote.done,
        sortOrder: remote.sortOrder,
        uid: remote.uid,
        updatedAt: remote.updatedAt,
        deleted: remote.deleted,
      }
      todos.push(created)
      todoByUid.set(remote.uid, created)
    }
  }

  const categoryByUid = new Map(noteCategories.map((category) => [category.uid, category]))
  let nextCategoryId = noteCategories.reduce((max, category) => Math.max(max, category.id), 0)
  for (const remote of snapshot.noteCategories) {
    const existing = categoryByUid.get(remote.uid)
    if (existing) {
      existing.name = remote.name
      existing.sortOrder = remote.sortOrder
      existing.updatedAt = remote.updatedAt
      existing.deleted = remote.deleted
    } else {
      nextCategoryId += 1
      const created: LocalNoteCategory = {
        id: nextCategoryId,
        name: remote.name,
        parentId: null,
        sortOrder: remote.sortOrder,
        uid: remote.uid,
        updatedAt: remote.updatedAt,
        deleted: remote.deleted,
      }
      noteCategories.push(created)
      categoryByUid.set(remote.uid, created)
    }
  }
  for (const remote of snapshot.noteCategories) {
    const local = categoryByUid.get(remote.uid)
    if (local) {
      local.parentId = remote.parentUid ? categoryByUid.get(remote.parentUid)?.id ?? null : null
    }
  }

  const noteByUid = new Map(notes.map((note) => [note.uid, note]))
  let nextNoteId = notes.reduce((max, note) => Math.max(max, note.id), 0)
  for (const remote of snapshot.notes) {
    const categoryId = remote.categoryUid ? categoryByUid.get(remote.categoryUid)?.id ?? null : null
    const existing = noteByUid.get(remote.uid)
    if (existing) {
      existing.title = remote.title
      existing.content = remote.content
      existing.categoryId = categoryId
      existing.tags = remote.tags
      existing.pinned = remote.pinned
      existing.favorite = remote.favorite
      existing.createdAt = remote.createdAt
      existing.updatedAt = remote.updatedAt
      existing.deleted = remote.deleted
    } else {
      nextNoteId += 1
      const created: LocalNote = {
        id: nextNoteId,
        title: remote.title,
        content: remote.content,
        categoryId,
        tags: remote.tags,
        pinned: remote.pinned,
        favorite: remote.favorite,
        createdAt: remote.createdAt,
        updatedAt: remote.updatedAt,
        uid: remote.uid,
        deleted: remote.deleted,
      }
      notes.push(created)
      noteByUid.set(remote.uid, created)
    }
  }

  const attachmentMap = new Map(attachments.map((item) => [item.uid, item]))
  for (const remote of snapshot.attachments) {
    const existing = attachmentMap.get(remote.uid)
    if (!existing || remote.updatedAt >= existing.updatedAt) {
      attachmentMap.set(remote.uid, { ...remote })
    }
  }
  attachments = [...attachmentMap.values()]

  writeLocal(LS_KEYS.statuses, statuses)
  writeLocal(LS_KEYS.todos, todos)
  writeLocal(LS_KEYS.noteCategories, noteCategories)
  writeLocal(LS_KEYS.notes, notes)
  writeLocal(LS_KEYS.attachments, attachments)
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
