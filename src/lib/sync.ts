import type { SyncSnapshot } from './db'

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
}

async function fetchRemote(server: string, token: string): Promise<RemoteData> {
  const result = await request<{ revision: number; data: Partial<SyncSnapshot> }>(
    `${normalizeServer(server)}/api/data`,
    { method: 'GET' },
    token,
  )
  return {
    revision: Number(result.revision) || 0,
    data: {
      statuses: result.data?.statuses ?? [],
      todos: result.data?.todos ?? [],
      notes: result.data?.notes ?? [],
    },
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

  const notes = new Map<string, SyncSnapshot['notes'][number]>()
  for (const item of remote.notes) notes.set(item.date, item)
  for (const item of local.notes) {
    const other = notes.get(item.date)
    notes.set(item.date, other ? pickNewer(item, other) : item)
  }

  return {
    statuses: [...statuses.values()].sort(
      (a, b) => a.sortOrder - b.sortOrder || a.uid.localeCompare(b.uid),
    ),
    todos: [...todos.values()].sort(
      (a, b) => a.date.localeCompare(b.date) || a.uid.localeCompare(b.uid),
    ),
    notes: [...notes.values()].sort((a, b) => a.date.localeCompare(b.date)),
  }
}

function itemKey(item: object): string {
  return JSON.stringify(item)
}

export function snapshotsEqual(a: SyncSnapshot, b: SyncSnapshot): boolean {
  if (a.statuses.length !== b.statuses.length) return false
  if (a.todos.length !== b.todos.length) return false
  if (a.notes.length !== b.notes.length) return false
  const setA = new Set([
    ...a.statuses.map((item) => 's:' + itemKey(item)),
    ...a.todos.map((item) => 't:' + itemKey(item)),
    ...a.notes.map((item) => 'n:' + itemKey(item)),
  ])
  for (const item of b.statuses) if (!setA.has('s:' + itemKey(item))) return false
  for (const item of b.todos) if (!setA.has('t:' + itemKey(item))) return false
  for (const item of b.notes) if (!setA.has('n:' + itemKey(item))) return false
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

/** 全新设备：本地只有默认状态，没有待办和记事 */
function isPristine(local: SyncSnapshot): boolean {
  return (
    local.todos.length === 0 &&
    local.notes.length === 0 &&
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
    if (snapshotsEqual(merged, remote.data)) {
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
