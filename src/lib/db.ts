import Database from '@tauri-apps/plugin-sql'
import type { EventDraft, PlanEvent, Status, StatusInput } from '../types'

const IS_TAURI = typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window
const DB_URL = 'sqlite:plan.db'

const LS_KEYS = {
  statuses: 'shiguang.statuses.v1',
  events: 'shiguang.events.v1',
  settings: 'shiguang.settings.v1',
  notes: 'shiguang.notes.v1',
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
  if (!window.localStorage.getItem(LS_KEYS.events)) {
    writeLocal(LS_KEYS.events, [])
  }
  if (!window.localStorage.getItem(LS_KEYS.settings)) {
    writeLocal(LS_KEYS.settings, {})
  }
  if (!window.localStorage.getItem(LS_KEYS.notes)) {
    writeLocal(LS_KEYS.notes, {})
  }
}

interface StatusRow {
  id: number
  name: string
  color: string
  sort_order: number
}

interface EventRow {
  id: number
  title: string
  date: string
  end_date: string | null
  status_id: number | null
  color: string | null
  note: string | null
  is_anniversary: number
  repeat_yearly: number
}

function rowToEvent(row: EventRow): PlanEvent {
  return {
    id: row.id,
    title: row.title,
    date: row.date,
    endDate: row.end_date,
    statusId: row.status_id,
    color: row.color,
    note: row.note ?? '',
    isAnniversary: Boolean(row.is_anniversary),
    repeatYearly: Boolean(row.repeat_yearly),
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
    await db.execute('UPDATE events SET status_id = NULL WHERE status_id = $1', [id])
    await db.execute('DELETE FROM statuses WHERE id = $1', [id])
    return
  }

  ensureLocalSeed()
  const statuses = readLocal<Status[]>(LS_KEYS.statuses, []).filter((status) => status.id !== id)
  const events = readLocal<PlanEvent[]>(LS_KEYS.events, []).map((event) =>
    event.statusId === id ? { ...event, statusId: null } : event,
  )
  writeLocal(LS_KEYS.statuses, statuses)
  writeLocal(LS_KEYS.events, events)
}

export async function loadEvents(): Promise<PlanEvent[]> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const rows = await db.select<EventRow[]>(
      'SELECT id, title, date, end_date, status_id, color, note, is_anniversary, repeat_yearly FROM events ORDER BY date, id',
    )
    return rows.map(rowToEvent)
  }

  ensureLocalSeed()
  return readLocal<PlanEvent[]>(LS_KEYS.events, []).sort(
    (a, b) => a.date.localeCompare(b.date) || a.id - b.id,
  )
}

export async function saveEvent(draft: EventDraft): Promise<number> {
  if (IS_TAURI) {
    const db = await getDatabase()
    const params = [
      draft.title,
      draft.date,
      draft.endDate || null,
      draft.statusId,
      draft.color,
      draft.note,
      draft.isAnniversary ? 1 : 0,
      draft.repeatYearly ? 1 : 0,
    ]

    if (draft.id) {
      await db.execute(
        `UPDATE events
         SET title = $1, date = $2, end_date = $3, status_id = $4, color = $5,
             note = $6, is_anniversary = $7, repeat_yearly = $8, updated_at = datetime('now')
         WHERE id = $9`,
        [...params, draft.id],
      )
      return draft.id
    }

    const result = await db.execute(
      `INSERT INTO events
         (title, date, end_date, status_id, color, note, is_anniversary, repeat_yearly)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8)`,
      params,
    )
    return Number(result.lastInsertId)
  }

  ensureLocalSeed()
  const events = readLocal<PlanEvent[]>(LS_KEYS.events, [])
  if (draft.id) {
    const next = events.map((event) =>
      event.id === draft.id ? { ...event, ...draft, id: event.id } : event,
    )
    writeLocal(LS_KEYS.events, next)
    return draft.id
  }

  const id = events.reduce((max, event) => Math.max(max, event.id), 0) + 1
  events.push({ ...draft, id })
  writeLocal(LS_KEYS.events, events)
  return id
}

export async function deleteEvent(id: number): Promise<void> {
  if (IS_TAURI) {
    const db = await getDatabase()
    await db.execute('DELETE FROM events WHERE id = $1', [id])
    return
  }

  ensureLocalSeed()
  writeLocal(
    LS_KEYS.events,
    readLocal<PlanEvent[]>(LS_KEYS.events, []).filter((event) => event.id !== id),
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
