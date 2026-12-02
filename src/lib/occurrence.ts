import type { PlanEvent } from '../types'
import { addDaysKey, dayOf, daysInMonth, diffDays, monthOf, pad2, yearOf } from './date'

export interface Occurrence {
  event: PlanEvent
  date: string
  isStart: boolean
  isEnd: boolean
  anniversary: boolean
}

function occurrenceRange(event: PlanEvent, year: number): { start: string; end: string } | null {
  const originalStart = event.date
  const originalEnd = event.endDate && event.endDate >= event.date ? event.endDate : originalStart

  if (event.repeatYearly) {
    if (year < yearOf(originalStart)) return null
    const month = monthOf(originalStart)
    const day = Math.min(dayOf(originalStart), daysInMonth(year, month))
    const start = `${year}-${pad2(month)}-${pad2(day)}`
    const duration = Math.max(0, diffDays(originalStart, originalEnd))
    return { start, end: duration > 0 ? addDaysKey(start, duration) : start }
  }

  if (yearOf(originalEnd) < year || yearOf(originalStart) > year) return null

  const yearStart = `${year}-01-01`
  const yearEnd = `${year}-12-31`
  return {
    start: originalStart > yearStart ? originalStart : yearStart,
    end: originalEnd < yearEnd ? originalEnd : yearEnd,
  }
}

export function occurrencesForYear(event: PlanEvent, year: number): Occurrence[] {
  const range = occurrenceRange(event, year)
  if (!range || range.start > range.end) return []

  const result: Occurrence[] = []
  let cursor = range.start

  while (cursor <= range.end) {
    result.push({
      event,
      date: cursor,
      isStart: cursor === range.start,
      isEnd: cursor === range.end,
      anniversary: event.isAnniversary,
    })
    cursor = addDaysKey(cursor, 1)
  }

  return result
}

export function buildOccurrenceMap(events: PlanEvent[], year: number): Map<string, Occurrence[]> {
  const map = new Map<string, Occurrence[]>()

  for (const event of events) {
    for (const occurrence of occurrencesForYear(event, year)) {
      const list = map.get(occurrence.date)
      if (list) {
        list.push(occurrence)
      } else {
        map.set(occurrence.date, [occurrence])
      }
    }
  }

  for (const list of map.values()) {
    list.sort((a, b) => {
      if (a.anniversary !== b.anniversary) return a.anniversary ? -1 : 1
      if (a.event.date !== b.event.date) return a.event.date < b.event.date ? -1 : 1
      return a.event.id - b.event.id
    })
  }

  return map
}
