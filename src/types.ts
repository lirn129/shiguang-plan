export interface Status {
  id: number
  name: string
  color: string
  sortOrder: number
}

export interface PlanEvent {
  id: number
  title: string
  date: string
  endDate: string | null
  statusId: number | null
  color: string | null
  note: string
  isAnniversary: boolean
  repeatYearly: boolean
}

export interface EventDraft {
  id: number | null
  title: string
  date: string
  endDate: string | null
  statusId: number | null
  color: string | null
  note: string
  isAnniversary: boolean
  repeatYearly: boolean
}

export interface StatusInput {
  id: number | null
  name: string
  color: string
  sortOrder: number
}

export interface ConfirmRequest {
  title: string
  message: string
  confirmText: string
  action: () => void
}

export type ViewMode = 'home' | 'year' | 'month'
export type ThemeMode = 'light' | 'dark'
