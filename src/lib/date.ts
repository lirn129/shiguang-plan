export const WEEKDAYS_MON = ['一', '二', '三', '四', '五', '六', '日'] as const
export const WEEKDAYS_CN = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'] as const

export function pad2(value: number): string {
  return value < 10 ? `0${value}` : `${value}`
}

export function keyOf(date: Date): string {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
}

export function parseKey(key: string): Date {
  const [year, month, day] = key.split('-').map(Number)
  return new Date(year, month - 1, day)
}

export function todayKey(): string {
  return keyOf(new Date())
}

export function daysInMonth(year: number, month: number): number {
  return new Date(year, month, 0).getDate()
}

function utcTime(key: string): number {
  const [year, month, day] = key.split('-').map(Number)
  return Date.UTC(year, month - 1, day)
}

export function addDaysKey(key: string, days: number): string {
  const stamp = new Date(utcTime(key) + days * 86400000)
  return `${stamp.getUTCFullYear()}-${pad2(stamp.getUTCMonth() + 1)}-${pad2(stamp.getUTCDate())}`
}

export function diffDays(fromKey: string, toKey: string): number {
  return Math.round((utcTime(toKey) - utcTime(fromKey)) / 86400000)
}

export function weekdayIndex(key: string): number {
  const [year, month, day] = key.split('-').map(Number)
  return (new Date(Date.UTC(year, month - 1, day)).getUTCDay() + 6) % 7
}

export function weekdayCn(key: string): string {
  const [year, month, day] = key.split('-').map(Number)
  return WEEKDAYS_CN[new Date(Date.UTC(year, month - 1, day)).getUTCDay()]
}

export function addMonths(year: number, month: number, delta: number): { year: number; month: number } {
  const zeroBased = year * 12 + (month - 1) + delta
  return { year: Math.floor(zeroBased / 12), month: (zeroBased % 12 + 12) % 12 + 1 }
}

export function yearOf(key: string): number {
  return Number(key.slice(0, 4))
}

export function monthOf(key: string): number {
  return Number(key.slice(5, 7))
}

export function dayOf(key: string): number {
  return Number(key.slice(8, 10))
}

export function isWeekendKey(key: string): boolean {
  const index = weekdayIndex(key)
  return index === 5 || index === 6
}

export function monthLabel(year: number, month: number): string {
  return `${year}年 ${month}月`
}

/** 返回所在周的周一（周一为一周起点） */
export function weekStartKey(key: string): string {
  return addDaysKey(key, -weekdayIndex(key))
}

/** ISO 周序号 */
export function weekNumber(key: string): number {
  const [year, month, day] = key.split('-').map(Number)
  const date = new Date(Date.UTC(year, month - 1, day))
  const dayNum = date.getUTCDay() || 7
  date.setUTCDate(date.getUTCDate() + 4 - dayNum)
  const yearStart = new Date(Date.UTC(date.getUTCFullYear(), 0, 1))
  return Math.ceil(((date.getTime() - yearStart.getTime()) / 86400000 + 1) / 7)
}

export interface DayCell {
  key: string
  day: number
  inMonth: boolean
  weekend: boolean
}

export function monthGrid(year: number, month: number): DayCell[] {
  const firstKey = `${year}-${pad2(month)}-01`
  const offset = weekdayIndex(firstKey)
  const startKey = addDaysKey(firstKey, -offset)
  const cells: DayCell[] = []

  for (let index = 0; index < 42; index += 1) {
    const key = addDaysKey(startKey, index)
    const [cellYear, cellMonth, cellDay] = key.split('-').map(Number)
    const weekday = weekdayIndex(key)
    cells.push({
      key,
      day: cellDay,
      inMonth: cellYear === year && cellMonth === month,
      weekend: weekday === 5 || weekday === 6,
    })
  }

  return cells
}

export function formatFullDate(key: string): string {
  return `${yearOf(key)}年${monthOf(key)}月${dayOf(key)}日`
}

export function isToday(key: string): boolean {
  return key === todayKey()
}
