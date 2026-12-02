import { reactive } from 'vue'
import * as db from '../lib/db'
import { addMonths, parseKey, todayKey } from '../lib/date'
import type {
  ConfirmRequest,
  EventDraft,
  PlanEvent,
  Status,
  ThemeMode,
  ViewMode,
} from '../types'

const now = parseKey(todayKey())

export const state = reactive({
  ready: false,
  error: '',
  year: now.getFullYear(),
  month: now.getMonth() + 1,
  view: 'home' as ViewMode,
  selectedDate: null as string | null,
  statuses: [] as Status[],
  events: [] as PlanEvent[],
  notes: {} as Record<string, string>,
  pendingNoteDate: null as string | null,
  theme: 'light' as ThemeMode,
  editing: null as EventDraft | null,
  statusManagerOpen: false,
  saving: false,
  toast: '',
  confirm: null as ConfirmRequest | null,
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

export async function initPlan(): Promise<void> {
  try {
    const theme = await db.getSetting('theme', '')
    const prefersDark = window.matchMedia('(prefers-color-scheme: dark)').matches
    applyTheme(theme === 'light' || theme === 'dark' ? theme : prefersDark ? 'dark' : 'light')
    state.view = 'home'
    await refresh()
  } catch (error) {
    state.error = errorText(error)
  } finally {
    state.ready = true
  }
}

export async function refresh(): Promise<void> {
  const [statuses, events, notes] = await Promise.all([
    db.loadStatuses(),
    db.loadEvents(),
    db.loadNotes(),
  ])
  state.statuses = statuses
  state.events = events
  state.notes = notes
}

export async function saveDailyNote(date: string, content: string): Promise<void> {
  await db.saveNote(date, content)
  if (content.trim()) {
    state.notes[date] = content
  } else {
    delete state.notes[date]
  }
}

export function noteFor(date: string): string {
  return state.notes[date] ?? ''
}

export function statusById(id: number | null): Status | undefined {
  if (id === null) return undefined
  return state.statuses.find((status) => status.id === id)
}

export function eventColor(event: PlanEvent): string {
  return event.color || statusById(event.statusId)?.color || '#6366f1'
}

export function statusName(id: number | null): string {
  return statusById(id)?.name ?? ''
}

export function toggleTheme(): void {
  const next: ThemeMode = state.theme === 'dark' ? 'light' : 'dark'
  applyTheme(next)
  void db.setSetting('theme', next)
}

export function setView(view: ViewMode): void {
  state.view = view
  if (view === 'home' || view === 'year') {
    state.selectedDate = null
  }
}

export function goHome(): void {
  setView('home')
}

export function navigate(delta: number): void {
  if (state.view === 'home') return

  if (state.view === 'year') {
    state.year += delta
    if (state.selectedDate && Number(state.selectedDate.slice(0, 4)) !== state.year) {
      state.selectedDate = null
    }
    return
  }

  const next = addMonths(state.year, state.month, delta)
  state.year = next.year
  state.month = next.month
  state.selectedDate = null
}

export function goToday(): void {
  const today = parseKey(todayKey())
  state.year = today.getFullYear()
  state.month = today.getMonth() + 1
  if (state.view === 'month') state.selectedDate = todayKey()
}

export function openDate(key: string): void {
  const date = parseKey(key)
  state.year = date.getFullYear()
  state.month = date.getMonth() + 1
  state.view = 'month'
  state.selectedDate = key
}

export function openDayNote(key: string): void {
  openDate(key)
  state.pendingNoteDate = key
}

export function openMonth(year: number, month: number): void {
  state.year = year
  state.month = month
  state.selectedDate = null
  state.view = 'month'
}

export function selectDate(key: string): void {
  const date = parseKey(key)
  state.year = date.getFullYear()
  state.month = date.getMonth() + 1
  state.selectedDate = key
}

export function closeDayPanel(): void {
  state.selectedDate = null
}

export function newEventForDate(date?: string): void {
  const target = date ?? (state.view === 'month' ? state.selectedDate : null) ?? todayKey()
  state.editing = {
    id: null,
    title: '',
    date: target,
    endDate: null,
    statusId: state.statuses[0]?.id ?? null,
    color: null,
    note: '',
    isAnniversary: false,
    repeatYearly: false,
  }
}

export function editEvent(event: PlanEvent): void {
  state.editing = {
    id: event.id,
    title: event.title,
    date: event.date,
    endDate: event.endDate,
    statusId: event.statusId,
    color: event.color,
    note: event.note,
    isAnniversary: event.isAnniversary,
    repeatYearly: event.repeatYearly,
  }
}

export function closeEditor(): void {
  if (state.saving) return
  state.editing = null
}

export async function saveEditing(draft: EventDraft): Promise<boolean> {
  const title = draft.title.trim()
  if (!title) {
    notify('请先填写日程标题')
    return false
  }
  if (draft.endDate && draft.endDate < draft.date) {
    notify('结束日期不能早于开始日期')
    return false
  }

  state.saving = true
  try {
    await db.saveEvent({ ...draft, title })
    await refresh()
    state.editing = null
    notify(draft.id ? '日程已更新' : '日程已添加')
    return true
  } catch (error) {
    notify(`保存失败：${errorText(error)}`)
    return false
  } finally {
    state.saving = false
  }
}

export async function removeEvent(id: number): Promise<void> {
  try {
    await db.deleteEvent(id)
    await refresh()
    state.editing = null
    notify('日程已删除')
  } catch (error) {
    notify(`删除失败：${errorText(error)}`)
  }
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
  await refresh()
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
  await refresh()
}

export async function removeStatus(id: number): Promise<void> {
  await db.deleteStatus(id)
  await refresh()
  notify('状态已删除')
}
