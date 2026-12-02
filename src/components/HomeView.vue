<script setup lang="ts">
import { computed } from 'vue'
import {
  ArrowRight,
  CalendarDays,
  CalendarRange,
  Coffee,
  Heart,
  PencilLine,
  Plus,
  Sparkles,
} from '@lucide/vue'
import type { PlanEvent } from '../types'
import {
  addDaysKey,
  dayOf,
  daysInMonth,
  diffDays,
  monthGrid,
  monthOf,
  pad2,
  parseKey,
  todayKey,
  weekdayCn,
  yearOf,
  WEEKDAYS_MON,
  type DayCell,
} from '../lib/date'
import {
  buildOccurrenceMap,
  occurrencesForYear,
  type Occurrence,
} from '../lib/occurrence'
import {
  editEvent,
  eventColor,
  newEventForDate,
  openDate,
  openDayNote,
  openMonth,
  setView,
  state,
  statusById,
} from '../store/plan'

const today = todayKey()
const todayDate = parseKey(today)
const currentYear = todayDate.getFullYear()
const currentMonth = todayDate.getMonth() + 1
const currentDay = todayDate.getDate()

const hour = new Date().getHours()
const greeting =
  hour < 6
    ? '夜深了'
    : hour < 9
      ? '早上好'
      : hour < 12
        ? '上午好'
        : hour < 14
          ? '中午好'
          : hour < 18
            ? '下午好'
            : '晚上好'

const QUOTES = [
  '把日子过成自己喜欢的样子。',
  '慢慢来，比较快。',
  '认真生活，就能找到藏起来的糖果。',
  '今天也要好好吃饭，好好休息。',
  '所有的计划，都是对生活的温柔期待。',
  '一点一点，把想做的事变成做过的事。',
  '留一点空白，给不期而遇的惊喜。',
]

const dayOfYear = diffDays(`${currentYear}-01-01`, today) + 1
const quote = QUOTES[dayOfYear % QUOTES.length]

const occurrenceMap = computed(() => buildOccurrenceMap(state.events, currentYear))
const nextYearMap = computed(() => buildOccurrenceMap(state.events, currentYear + 1))
const prevYearMap = computed(() => buildOccurrenceMap(state.events, currentYear - 1))

const todayOccurrences = computed(() => occurrenceMap.value.get(today) ?? [])
const todayNote = computed(() => state.notes[today] ?? '')
const todayNotePreview = computed(
  () => todayNote.value.split('\n').find((line) => line.trim())?.trim() ?? '',
)

function occsFor(key: string): Occurrence[] {
  const year = yearOf(key)
  if (year === currentYear) return occurrenceMap.value.get(key) ?? []
  if (year === currentYear + 1) return nextYearMap.value.get(key) ?? []
  if (year === currentYear - 1) return prevYearMap.value.get(key) ?? []
  return []
}

interface HomeDay extends DayCell {
  occs: Occurrence[]
  anniversary: boolean
  note: boolean
}

const monthCells = computed<HomeDay[]>(() => {
  const cells = monthGrid(currentYear, currentMonth).map((cell) => {
    const occs = occsFor(cell.key)
    return {
      ...cell,
      occs,
      anniversary: occs.some((item) => item.anniversary),
      note: Boolean(state.notes[cell.key]?.trim()),
    }
  })
  const lastInMonth = cells.reduce(
    (last, cell, index) => (cell.inMonth ? index : last),
    0,
  )
  const weeks = Math.ceil((lastInMonth + 1) / 7)
  return cells.slice(0, weeks * 7)
})

interface UpcomingGroup {
  key: string
  day: number
  month: number
  weekday: string
  isTomorrow: boolean
  items: Occurrence[]
}

const upcomingGroups = computed<UpcomingGroup[]>(() => {
  const groups: UpcomingGroup[] = []
  for (let offset = 1; offset <= 14; offset += 1) {
    const key = addDaysKey(today, offset)
    const items = occsFor(key)
    if (!items.length) continue
    groups.push({
      key,
      day: dayOf(key),
      month: monthOf(key),
      weekday: weekdayCn(key),
      isTomorrow: offset === 1,
      items,
    })
  }
  return groups
})

interface StatusCount {
  id: number
  name: string
  color: string
  count: number
}

interface MonthInfo {
  total: number
  busyDays: number
  anniversaries: number
  distribution: StatusCount[]
}

const monthInfo = computed<MonthInfo>(() => {
  const eventIds = new Set<number>()
  const counts = new Map<number | null, number>()
  let anniversaries = 0

  for (const event of state.events) {
    const inMonth = occurrencesForYear(event, currentYear).some(
      (item) => monthOf(item.date) === currentMonth,
    )
    if (!inMonth || eventIds.has(event.id)) continue
    eventIds.add(event.id)
    counts.set(event.statusId, (counts.get(event.statusId) ?? 0) + 1)
    if (event.isAnniversary) anniversaries += 1
  }

  const busyDays = new Set<string>()
  for (const [key, list] of occurrenceMap.value) {
    if (monthOf(key) === currentMonth && list.length) busyDays.add(key)
  }

  const distribution: StatusCount[] = []
  for (const status of state.statuses) {
    const count = counts.get(status.id) ?? 0
    if (count) {
      distribution.push({
        id: status.id,
        name: status.name,
        color: status.color,
        count,
      })
    }
  }
  const unclassified = counts.get(null) ?? 0
  if (unclassified) {
    distribution.push({ id: -1, name: '未分类', color: '#94a3b8', count: unclassified })
  }

  return { total: eventIds.size, busyDays: busyDays.size, anniversaries, distribution }
})

const distributionTotal = computed(() =>
  monthInfo.value.distribution.reduce((total, item) => total + item.count, 0),
)

function percent(count: number): number {
  return distributionTotal.value ? (count / distributionTotal.value) * 100 : 0
}

interface AnniversaryItem {
  event: PlanEvent
  date: string
  days: number
  years: number | null
}

const anniversaries = computed<AnniversaryItem[]>(() => {
  const items: AnniversaryItem[] = []

  for (const event of state.events) {
    if (!event.isAnniversary) continue

    const originYear = yearOf(event.date)
    let date: string
    let years: number | null = null

    if (event.repeatYearly) {
      const month = monthOf(event.date)
      const baseYear = Math.max(currentYear, originYear)
      let day = Math.min(dayOf(event.date), daysInMonth(baseYear, month))
      date = `${baseYear}-${pad2(month)}-${pad2(day)}`
      if (date < today) {
        const nextYear = baseYear + 1
        day = Math.min(dayOf(event.date), daysInMonth(nextYear, month))
        date = `${nextYear}-${pad2(month)}-${pad2(day)}`
      }
      years = yearOf(date) - originYear
    } else {
      if (event.date < today) continue
      date = event.date
    }

    items.push({ event, date, days: diffDays(today, date), years })
  }

  return items.sort((a, b) => a.days - b.days || a.event.id - b.event.id)
})

const nextAnniversary = computed(() => anniversaries.value[0] ?? null)

const nextAnniversaryText = computed(() => {
  const next = nextAnniversary.value
  if (!next) return '还没有纪念日'
  if (next.days === 0) return '今天是纪念日'
  return `下个纪念日还有 ${next.days} 天`
})

function shortDate(key: string): string {
  return `${monthOf(key)}月${dayOf(key)}日`
}

function countdown(days: number): string {
  return days === 0 ? '今天' : `${days} 天后`
}

function addToday(): void {
  newEventForDate(today)
}

function openCurrentMonth(): void {
  openMonth(currentYear, currentMonth)
}

function openYearView(): void {
  state.year = currentYear
  state.month = currentMonth
  setView('year')
}
</script>

<template>
  <section class="home-view">
    <div class="home-inner">
      <section class="hero">
        <span class="hero-glow" aria-hidden="true"></span>
        <div class="hero-main">
          <p class="hero-eyebrow">
            <Sparkles :size="13" :stroke-width="2" />
            {{ currentYear }} 年 {{ currentMonth }} 月 {{ currentDay }} 日 · {{ weekdayCn(today) }}
          </p>
          <h1>{{ greeting }}，<span class="grad">今天也要好好的</span></h1>
          <p class="hero-quote">「{{ quote }}」</p>
          <p class="hero-sub">
            今天 <b>{{ todayOccurrences.length }}</b> 项安排
            <span class="dot"></span>
            本月 <b>{{ monthInfo.total }}</b> 项
            <span class="dot"></span>
            {{ nextAnniversaryText }}
          </p>
          <div class="hero-actions">
            <button class="primary-btn" @click="addToday">
              <Plus :size="16" :stroke-width="2.4" />
              新建日程
            </button>
            <button class="ghost-btn" @click="openCurrentMonth">
              <CalendarDays :size="16" :stroke-width="1.9" />
              打开月历
            </button>
            <button class="hero-link" @click="openYearView">
              <CalendarRange :size="15" :stroke-width="1.9" />
              全年总览
              <ArrowRight :size="13" :stroke-width="2" />
            </button>
          </div>
        </div>

        <div class="hero-date" aria-hidden="true">
          <span class="hero-day">{{ currentDay }}</span>
          <div class="hero-date-meta">
            <span>{{ currentMonth }} 月 · {{ weekdayCn(today) }}</span>
            <span>{{ currentYear }}</span>
          </div>
        </div>
      </section>

      <div class="home-grid">
        <div class="col-main">
          <section class="panel today-panel">
            <header class="panel-head">
              <div class="panel-title">
                今日日程
                <span class="panel-badge">{{ todayOccurrences.length }}</span>
              </div>
              <button class="panel-link" @click="addToday">
                <Plus :size="12" :stroke-width="2.6" />
                添加
              </button>
            </header>
            <div class="panel-body today-body">
              <div v-if="todayOccurrences.length" class="today-list">
                <button
                  v-for="(occ, index) in todayOccurrences"
                  :key="`${occ.event.id}-${index}`"
                  class="today-row"
                  :style="{ '--c': eventColor(occ.event) }"
                  @click="editEvent(occ.event)"
                >
                  <span class="row-bar"></span>
                  <span class="row-main">
                    <span class="row-title">
                      <Heart
                        v-if="occ.anniversary"
                        class="row-heart"
                        :size="11"
                        fill="currentColor"
                        :stroke-width="0"
                      />
                      {{ occ.event.title }}
                    </span>
                    <span v-if="occ.event.note" class="row-note">{{ occ.event.note }}</span>
                  </span>
                  <span v-if="statusById(occ.event.statusId)" class="row-status">
                    {{ statusById(occ.event.statusId)?.name }}
                  </span>
                </button>
              </div>
              <div v-else class="home-empty">
                <div class="empty-icon"><Sparkles :size="18" :stroke-width="1.7" /></div>
                <div class="empty-text">
                  <b>今天还没有安排</b>
                  <span>把想做的事，写进今天。</span>
                </div>
                <button class="ghost-btn small" @click="addToday">
                  <Plus :size="14" :stroke-width="2.4" />
                  添加日程
                </button>
              </div>

              <button
                class="today-note"
                :class="{ filled: Boolean(todayNote) }"
                @click="openDayNote(today)"
              >
                <span class="today-note-icon">
                  <PencilLine :size="13" :stroke-width="2" />
                </span>
                <span class="today-note-main">
                  <span class="today-note-label">
                    {{ todayNote ? '今日记事' : '写今日记事' }}
                  </span>
                  <span class="today-note-preview">
                    {{ todayNote ? todayNotePreview : '记下今天的心情、想法或一句话…' }}
                  </span>
                </span>
                <ArrowRight :size="13" :stroke-width="2" />
              </button>
            </div>
          </section>

          <section class="panel upcoming-panel">
            <header class="panel-head">
              <div class="panel-title">
                近期日程
                <span class="panel-hint">未来 14 天</span>
              </div>
              <button class="panel-link" @click="openCurrentMonth">
                月历
                <ArrowRight :size="12" :stroke-width="2" />
              </button>
            </header>
            <div class="panel-body upcoming-body">
              <div v-if="upcomingGroups.length" class="up-list">
                <div v-for="group in upcomingGroups" :key="group.key" class="up-group">
                  <div class="up-date">
                    <span class="up-md">{{ group.month }}/{{ pad2(group.day) }}</span>
                    <span class="up-week">{{ group.weekday }}</span>
                    <span v-if="group.isTomorrow" class="up-tag">明天</span>
                  </div>
                  <div class="up-items">
                    <button
                      v-for="(occ, index) in group.items"
                      :key="`${occ.event.id}-${index}`"
                      class="up-item"
                      :style="{ '--c': eventColor(occ.event) }"
                      @click="editEvent(occ.event)"
                    >
                      <i class="up-dot"></i>
                      <Heart
                        v-if="occ.anniversary"
                        class="up-heart"
                        :size="10"
                        fill="currentColor"
                        :stroke-width="0"
                      />
                      <span class="up-title">{{ occ.event.title }}</span>
                      <span v-if="statusById(occ.event.statusId)" class="up-status">
                        {{ statusById(occ.event.statusId)?.name }}
                      </span>
                    </button>
                  </div>
                </div>
              </div>
              <div v-else class="home-empty compact empty-fill">
                <div class="empty-icon"><Coffee :size="18" :stroke-width="1.7" /></div>
                <div class="empty-text">
                  <b>接下来是一段留白</b>
                  <span>没有安排，也是一种安排。</span>
                </div>
              </div>
            </div>
          </section>
        </div>

        <aside class="col-side">
          <section class="panel month-panel">
            <header class="panel-head">
              <div class="panel-title">
                {{ currentMonth }} 月
                <span class="panel-hint">{{ currentYear }}</span>
              </div>
              <button class="panel-link" @click="openCurrentMonth">
                查看月历
                <ArrowRight :size="12" :stroke-width="2" />
              </button>
            </header>
            <div class="mini-body">
              <div class="mini-week">
                <span
                  v-for="(weekday, index) in WEEKDAYS_MON"
                  :key="weekday"
                  :class="{ weekend: index >= 5 }"
                >
                  {{ weekday }}
                </span>
              </div>
              <div class="mini-grid">
                <button
                  v-for="cell in monthCells"
                  :key="cell.key"
                  class="mini-cell"
                  :class="{
                    outside: !cell.inMonth,
                    weekend: cell.weekend,
                    today: cell.key === today,
                  }"
                  @click="openDate(cell.key)"
                >
                  <span class="mini-num">{{ cell.day }}</span>
                  <span v-if="cell.occs.length" class="mini-dots">
                    <i
                      v-for="(occ, index) in cell.occs.slice(0, 3)"
                      :key="index"
                      :style="{ background: eventColor(occ.event) }"
                    ></i>
                  </span>
                  <Heart
                    v-if="cell.inMonth && cell.anniversary"
                    class="mini-heart"
                    :size="6"
                    fill="currentColor"
                    :stroke-width="0"
                  />
                  <span v-if="cell.inMonth && cell.note" class="mini-note"></span>
                </button>
              </div>

              <div class="month-stats">
                <div class="stat">
                  <b>{{ monthInfo.total }}</b>
                  <span>本月安排</span>
                </div>
                <div class="stat">
                  <b>{{ monthInfo.busyDays }}</b>
                  <span>有安排的日子</span>
                </div>
                <div class="stat">
                  <b>{{ monthInfo.anniversaries }}</b>
                  <span>纪念日</span>
                </div>
              </div>

              <div class="dist">
                <div class="dist-track">
                  <span
                    v-for="item in monthInfo.distribution"
                    :key="item.id"
                    :style="{ width: `${percent(item.count)}%`, background: item.color }"
                  ></span>
                  <span v-if="!monthInfo.distribution.length" class="dist-empty"></span>
                </div>
                <div v-if="monthInfo.distribution.length" class="dist-legend">
                  <span
                    v-for="item in monthInfo.distribution"
                    :key="item.id"
                    class="dist-item"
                  >
                    <i :style="{ background: item.color }"></i>
                    {{ item.name }}
                    <b>{{ item.count }}</b>
                  </span>
                </div>
                <p v-else class="dist-hint">本月还没有安排，点击任意日期开始记录。</p>
              </div>
            </div>
          </section>

          <section class="panel anniv-panel">
            <header class="panel-head">
              <div class="panel-title">
                <Heart :size="13" :stroke-width="2.2" />
                纪念日倒计时
              </div>
              <span class="panel-hint">{{ anniversaries.length }} 个</span>
            </header>
            <div class="panel-body anniv-body">
              <button
                v-for="item in anniversaries"
                :key="item.event.id"
                class="anniv-row"
                :class="{ 'is-today': item.days === 0 }"
                @click="openDate(item.date)"
              >
                <span class="anniv-icon">
                  <Heart :size="12" fill="currentColor" :stroke-width="0" />
                </span>
                <span class="anniv-main">
                  <span class="anniv-title">{{ item.event.title }}</span>
                  <span class="anniv-meta">
                    {{ shortDate(item.date) }}
                    <template v-if="item.years !== null && item.years > 0">
                      · 第 {{ item.years }} 年
                    </template>
                  </span>
                </span>
                <span class="anniv-days">{{ countdown(item.days) }}</span>
              </button>

              <div v-if="!anniversaries.length" class="anniv-empty">
                <Heart :size="16" :stroke-width="1.5" />
                <span>还没有纪念日，去标记一个重要日子吧。</span>
              </div>
            </div>
          </section>
        </aside>
      </div>
    </div>
  </section>
</template>

<style scoped>
.home-view {
  height: 100%;
  overflow-y: auto;
  padding-right: 2px;
}

.home-inner {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-height: 100%;
}

.hero {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding: 19px 28px;
  border-radius: 24px;
  border: 1px solid var(--border);
  background: linear-gradient(
    135deg,
    color-mix(in srgb, var(--accent) 10%, var(--surface)) 0%,
    var(--surface) 52%,
    color-mix(in srgb, var(--accent-2) 8%, var(--surface)) 100%
  );
  box-shadow: var(--shadow-card);
  overflow: hidden;
  animation: heroIn 0.5s var(--ease-out) both;
}

.hero-glow {
  position: absolute;
  top: -190px;
  right: -110px;
  width: 430px;
  height: 430px;
  border-radius: 50%;
  background: radial-gradient(circle, var(--accent) 0%, transparent 68%);
  opacity: 0.16;
  filter: blur(8px);
  pointer-events: none;
}

.hero-main {
  position: relative;
  z-index: 1;
  min-width: 0;
}

.hero-eyebrow {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 8px;
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.1em;
  color: var(--text-3);
}

.hero h1 {
  margin: 0;
  font-size: clamp(22px, 2.9vh, 31px);
  font-weight: 700;
  letter-spacing: -0.02em;
  line-height: 1.22;
}

.hero h1 .grad {
  background: linear-gradient(120deg, var(--accent), var(--accent-2) 58%, var(--rose));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.hero-quote {
  margin: 6px 0 0;
  font-size: 12px;
  letter-spacing: 0.02em;
  color: var(--text-2);
}

.hero-sub {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin: 8px 0 0;
  font-size: 11.5px;
  color: var(--text-3);
}

.hero-sub b {
  color: var(--text);
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.hero-sub .dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--text-3);
  opacity: 0.6;
}

.hero-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 11px;
}

.hero-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 38px;
  padding: 0 11px;
  border-radius: 10px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-2);
  transition: color 0.2s var(--ease-soft), background-color 0.2s var(--ease-soft);
}

.hero-link:hover {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.hero-date {
  position: relative;
  flex: none;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  justify-content: center;
  min-width: 168px;
  padding-right: 8px;
  z-index: 1;
}

.hero-day {
  font-size: clamp(56px, 8.6vh, 82px);
  font-weight: 700;
  line-height: 0.9;
  letter-spacing: -0.06em;
  font-variant-numeric: tabular-nums;
  background: linear-gradient(150deg, var(--accent), var(--accent-2));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.hero-date-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  margin-top: 8px;
  font-size: 11px;
  color: var(--text-2);
}

.hero-date-meta span:last-child {
  font-size: 9.5px;
  letter-spacing: 0.16em;
  color: var(--text-3);
}

.home-grid {
  flex: 1;
  min-height: 470px;
  display: grid;
  grid-template-columns: minmax(0, 1.52fr) minmax(330px, 1fr);
  gap: 14px;
}

.col-main,
.col-side {
  display: grid;
  gap: 14px;
  min-height: 0;
}

.col-main {
  grid-template-rows: max-content minmax(0, 1fr);
}

.col-side {
  grid-template-rows: max-content minmax(150px, 1fr);
}

.today-panel {
  max-height: 252px;
}

.panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  border-radius: 20px;
  border: 1px solid var(--border);
  background: var(--surface);
  box-shadow: var(--shadow-card);
  backdrop-filter: blur(12px);
  overflow: hidden;
  animation: panelIn 0.45s var(--ease-out) both;
}

.col-main .panel:nth-child(1),
.col-side .panel:nth-child(1) {
  animation-delay: 0.05s;
}

.col-main .panel:nth-child(2),
.col-side .panel:nth-child(2) {
  animation-delay: 0.11s;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 15px 18px 9px;
}

.panel-title {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.01em;
  color: var(--text);
}

.panel-badge {
  display: inline-grid;
  place-items: center;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.panel-hint {
  font-size: 9.5px;
  font-weight: 500;
  letter-spacing: 0.04em;
  color: var(--text-3);
}

.panel-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 26px;
  padding: 0 8px;
  border-radius: 8px;
  font-size: 10.5px;
  color: var(--text-3);
  transition: color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.panel-link:hover {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.panel-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0 14px 14px;
}

.today-body {
  padding: 2px 12px 12px;
}

.today-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.today-row {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 9px 10px 9px 15px;
  border-radius: 11px;
  text-align: left;
  transition: background-color 0.16s var(--ease-soft), transform 0.18s var(--ease-out);
}

.today-row:hover {
  background: var(--surface-2);
  transform: translateX(2px);
}

.row-bar {
  position: absolute;
  left: 5px;
  top: 11px;
  bottom: 11px;
  width: 3px;
  border-radius: 999px;
  background: var(--c);
}

.row-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.row-title {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.row-heart {
  flex: none;
  color: var(--rose);
}

.row-note {
  font-size: 10.5px;
  color: var(--text-3);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.row-status {
  flex: none;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 9.5px;
  font-weight: 600;
  color: var(--text-2);
  background: color-mix(in srgb, var(--c) 15%, transparent);
}

.today-note {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  margin-top: 8px;
  padding: 8px 11px;
  border-radius: 11px;
  border: 1px dashed var(--border-strong);
  background: transparent;
  text-align: left;
  transition: border-color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft),
    transform 0.18s var(--ease-out);
}

.today-note:hover {
  border-color: var(--accent);
  background: var(--accent-soft);
  transform: translateY(-1px);
}

.today-note.filled {
  border-style: solid;
  border-color: var(--border);
  background: var(--surface-2);
}

.today-note > svg {
  flex: none;
  color: var(--text-3);
}

.today-note-icon {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  flex: none;
  border-radius: 8px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.today-note-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.today-note-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--text-2);
}

.today-note-preview {
  font-size: 10.5px;
  color: var(--text-3);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.home-empty {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 10px;
}

.home-empty.compact {
  padding: 18px 10px;
}

.upcoming-body {
  display: flex;
  flex-direction: column;
}

.home-empty.empty-fill {
  flex: 1;
  flex-direction: column;
  justify-content: center;
  gap: 10px;
  text-align: center;
}

.empty-fill .empty-text {
  flex: none;
  align-items: center;
}

.empty-icon {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  flex: none;
  border-radius: 12px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.empty-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
  font-size: 10.5px;
  color: var(--text-3);
}

.empty-text b {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text);
}

.ghost-btn.small {
  height: 32px;
  padding: 0 11px;
  font-size: 11.5px;
}

.upcoming-body {
  padding: 2px 12px 12px;
}

.up-list {
  display: flex;
  flex-direction: column;
}

.up-group {
  display: flex;
  gap: 10px;
  padding: 8px 4px;
  border-bottom: 1px solid var(--border);
}

.up-group:last-child {
  border-bottom: 0;
}

.up-date {
  width: 62px;
  flex: none;
  display: flex;
  flex-direction: column;
  gap: 1px;
  padding-top: 2px;
}

.up-md {
  font-size: 12px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: var(--text-2);
}

.up-week {
  font-size: 9.5px;
  color: var(--text-3);
}

.up-tag {
  align-self: flex-start;
  margin-top: 2px;
  padding: 0 5px;
  border-radius: 999px;
  font-size: 8.5px;
  font-weight: 700;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.up-items {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.up-item {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 24px;
  padding: 3px 7px;
  border-radius: 8px;
  text-align: left;
  background: color-mix(in srgb, var(--c) 9%, transparent);
  transition: background-color 0.16s var(--ease-soft), transform 0.16s var(--ease-out);
}

.up-item:hover {
  background: color-mix(in srgb, var(--c) 18%, transparent);
  transform: translateX(1px);
}

.up-dot {
  width: 5px;
  height: 5px;
  flex: none;
  border-radius: 50%;
  background: var(--c);
}

.up-heart {
  flex: none;
  color: var(--rose);
}

.up-title {
  flex: 1;
  min-width: 0;
  font-size: 11.5px;
  font-weight: 500;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.up-status {
  flex: none;
  font-size: 9px;
  color: var(--text-3);
}

.mini-body {
  padding: 0 16px 14px;
}

.mini-week {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  margin-bottom: 4px;
  font-size: 9px;
  font-weight: 600;
  color: var(--text-3);
  text-align: center;
}

.mini-week .weekend {
  color: var(--weekend);
}

.mini-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  grid-auto-rows: 25px;
  gap: 2px;
}

.mini-cell {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 25px;
  border-radius: 8px;
  font-variant-numeric: tabular-nums;
  transition: background-color 0.15s var(--ease-soft);
}

.mini-cell:hover {
  background: var(--surface-2);
}

.mini-num {
  display: grid;
  place-items: center;
  width: 19px;
  height: 19px;
  border-radius: 50%;
  font-size: 10.5px;
  font-weight: 500;
  color: var(--text-2);
  transition: background-color 0.18s var(--ease-soft), color 0.18s var(--ease-soft),
    box-shadow 0.18s var(--ease-soft);
}

.mini-cell.weekend .mini-num {
  color: var(--weekend);
}

.mini-cell.outside {
  opacity: 0.26;
  pointer-events: none;
}

.mini-cell.today .mini-num {
  color: #fff;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  box-shadow: 0 0 0 3px var(--today-glow);
  font-weight: 700;
}

.mini-dots {
  position: absolute;
  bottom: 1px;
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  gap: 1.5px;
}

.mini-dots i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
}

.mini-heart {
  position: absolute;
  top: 1px;
  right: 2px;
  color: var(--rose);
}

.mini-note {
  position: absolute;
  top: 2px;
  left: 2px;
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--accent);
  opacity: 0.55;
}

.month-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-top: 9px;
  padding-top: 9px;
  border-top: 1px solid var(--border);
}

.stat {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.stat b {
  font-size: 17px;
  font-weight: 700;
  letter-spacing: -0.01em;
  font-variant-numeric: tabular-nums;
  color: var(--text);
}

.stat span {
  font-size: 9.5px;
  color: var(--text-3);
}

.dist {
  margin-top: 9px;
}

.dist-track {
  display: flex;
  gap: 2px;
  height: 5px;
  border-radius: 999px;
  overflow: hidden;
  background: var(--surface-3);
}

.dist-track span {
  height: 100%;
  border-radius: 999px;
  transition: width 0.4s var(--ease-out);
}

.dist-empty {
  flex: 1;
  background: var(--surface-3);
}

.dist-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  margin-top: 8px;
}

.dist-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 9.5px;
  color: var(--text-3);
}

.dist-item i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
}

.dist-item b {
  font-weight: 600;
  color: var(--text-2);
}

.dist-hint {
  margin: 8px 0 0;
  font-size: 9.5px;
  color: var(--text-3);
}

.anniv-body {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 2px 12px 12px;
}

.anniv-row {
  display: flex;
  align-items: center;
  gap: 9px;
  width: 100%;
  padding: 7px 9px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  text-align: left;
  transition: transform 0.2s var(--ease-out), border-color 0.2s var(--ease-soft),
    background-color 0.2s var(--ease-soft);
}

.anniv-row:hover {
  transform: translateY(-1px);
  border-color: var(--border-strong);
}

.anniv-row.is-today {
  border-color: color-mix(in srgb, var(--rose) 45%, var(--border));
  background: color-mix(in srgb, var(--rose-soft) 60%, var(--surface-2));
}

.anniv-icon {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  flex: none;
  border-radius: 9px;
  color: var(--rose);
  background: var(--rose-soft);
}

.anniv-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.anniv-title {
  font-size: 11.5px;
  font-weight: 600;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.anniv-meta {
  font-size: 9.5px;
  color: var(--text-3);
}

.anniv-days {
  flex: none;
  padding: 2px 7px;
  border-radius: 999px;
  font-size: 9.5px;
  font-weight: 600;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.anniv-row.is-today .anniv-days {
  color: #fff;
  background: linear-gradient(135deg, var(--rose), #fb7185);
}

.anniv-empty {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 16px 8px;
  font-size: 10.5px;
  color: var(--text-3);
}

@keyframes heroIn {
  from {
    opacity: 0;
    transform: translateY(10px);
  }
}

@keyframes panelIn {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
}

@media (max-width: 1160px) {
  .hero {
    padding: 22px 24px;
  }

  .hero-date {
    min-width: 130px;
  }

  .hero-day {
    font-size: 62px;
  }

  .home-grid {
    grid-template-columns: minmax(0, 1.4fr) minmax(300px, 1fr);
  }
}

@media (max-width: 990px) {
  .home-grid {
    grid-template-columns: 1fr;
  }

  .col-main,
  .col-side {
    grid-template-rows: auto auto;
  }

  .today-panel,
  .upcoming-panel,
  .month-panel {
    min-height: 260px;
  }

  .anniv-panel {
    min-height: 200px;
  }
}

@media (max-width: 760px) {
  .hero-date {
    display: none;
  }
}
</style>
