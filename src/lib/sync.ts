import type { SyncAttachment, SyncNote, SyncNoteCategory, SyncSnapshot } from './db'
import { markdownToNoteHtml } from './noteHtml'
import { attachmentExistsLocal, readAttachmentBytes, saveAttachmentBytes } from './attachments'

export type StorageMode = 'local' | 'remote'

export interface RemoteSession {
  server: string
  token: string
  username: string
  revision: number
}

const SESSION_KEY = 'shiguang.session.v1'
const MODE_KEY = 'shiguang.storage.mode.v1'
const SERVER_KEY = 'shiguang.server.url.v1'

export const DEFAULT_SERVER = 'http://127.0.0.1:8787'

export class AuthExpiredError extends Error {
  constructor() {
    super('登录已过期，请重新登录')
  }
}

export function normalizeServer(url: string): string {
  return url.trim().replace(/\/+$/, '')
}

export function loadMode(): StorageMode {
  const value = window.localStorage.getItem(MODE_KEY)
  return value === 'remote' ? 'remote' : 'local'
}

export function saveMode(mode: StorageMode): void {
  window.localStorage.setItem(MODE_KEY, mode)
}

export function loadServer(): string {
  return normalizeServer(window.localStorage.getItem(SERVER_KEY) || DEFAULT_SERVER)
}

export function saveServer(url: string): void {
  window.localStorage.setItem(SERVER_KEY, normalizeServer(url))
}

export function loadSession(): RemoteSession | null {
  try {
    const raw = window.localStorage.getItem(SESSION_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as RemoteSession
    if (!parsed?.server || !parsed?.token) return null
    return { ...parsed, server: normalizeServer(parsed.server) }
  } catch {
    return null
  }
}

export function saveSession(session: RemoteSession): void {
  window.localStorage.setItem(SESSION_KEY, JSON.stringify(session))
}

export function clearSession(): void {
  window.localStorage.removeItem(SESSION_KEY)
}

type FetchLike = typeof window.fetch

let cachedFetch: FetchLike | null = null

/** Tauri 里用插件发请求，避开 WebView 的混合内容/CORS 限制；浏览器里用原生 fetch */
async function getFetch(): Promise<FetchLike> {
  if (cachedFetch) return cachedFetch
  if (typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window) {
    try {
      const mod = (await import('@tauri-apps/plugin-http')) as { fetch: FetchLike }
      cachedFetch = mod.fetch
      return cachedFetch
    } catch {
      // 插件不可用时回退到原生 fetch
    }
  }
  cachedFetch = window.fetch.bind(window)
  return cachedFetch
}

function withTimeout<T>(promise: Promise<T>, ms: number): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const timer = window.setTimeout(() => reject(new Error('连接服务器超时，请检查地址或网络')), ms)
    promise.then(
      (value) => {
        window.clearTimeout(timer)
        resolve(value)
      },
      (error) => {
        window.clearTimeout(timer)
        reject(error)
      },
    )
  })
}

async function request<T>(
  url: string,
  options: RequestInit = {},
  token?: string,
): Promise<T> {
  try {
    const doFetch = await getFetch()
    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
      ...(options.headers as Record<string, string> | undefined),
    }
    if (token) headers.Authorization = `Bearer ${token}`
    const response = await withTimeout(doFetch(url, { ...options, headers }), 15000)
    if (response.status === 401) throw new AuthExpiredError()
    const text = await response.text()
    const data = text ? JSON.parse(text) : {}
    if (!response.ok) {
      const message = (data && (data.error || data.message)) || `请求失败（${response.status}）`
      const error = new Error(message) as Error & { data?: unknown; status?: number }
      error.data = data
      error.status = response.status
      throw error
    }
    return data as T
  } catch (error) {
    if (error instanceof AuthExpiredError) throw error
    if (error instanceof Error && error.message.includes('超时')) throw error
    if (error instanceof TypeError) {
      throw new Error('无法连接服务器，请检查地址和服务是否已启动')
    }
    throw error
  }
}

export async function registerUser(
  server: string,
  username: string,
  password: string,
): Promise<{ token: string; username: string }> {
  return request(`${normalizeServer(server)}/api/register`, {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  })
}

export async function loginUser(
  server: string,
  username: string,
  password: string,
): Promise<{ token: string; username: string }> {
  return request(`${normalizeServer(server)}/api/login`, {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  })
}

interface RemoteData {
  revision: number
  data: SyncSnapshot
  needsUpgrade: boolean
}

function asString(value: unknown, fallback = ''): string {
  return typeof value === 'string' ? value : fallback
}

function asNumber(value: unknown, fallback = 0): number {
  const num = Number(value)
  return Number.isFinite(num) ? num : fallback
}

function normalizeRemoteSnapshot(rawData: unknown): { snapshot: SyncSnapshot; legacy: boolean } {
  const raw = (rawData && typeof rawData === 'object' ? rawData : {}) as Record<string, unknown>
  let legacy = false

  const rawStatuses = Array.isArray(raw.statuses) ? raw.statuses : []
  const statuses = rawStatuses
    .filter((item): item is Record<string, unknown> => Boolean(item) && typeof item === 'object')
    .map((item) => ({
      uid: asString(item.uid),
      name: asString(item.name),
      color: asString(item.color),
      sortOrder: asNumber(item.sortOrder),
      updatedAt: asString(item.updatedAt),
      deleted: Boolean(item.deleted),
    }))
    .filter((item) => item.uid)

  const rawTodos = Array.isArray(raw.todos) ? raw.todos : []
  const todos = rawTodos
    .filter((item): item is Record<string, unknown> => Boolean(item) && typeof item === 'object')
    .map((item) => ({
      uid: asString(item.uid),
      date: asString(item.date),
      title: asString(item.title),
      statusUid: item.statusUid === null || item.statusUid === undefined ? null : asString(item.statusUid) || null,
      done: Boolean(item.done),
      sortOrder: asNumber(item.sortOrder),
      updatedAt: asString(item.updatedAt),
      deleted: Boolean(item.deleted),
    }))
    .filter((item) => item.uid)

  const rawCategories = Array.isArray(raw.noteCategories) ? raw.noteCategories : []
  const noteCategories: SyncNoteCategory[] = rawCategories
    .filter((item): item is Record<string, unknown> => Boolean(item) && typeof item === 'object')
    .map((item) => ({
      uid: asString(item.uid),
      name: asString(item.name),
      parentUid: item.parentUid === null || item.parentUid === undefined ? null : asString(item.parentUid) || null,
      sortOrder: asNumber(item.sortOrder),
      updatedAt: asString(item.updatedAt),
      deleted: Boolean(item.deleted),
    }))
    .filter((item) => item.uid)

  const rawNotes = Array.isArray(raw.notes) ? raw.notes : []
  const noteMap = new Map<string, SyncNote>()
  const putNote = (note: SyncNote) => {
    const existing = noteMap.get(note.uid)
    if (existing) {
      noteMap.set(note.uid, pickNewer(note, existing))
    } else {
      noteMap.set(note.uid, note)
    }
  }
  for (const item of rawNotes) {
    if (!item || typeof item !== 'object') continue
    const obj = item as Record<string, unknown>
    const uid = asString(obj.uid)
    if (uid) {
      const isHtml = asString(obj.contentFormat) === 'html'
      let content = asString(obj.content)
      if (!isHtml) {
        legacy = true
        if (content.trim()) content = markdownToNoteHtml(content)
      }
      putNote({
        uid,
        categoryUid: obj.categoryUid === null || obj.categoryUid === undefined ? null : asString(obj.categoryUid) || null,
        title: asString(obj.title),
        content,
        contentFormat: 'html',
        tags: Array.isArray(obj.tags) ? obj.tags.filter((tag): tag is string => typeof tag === 'string') : [],
        pinned: Boolean(obj.pinned),
        favorite: Boolean(obj.favorite),
        createdAt: asString(obj.createdAt) || asString(obj.updatedAt),
        updatedAt: asString(obj.updatedAt),
        deleted: Boolean(obj.deleted),
      })
    } else if (typeof obj.date === 'string' && obj.date) {
      // 旧版按日期记事：转换为独立记事，使用稳定 uid 与本地迁移结果对齐
      legacy = true
      const stamp = asString(obj.updatedAt)
      const rawContent = asString(obj.content)
      putNote({
        uid: `legacy-${obj.date}`,
        categoryUid: null,
        title: obj.date,
        content: rawContent.trim() ? markdownToNoteHtml(rawContent) : '',
        contentFormat: 'html',
        tags: [],
        pinned: false,
        favorite: false,
        createdAt: stamp,
        updatedAt: stamp,
        deleted: Boolean(obj.deleted),
      })
    }
  }

  const rawAttachments = Array.isArray(raw.attachments) ? raw.attachments : []
  const attachments: SyncAttachment[] = rawAttachments
    .filter((item): item is Record<string, unknown> => Boolean(item) && typeof item === 'object')
    .map((item) => ({
      uid: asString(item.uid),
      mime: asString(item.mime),
      size: asNumber(item.size),
      createdAt: asString(item.createdAt) || asString(item.updatedAt),
      updatedAt: asString(item.updatedAt),
      deleted: Boolean(item.deleted),
    }))
    .filter((item) => item.uid)

  return {
    snapshot: {
      statuses,
      todos,
      noteCategories: noteCategories.sort(
        (a, b) => a.sortOrder - b.sortOrder || a.uid.localeCompare(b.uid),
      ),
      notes: [...noteMap.values()].sort((a, b) => a.uid.localeCompare(b.uid)),
      attachments: attachments.sort((a, b) => a.uid.localeCompare(b.uid)),
    },
    legacy,
  }
}

async function fetchRemote(server: string, token: string): Promise<RemoteData> {
  const result = await request<{ revision: number; data: unknown }>(
    `${normalizeServer(server)}/api/data`,
    { method: 'GET' },
    token,
  )
  const normalized = normalizeRemoteSnapshot(result.data)
  return {
    revision: Number(result.revision) || 0,
    data: normalized.snapshot,
    needsUpgrade: normalized.legacy,
  }
}

async function pushRemote(
  server: string,
  token: string,
  baseRevision: number,
  data: SyncSnapshot,
): Promise<number> {
  const result = await request<{ revision: number }>(
    `${normalizeServer(server)}/api/data`,
    { method: 'PUT', body: JSON.stringify({ base_revision: baseRevision, data }) },
    token,
  )
  return Number(result.revision) || 0
}

async function uploadAttachmentFile(
  server: string,
  token: string,
  uid: string,
  bytes: Uint8Array,
): Promise<void> {
  const doFetch = await getFetch()
  const response = await withTimeout(
    doFetch(`${normalizeServer(server)}/api/attachments/${encodeURIComponent(uid)}`, {
      method: 'PUT',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Type': 'application/octet-stream',
      },
      body: bytes as unknown as BodyInit,
    }),
    30000,
  )
  if (response.status === 401) throw new AuthExpiredError()
  if (!response.ok) {
    const text = await response.text().catch(() => '')
    throw new Error(text || `附件上传失败（${response.status}）`)
  }
}

async function downloadAttachmentFile(
  server: string,
  token: string,
  uid: string,
): Promise<Uint8Array | null> {
  const doFetch = await getFetch()
  const response = await withTimeout(
    doFetch(`${normalizeServer(server)}/api/attachments/${encodeURIComponent(uid)}`, {
      method: 'GET',
      headers: { Authorization: `Bearer ${token}` },
    }),
    30000,
  )
  if (response.status === 401) throw new AuthExpiredError()
  if (response.status === 404) return null
  if (!response.ok) throw new Error(`附件下载失败（${response.status}）`)
  return new Uint8Array(await response.arrayBuffer())
}

const uploadedAttachments = new Set<string>()

/** 根据合并后的附件元数据，上传本地新附件并下载其他设备上传的附件 */
export async function syncAttachmentFiles(
  server: string,
  token: string,
  attachments: SyncAttachment[],
): Promise<void> {
  for (const attachment of attachments) {
    if (attachment.deleted || !attachment.uid) continue
    try {
      const localExists = await attachmentExistsLocal(attachment.uid)
      if (localExists) {
        if (!uploadedAttachments.has(attachment.uid)) {
          const bytes = await readAttachmentBytes(attachment.uid)
          await uploadAttachmentFile(server, token, attachment.uid, bytes)
          uploadedAttachments.add(attachment.uid)
        }
      } else {
        const bytes = await downloadAttachmentFile(server, token, attachment.uid)
        if (bytes) {
          await saveAttachmentBytes(attachment.uid, bytes)
          uploadedAttachments.add(attachment.uid)
        }
      }
    } catch (error) {
      if (error instanceof AuthExpiredError) throw error
      // 单个附件失败不影响文本数据同步，下一轮同步会继续重试
    }
  }
}

function pickNewer<T extends { updatedAt: string }>(local: T, remote: T): T {
  return remote.updatedAt >= local.updatedAt ? remote : local
}

export function mergeSnapshots(local: SyncSnapshot, remote: SyncSnapshot): SyncSnapshot {
  const statuses = new Map<string, SyncSnapshot['statuses'][number]>()
  for (const item of remote.statuses) statuses.set(item.uid, item)
  for (const item of local.statuses) {
    const other = statuses.get(item.uid)
    statuses.set(item.uid, other ? pickNewer(item, other) : item)
  }

  const todos = new Map<string, SyncSnapshot['todos'][number]>()
  for (const item of remote.todos) todos.set(item.uid, item)
  for (const item of local.todos) {
    const other = todos.get(item.uid)
    todos.set(item.uid, other ? pickNewer(item, other) : item)
  }

  const categories = new Map<string, SyncSnapshot['noteCategories'][number]>()
  for (const item of remote.noteCategories) categories.set(item.uid, item)
  for (const item of local.noteCategories) {
    const other = categories.get(item.uid)
    categories.set(item.uid, other ? pickNewer(item, other) : item)
  }

  const notes = new Map<string, SyncSnapshot['notes'][number]>()
  for (const item of remote.notes) notes.set(item.uid, item)
  for (const item of local.notes) {
    const other = notes.get(item.uid)
    notes.set(item.uid, other ? pickNewer(item, other) : item)
  }

  const attachments = new Map<string, SyncSnapshot['attachments'][number]>()
  for (const item of remote.attachments) attachments.set(item.uid, item)
  for (const item of local.attachments) {
    const other = attachments.get(item.uid)
    attachments.set(item.uid, other ? pickNewer(item, other) : item)
  }

  return {
    statuses: [...statuses.values()].sort(
      (a, b) => a.sortOrder - b.sortOrder || a.uid.localeCompare(b.uid),
    ),
    todos: [...todos.values()].sort(
      (a, b) => a.date.localeCompare(b.date) || a.uid.localeCompare(b.uid),
    ),
    noteCategories: [...categories.values()].sort(
      (a, b) => a.sortOrder - b.sortOrder || a.uid.localeCompare(b.uid),
    ),
    notes: [...notes.values()].sort((a, b) => a.uid.localeCompare(b.uid)),
    attachments: [...attachments.values()].sort((a, b) => a.uid.localeCompare(b.uid)),
  }
}

function itemKey(item: object): string {
  return JSON.stringify(item)
}

export function snapshotsEqual(a: SyncSnapshot, b: SyncSnapshot): boolean {
  if (a.statuses.length !== b.statuses.length) return false
  if (a.todos.length !== b.todos.length) return false
  if (a.noteCategories.length !== b.noteCategories.length) return false
  if (a.notes.length !== b.notes.length) return false
  if (a.attachments.length !== b.attachments.length) return false
  const setA = new Set([
    ...a.statuses.map((item) => 's:' + itemKey(item)),
    ...a.todos.map((item) => 't:' + itemKey(item)),
    ...a.noteCategories.map((item) => 'c:' + itemKey(item)),
    ...a.notes.map((item) => 'n:' + itemKey(item)),
    ...a.attachments.map((item) => 'a:' + itemKey(item)),
  ])
  for (const item of b.statuses) if (!setA.has('s:' + itemKey(item))) return false
  for (const item of b.todos) if (!setA.has('t:' + itemKey(item))) return false
  for (const item of b.noteCategories) if (!setA.has('c:' + itemKey(item))) return false
  for (const item of b.notes) if (!setA.has('n:' + itemKey(item))) return false
  for (const item of b.attachments) if (!setA.has('a:' + itemKey(item))) return false
  return true
}

export interface SyncResult {
  snapshot: SyncSnapshot
  revision: number
  pushed: boolean
  replace: boolean
  /** 合并结果和本地快照不同，需要写回本地 */
  localChanged: boolean
}

const DEFAULT_NAMES = ['待办', '进行中', '已完成', '重要', '灵感']

/** 全新设备：本地只有默认状态，没有待办、分类和记事 */
function isPristine(local: SyncSnapshot): boolean {
  return (
    local.todos.length === 0 &&
    local.noteCategories.length === 0 &&
    local.notes.length === 0 &&
    local.attachments.length === 0 &&
    local.statuses.length === DEFAULT_NAMES.length &&
    local.statuses.every((status) => !status.updatedAt && DEFAULT_NAMES.includes(status.name))
  )
}

/** 拉取 → 合并 → 推送，遇到冲突重新拉取合并 */
export async function syncWithServer(
  server: string,
  token: string,
  local: SyncSnapshot,
): Promise<SyncResult> {
  let base = local
  let replace = false
  for (let attempt = 0; attempt < 3; attempt += 1) {
    const remote = await fetchRemote(server, token)
    if (attempt === 0 && remote.data.statuses.length > 0 && isPristine(local)) {
      base = remote.data
      replace = true
    }
    const merged = mergeSnapshots(base, remote.data)
    const localChanged = replace || !snapshotsEqual(merged, local)
    if (snapshotsEqual(merged, remote.data) && !remote.needsUpgrade) {
      return { snapshot: merged, revision: remote.revision, pushed: false, replace, localChanged }
    }
    try {
      const revision = await pushRemote(server, token, remote.revision, merged)
      return { snapshot: merged, revision, pushed: true, replace, localChanged }
    } catch (error) {
      const conflict = error as Error & { status?: number }
      if (conflict.status !== 409) throw error
      base = merged
    }
  }
  throw new Error('同步冲突次数过多，请稍后再试')
}
