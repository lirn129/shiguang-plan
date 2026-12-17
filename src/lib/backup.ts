import type { Note, NoteCategory, Status, Todo } from '../types'

export interface BackupData {
  format: 'shiguang-plan'
  version: 2
  app: string
  exportedAt: string
  statuses: Status[]
  todos: Todo[]
  noteCategories: NoteCategory[]
  notes: Note[]
}

const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value)
}

function requireRecord(value: unknown, message: string): Record<string, unknown> {
  if (!isRecord(value)) throw new Error(message)
  return value
}

function isValidDateKey(value: string): boolean {
  if (!DATE_PATTERN.test(value)) return false
  const [year, month, day] = value.split('-').map(Number)
  const date = new Date(year, month - 1, day)
  return (
    date.getFullYear() === year &&
    date.getMonth() === month - 1 &&
    date.getDate() === day
  )
}

function parseStatuses(value: unknown): Status[] {
  if (!Array.isArray(value)) throw new Error('备份数据缺少待办或状态')
  const statusIds = new Set<number>()
  return value.map((raw, index) => {
    const item = requireRecord(raw, '状态数据格式不正确')
    const id = Number(item.id)
    if (!Number.isInteger(id) || id <= 0) throw new Error('状态 ID 无效')
    if (statusIds.has(id)) throw new Error('状态 ID 重复')
    const name = typeof item.name === 'string' ? item.name.trim() : ''
    const color = typeof item.color === 'string' ? item.color : ''
    if (!name || !color) throw new Error('状态名称或颜色无效')
    statusIds.add(id)
    return {
      id,
      name,
      color,
      sortOrder: Number.isFinite(Number(item.sortOrder)) ? Number(item.sortOrder) : index,
    }
  })
}

function parseTodos(value: unknown, statuses: Status[]): Todo[] {
  if (!Array.isArray(value)) throw new Error('备份数据缺少待办或状态')
  const statusIds = new Set(statuses.map((status) => status.id))
  const todoIds = new Set<number>()
  return value.map((raw, index) => {
    const item = requireRecord(raw, '待办数据格式不正确')
    const id = Number(item.id)
    if (!Number.isInteger(id) || id <= 0) throw new Error('待办 ID 无效')
    if (todoIds.has(id)) throw new Error('待办 ID 重复')
    const date = typeof item.date === 'string' ? item.date : ''
    const title = typeof item.title === 'string' ? item.title.trim() : ''
    if (!isValidDateKey(date) || !title) throw new Error('待办日期或标题无效')
    const rawStatusId =
      item.statusId === null || item.statusId === undefined ? null : Number(item.statusId)
    const statusId =
      rawStatusId !== null && statusIds.has(rawStatusId) ? rawStatusId : null
    todoIds.add(id)
    return {
      id,
      date,
      title,
      statusId,
      done: Boolean(item.done),
      sortOrder: Number.isFinite(Number(item.sortOrder)) ? Number(item.sortOrder) : index,
    }
  })
}

function parseNoteCategories(value: unknown): NoteCategory[] {
  if (!Array.isArray(value)) throw new Error('备份缺少记事分类数据')
  const rawItems = value.map((raw) => requireRecord(raw, '记事分类数据格式不正确'))
  const ids = new Set<number>()
  for (const item of rawItems) {
    const id = Number(item.id)
    if (!Number.isInteger(id) || id <= 0) throw new Error('记事分类 ID 无效')
    if (ids.has(id)) throw new Error('记事分类 ID 重复')
    const name = typeof item.name === 'string' ? item.name.trim() : ''
    if (!name) throw new Error('记事分类名称无效')
    ids.add(id)
  }
  const categories: NoteCategory[] = rawItems.map((item, index) => {
    const id = Number(item.id)
    const rawParent = item.parentId === null || item.parentId === undefined ? null : Number(item.parentId)
    const parentId = rawParent !== null && rawParent !== id && ids.has(rawParent) ? rawParent : null
    return {
      id,
      name: (item.name as string).trim(),
      parentId,
      sortOrder: Number.isFinite(Number(item.sortOrder)) ? Number(item.sortOrder) : index,
    }
  })
  // 防止父级形成环
  const byId = new Map(categories.map((category) => [category.id, category]))
  for (const category of categories) {
    const seen = new Set<number>([category.id])
    let current = category.parentId
    while (current !== null) {
      if (seen.has(current)) {
        category.parentId = null
        break
      }
      seen.add(current)
      current = byId.get(current)?.parentId ?? null
    }
  }
  return categories
}

function parseNotes(value: unknown, categories: NoteCategory[], fallbackStamp: string): Note[] {
  if (!Array.isArray(value)) throw new Error('备份缺少记事数据')
  const categoryIds = new Set(categories.map((category) => category.id))
  const noteIds = new Set<number>()
  const notes: Note[] = []
  value.forEach((raw, index) => {
    const item = requireRecord(raw, '记事数据格式不正确')
    const id = Number(item.id)
    if (!Number.isInteger(id) || id <= 0) throw new Error('记事 ID 无效')
    if (noteIds.has(id)) throw new Error('记事 ID 重复')
    const title = typeof item.title === 'string' ? item.title : ''
    const content = typeof item.content === 'string' ? item.content : ''
    if (!title.trim() && !content.trim()) {
      noteIds.add(id)
      return
    }
    const rawCategory =
      item.categoryId === null || item.categoryId === undefined ? null : Number(item.categoryId)
    const categoryId = rawCategory !== null && categoryIds.has(rawCategory) ? rawCategory : null
    const tags = Array.isArray(item.tags)
      ? Array.from(
          new Set(
            item.tags
              .filter((tag): tag is string => typeof tag === 'string')
              .map((tag) => tag.trim())
              .filter(Boolean),
          ),
        )
      : []
    const updatedAt =
      typeof item.updatedAt === 'string' && item.updatedAt ? item.updatedAt : fallbackStamp
    const createdAt =
      typeof item.createdAt === 'string' && item.createdAt ? item.createdAt : updatedAt
    noteIds.add(id)
    notes.push({
      id,
      title,
      content,
      categoryId,
      tags,
      pinned: Boolean(item.pinned),
      favorite: Boolean(item.favorite),
      createdAt,
      updatedAt,
    })
    void index
  })
  return notes
}

export function makeBackup(
  statuses: Status[],
  todos: Todo[],
  noteCategories: NoteCategory[],
  notes: Note[],
): BackupData {
  return {
    format: 'shiguang-plan',
    version: 2,
    app: '时光计划',
    exportedAt: new Date().toISOString(),
    statuses: statuses.map((status) => ({ ...status })),
    todos: todos.map((todo) => ({ ...todo })),
    noteCategories: noteCategories.map((category) => ({ ...category })),
    notes: notes.map((note) => ({ ...note, tags: [...note.tags] })),
  }
}

export function parseBackup(text: string): BackupData {
  let raw: unknown
  try {
    raw = JSON.parse(text)
  } catch {
    throw new Error('不是有效的 JSON 文件')
  }

  const root = requireRecord(raw, '文件内容格式不正确')
  if (root.format !== 'shiguang-plan' || (root.version !== 1 && root.version !== 2)) {
    throw new Error('不是「时光计划」的备份文件，或版本不兼容')
  }
  const statuses = parseStatuses(root.statuses)
  const todos = parseTodos(root.todos, statuses)
  const exportedAt = typeof root.exportedAt === 'string' ? root.exportedAt : new Date().toISOString()

  if (root.version === 2) {
    if (!Array.isArray(root.noteCategories)) throw new Error('备份缺少记事分类数据')
    if (!Array.isArray(root.notes)) throw new Error('备份缺少记事数据')
    const noteCategories = parseNoteCategories(root.noteCategories)
    const notes = parseNotes(root.notes, noteCategories, exportedAt)
    return {
      format: 'shiguang-plan',
      version: 2,
      app: '时光计划',
      exportedAt,
      statuses,
      todos,
      noteCategories,
      notes,
    }
  }

  if (!isRecord(root.notes)) throw new Error('备份数据缺少记事')
  const legacyNotes = root.notes
  const notes: Note[] = []
  let nextId = 0
  for (const [date, content] of Object.entries(legacyNotes)) {
    if (!isValidDateKey(date)) continue
    if (typeof content !== 'string' || !content.trim()) continue
    nextId += 1
    notes.push({
      id: nextId,
      title: date,
      content,
      categoryId: null,
      tags: [],
      pinned: false,
      favorite: false,
      createdAt: exportedAt,
      updatedAt: exportedAt,
    })
  }
  return {
    format: 'shiguang-plan',
    version: 2,
    app: '时光计划',
    exportedAt,
    statuses,
    todos,
    noteCategories: [],
    notes,
  }
}
