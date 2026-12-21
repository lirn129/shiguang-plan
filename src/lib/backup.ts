import type { Note, NoteCategory, Status, Todo } from '../types'
import type { SyncAttachment } from './db'
import { readAttachmentBase64 } from './attachments'
import { markdownToNoteHtml, sanitizeNoteHtml } from './noteHtml'

export interface BackupAttachment {
  id: string
  mime: string
  size: number
  createdAt: string
  updatedAt: string
  data: string
}

export interface BackupData {
  format: 'shiguang-plan'
  version: 3
  app: string
  exportedAt: string
  statuses: Status[]
  todos: Todo[]
  noteCategories: NoteCategory[]
  notes: Note[]
  attachments: BackupAttachment[]
}

const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/
const ATTACHMENT_ID_PATTERN = /^[a-zA-Z0-9_-]{1,80}\.(png|jpe?g|gif|webp|bmp)$/i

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
  return value.map((raw) => {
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
      sortOrder: Number.isFinite(Number(item.sortOrder)) ? Number(item.sortOrder) : 0,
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

function parseNotes(
  value: unknown,
  categories: NoteCategory[],
  fallbackStamp: string,
  legacyMarkdown: boolean,
): Note[] {
  if (!Array.isArray(value)) throw new Error('备份缺少记事数据')
  const categoryIds = new Set(categories.map((category) => category.id))
  const noteIds = new Set<number>()
  const notes: Note[] = []
  value.forEach((raw) => {
    const item = requireRecord(raw, '记事数据格式不正确')
    const id = Number(item.id)
    if (!Number.isInteger(id) || id <= 0) throw new Error('记事 ID 无效')
    if (noteIds.has(id)) throw new Error('记事 ID 重复')
    noteIds.add(id)
    const title = typeof item.title === 'string' ? item.title : ''
    const rawContent = typeof item.content === 'string' ? item.content : ''
    const content = legacyMarkdown
      ? rawContent.trim()
        ? markdownToNoteHtml(rawContent)
        : ''
      : sanitizeNoteHtml(rawContent)
    if (!title.trim() && !content.trim()) return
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
  })
  return notes
}

function parseAttachments(value: unknown, fallbackStamp: string): BackupAttachment[] {
  if (!Array.isArray(value)) throw new Error('备份缺少附件数据')
  const seen = new Set<string>()
  const attachments: BackupAttachment[] = []
  for (const raw of value) {
    const item = requireRecord(raw, '附件数据格式不正确')
    const id = typeof item.id === 'string' ? item.id : ''
    if (!ATTACHMENT_ID_PATTERN.test(id)) throw new Error('附件 ID 无效')
    if (seen.has(id)) throw new Error('附件 ID 重复')
    seen.add(id)
    const data = typeof item.data === 'string' ? item.data : ''
    if (!data || !/^[A-Za-z0-9+/=\s]+$/.test(data)) throw new Error('附件内容无效')
    const mime = typeof item.mime === 'string' ? item.mime : ''
    const size = Number.isFinite(Number(item.size)) ? Number(item.size) : 0
    const updatedAt =
      typeof item.updatedAt === 'string' && item.updatedAt ? item.updatedAt : fallbackStamp
    const createdAt =
      typeof item.createdAt === 'string' && item.createdAt ? item.createdAt : updatedAt
    attachments.push({ id, mime, size, createdAt, updatedAt, data })
  }
  return attachments
}

export async function makeBackup(
  statuses: Status[],
  todos: Todo[],
  noteCategories: NoteCategory[],
  notes: Note[],
  attachments: SyncAttachment[],
): Promise<BackupData> {
  const exportedAt = new Date().toISOString()
  const referenced = new Set<string>()
  for (const note of notes) {
    const matches = note.content.matchAll(/data-attachment-id="([^"]+)"/g)
    for (const match of matches) referenced.add(match[1])
  }
  const backupAttachments: BackupAttachment[] = []
  for (const attachment of attachments) {
    if (attachment.deleted || !referenced.has(attachment.uid)) continue
    try {
      const data = await readAttachmentBase64(attachment.uid)
      backupAttachments.push({
        id: attachment.uid,
        mime: attachment.mime,
        size: attachment.size,
        createdAt: attachment.createdAt || exportedAt,
        updatedAt: attachment.updatedAt || exportedAt,
        data,
      })
    } catch {
      // 缺少本地文件时跳过该附件，正文中的引用仍然保留
    }
  }
  return {
    format: 'shiguang-plan',
    version: 3,
    app: '时光计划',
    exportedAt,
    statuses: statuses.map((status) => ({ ...status })),
    todos: todos.map((todo) => ({ ...todo })),
    noteCategories: noteCategories.map((category) => ({ ...category })),
    notes: notes.map((note) => ({ ...note, tags: [...note.tags] })),
    attachments: backupAttachments,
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
  const version = root.version
  if (root.format !== 'shiguang-plan' || (version !== 1 && version !== 2 && version !== 3)) {
    throw new Error('不是「时光计划」的备份文件，或版本不兼容')
  }
  const statuses = parseStatuses(root.statuses)
  const todos = parseTodos(root.todos, statuses)
  const exportedAt = typeof root.exportedAt === 'string' ? root.exportedAt : new Date().toISOString()

  if (version === 3) {
    if (!Array.isArray(root.noteCategories)) throw new Error('备份缺少记事分类数据')
    if (!Array.isArray(root.notes)) throw new Error('备份缺少记事数据')
    const noteCategories = parseNoteCategories(root.noteCategories)
    const notes = parseNotes(root.notes, noteCategories, exportedAt, false)
    const attachments = parseAttachments(root.attachments ?? [], exportedAt)
    return {
      format: 'shiguang-plan',
      version: 3,
      app: '时光计划',
      exportedAt,
      statuses,
      todos,
      noteCategories,
      notes,
      attachments,
    }
  }

  if (version === 2) {
    if (!Array.isArray(root.noteCategories)) throw new Error('备份缺少记事分类数据')
    if (!Array.isArray(root.notes)) throw new Error('备份缺少记事数据')
    const noteCategories = parseNoteCategories(root.noteCategories)
    const notes = parseNotes(root.notes, noteCategories, exportedAt, true)
    return {
      format: 'shiguang-plan',
      version: 3,
      app: '时光计划',
      exportedAt,
      statuses,
      todos,
      noteCategories,
      notes,
      attachments: [],
    }
  }

  if (!isRecord(root.notes)) throw new Error('备份数据缺少记事')
  const notes: Note[] = []
  let nextId = 0
  for (const [date, content] of Object.entries(root.notes)) {
    if (!isValidDateKey(date)) continue
    if (typeof content !== 'string' || !content.trim()) continue
    nextId += 1
    notes.push({
      id: nextId,
      title: date,
      content: markdownToNoteHtml(content),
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
    version: 3,
    app: '时光计划',
    exportedAt,
    statuses,
    todos,
    noteCategories: [],
    notes,
    attachments: [],
  }
}
