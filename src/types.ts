export interface Status {
  id: number
  name: string
  color: string
  sortOrder: number
}

export interface Todo {
  id: number
  date: string
  title: string
  statusId: number | null
  done: boolean
  sortOrder: number
}

export interface TodoInput {
  date: string
  title: string
  statusId: number | null
  sortOrder: number
}

export interface StatusInput {
  id: number | null
  name: string
  color: string
  sortOrder: number
}

export interface LockConfig {
  enabled: boolean
  hash: string
  salt: string
  iterations: number
}

export interface ConfirmRequest {
  title: string
  message: string
  confirmText: string
  action: () => void
}

export type ViewMode = 'home' | 'week' | 'month' | 'year'
export type ThemeMode = 'light' | 'dark'
export type ColorTheme = 'violet' | 'ocean' | 'forest' | 'sunset' | 'sakura' | 'graphite'
