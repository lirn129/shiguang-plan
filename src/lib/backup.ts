import type { Status, Todo } from '../types'

export interface BackupData {
  format: 'shiguang-plan'
  version: 1
  app: string
  exportedAt: string
  statuses: Status[]
  todos: Todo[]
  notes: Record<string, string>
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

export function makeBackup(
  statuses: Status[],
  todos: Todo[],
  notes: Record<string, string>,
): BackupData {
  return {
    format: 'shiguang-plan',
    version: 1,
    app: '时光计划',
    exportedAt: new Date().toISOString(),
    statuses: statuses.map((status) => ({ ...status })),
    todos: todos.map((todo) => ({ ...todo })),
    notes: { ...notes },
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
  if (root.format !== 'shiguang-plan' || root.version !== 1) {
    throw new Error('不是「时光计划」的备份文件，或版本不兼容')
  }
  if (!Array.isArray(root.statuses) || !Array.isArray(root.todos)) {
    throw new Error('备份数据缺少待办或状态')
  }
  if (!isRecord(root.notes)) {
    throw new Error('备份数据缺少记事')
  }

  const statusIds = new Set<number>()
  const statuses: Status[] = root.statuses.map((value, index) => {
    const item = requireRecord(value, '状态数据格式不正确')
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

  const todoIds = new Set<number>()
  const todos: Todo[] = root.todos.map((value, index) => {
    const item = requireRecord(value, '待办数据格式不正确')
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

  const notes: Record<string, string> = {}
  for (const [date, content] of Object.entries(root.notes)) {
    if (!isValidDateKey(date)) continue
    if (typeof content !== 'string' || !content.trim()) continue
    notes[date] = content
  }

  return {
    format: 'shiguang-plan',
    version: 1,
    app: '时光计划',
    exportedAt:
      typeof root.exportedAt === 'string' ? root.exportedAt : new Date().toISOString(),
    statuses,
    todos,
    notes,
  }
}
