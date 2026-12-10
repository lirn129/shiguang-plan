<script setup lang="ts">
import { computed } from 'vue'
import {
  ArrowRight,
  CalendarDays,
  CalendarRange,
  Check,
  Coffee,
  ListTodo,
  PencilLine,
  Plus,
  Sparkles,
} from '@lucide/vue'
import {
  addDaysKey,
  dayOf,
  diffDays,
  monthGrid,
  monthOf,
  pad2,
  todayKey,
  weekdayCn,
  yearOf,
  WEEKDAYS_MON,
  type DayCell,
} from '../lib/date'
import type { Todo } from '../types'
import {
  openDayNote,
  openDayTodo,
  openMonth,
  setTodoDone,
  setView,
  state,
  statusById,
  todoColor,
  todosFor,
} from '../store/plan'

const today = todayKey()
const currentYear = yearOf(today)
const currentMonth = monthOf(today)
const currentDay = dayOf(today)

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

const todayTodos = computed(() => todosFor(today))
const completedToday = computed(() => todayTodos.value.filter((todo) => todo.done).length)
const remainingToday = computed(() => todayTodos.value.filter((todo) => !todo.done).length)
const todayNote = computed(() => state.notes[today] ?? '')

const todayNotePreview = computed(() => {
  const text = todayNote.value.trim()
  if (!text) return ''
  return text
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean)
    .slice(0, 4)
    .join('\n')
})

// 待办越多，记事预览留的行数越少，避免把面板撑太满
const notePreviewLines = computed(() => {
  const count = todayTodos.value.length
  if (count === 0) return 4
  if (count <= 2) return 3
  return 2
})

const hasTodayContent = computed(
  () => todayTodos.value.length > 0 || todayNote.value.trim().length > 0,
)

const monthTodos = computed(() =>
  state.todos.filter(
    (todo) => yearOf(todo.date) === currentYear && monthOf(todo.date) === currentMonth,
  ),
)
const monthTotal = computed(() => monthTodos.value.length)
const monthDone = computed(() => monthTodos.value.filter((todo) => todo.done).length)
const monthNoteDays = computed(
  () =>
    Object.entries(state.notes).filter(
      ([date, content]) =>
        yearOf(date) === currentYear &&
        monthOf(date) === currentMonth &&
        content.trim().length > 0,
    ).length,
)

interface StatusCount {
  id: number
  name: string
  color: string
  count: number
}

const distribution = computed<StatusCount[]>(() => {
  const counts = new Map<number | null, number>()
  for (const todo of monthTodos.value) {
    counts.set(todo.statusId, (counts.get(todo.statusId) ?? 0) + 1)
  }
  const items: StatusCount[] = []
  for (const status of state.statuses) {
    const count = counts.get(status.id) ?? 0
    if (count) items.push({ id: status.id, name: status.name, color: status.color, count })
  }
  const unclassified = counts.get(null) ?? 0
  if (unclassified) items.push({ id: -1, name: '无状态', color: '#94a3b8', count: unclassified })
  return items
})

const distributionTotal = computed(() =>
  distribution.value.reduce((total, item) => total + item.count, 0),
)

function percent(count: number): number {
  return distributionTotal.value ? (count / distributionTotal.value) * 100 : 0
}

interface HomeDay extends DayCell {
  todos: Todo[]
  note: boolean
}

const monthCells = computed<HomeDay[]>(() => {
  const cells = monthGrid(currentYear, currentMonth).map((cell) => ({
    ...cell,
    todos: todosFor(cell.key),
    note: Boolean(state.notes[cell.key]?.trim()),
  }))
  const lastInMonth = cells.reduce((last, cell, index) => (cell.inMonth ? index : last), 0)
  const weeks = Math.ceil((lastInMonth + 1) / 7)
  return cells.slice(0, weeks * 7)
})

interface UpcomingGroup {
  key: string
  day: number
  month: number
  weekday: string
  isTomorrow: boolean
  items: Todo[]
}

const upcomingGroups = computed<UpcomingGroup[]>(() => {
  const groups: UpcomingGroup[] = []
  for (let offset = 1; offset <= 14; offset += 1) {
    const key = addDaysKey(today, offset)
    const items = todosFor(key).filter((todo) => !todo.done)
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

interface RecentNote {
  date: string
  snippet: string
}

const recentNotes = computed<RecentNote[]>(() =>
  Object.entries(state.notes)
    .filter(([, content]) => content.trim().length > 0)
    .sort(([a], [b]) => b.localeCompare(a))
    .slice(0, 5)
    .map(([date, content]) => ({
      date,
      snippet: content.replace(/\s+/g, ' ').trim(),
    })),
)

function statusName(todo: Todo): string {
  return statusById(todo.statusId)?.name ?? ''
}

function toggleToday(todo: Todo): void {
  void setTodoDone(todo.id, !todo.done)
}

function openCurrentMonth(): void {
  openMonth(currentYear, currentMonth)
}

function openYearView(): void {
  state.year = currentYear
  state.month = currentMonth
  setView('year')
}

function openTodayTodo(): void {
  openDayTodo(today)
}

function openTodayNote(): void {
  openDayNote(today)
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
            今天 <b>{{ todayTodos.length }}</b> 项待办
            <span class="dot"></span>
            已完成 <b>{{ completedToday }}</b> 项
            <span class="dot"></span>
            本月 <b>{{ monthTotal }}</b> 项
          </p>
          <div class="hero-actions">
            <button class="primary-btn" @click="openTodayTodo">
              <ListTodo :size="16" :stroke-width="2.1" />
              新建待办
            </button>
            <button class="ghost-btn" @click="openTodayNote">
              <PencilLine :size="16" :stroke-width="1.9" />
              新建记事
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
        <div class="col-main" :class="{ 'has-today': hasTodayContent }">
          <section class="panel today-panel">
            <header class="panel-head">
              <div class="panel-title">
                今日待办
                <span class="panel-badge">{{ todayTodos.length }}</span>
                <span v-if="remainingToday" class="panel-hint">{{ remainingToday }} 项未完成</span>
              </div>
              <button class="panel-link" @click="openTodayTodo">
                <Plus :size="12" :stroke-width="2.6" />
                添加
              </button>
            </header>
            <div class="panel-body today-body">
              <div v-if="todayTodos.length" class="today-list">
                <div
                  v-for="todo in todayTodos"
                  :key="todo.id"
                  class="today-todo"
                  :class="{ done: todo.done }"
                  :style="{ '--c': todoColor(todo.statusId) }"
                >
                  <button
                    class="today-check"
                    :class="{ checked: todo.done }"
                    :title="todo.done ? '标记为未完成' : '标记完成'"
                    @click.stop="toggleToday(todo)"
                  >
                    <Check v-if="todo.done" :size="11" :stroke-width="3" />
                  </button>
                  <button class="today-todo-main" @click="openTodayTodo">
                    <span class="today-todo-title">{{ todo.title }}</span>
                    <span v-if="statusName(todo)" class="today-todo-status">
                      {{ statusName(todo) }}
                    </span>
                  </button>
                </div>
              </div>
              <div v-else class="home-empty">
                <div class="empty-icon"><ListTodo :size="18" :stroke-width="1.7" /></div>
                <div class="empty-text">
                  <b>今天还没有待办</b>
                  <span>把想做的事，写进今天。</span>
                </div>
                <button class="ghost-btn small" @click="openTodayTodo">
                  <Plus :size="14" :stroke-width="2.4" />
                  添加待办
                </button>
              </div>

              <button
                class="today-note"
                :class="{ filled: Boolean(todayNote) }"
                @click="openTodayNote"
              >
                <span class="today-note-icon">
                  <PencilLine :size="13" :stroke-width="2" />
                </span>
                <span class="today-note-main">
                  <span class="today-note-label">
                    {{ todayNote ? '今日记事' : '写今日记事' }}
                  </span>
                  <span class="today-note-preview" :style="{ '--note-lines': notePreviewLines }">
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
                近期待办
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
                      v-for="todo in group.items"
                      :key="todo.id"
                      class="up-item"
                      :style="{ '--c': todoColor(todo.statusId) }"
                      @click="openDayTodo(group.key)"
                    >
                      <i class="up-dot"></i>
                      <span class="up-title">{{ todo.title }}</span>
                      <span v-if="statusName(todo)" class="up-status">
                        {{ statusName(todo) }}
                      </span>
                    </button>
                  </div>
                </div>
              </div>
              <div v-else class="home-empty compact empty-fill">
                <div class="empty-icon"><Coffee :size="18" :stroke-width="1.7" /></div>
                <div class="empty-text">
                  <b>接下来没有待办</b>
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
                  :disabled="!cell.inMonth"
                  :aria-hidden="!cell.inMonth"
                  @click="cell.inMonth && openDayTodo(cell.key)"
                >
                  <span class="mini-num">{{ cell.day }}</span>
                  <span v-if="cell.inMonth && cell.todos.length" class="mini-dots">
                    <i
                      v-for="todo in cell.todos.slice(0, 3)"
                      :key="todo.id"
                      :class="{ done: todo.done }"
                      :style="{ background: todoColor(todo.statusId) }"
                    ></i>
                  </span>
                  <span v-if="cell.inMonth && cell.note" class="mini-note"></span>
                </button>
              </div>

              <div class="month-stats">
                <div class="stat">
                  <b>{{ monthTotal }}</b>
                  <span>本月待办</span>
                </div>
                <div class="stat">
                  <b>{{ monthDone }}</b>
                  <span>已完成</span>
                </div>
                <div class="stat">
                  <b>{{ monthNoteDays }}</b>
                  <span>有记事</span>
                </div>
              </div>

              <div class="dist">
                <div class="dist-track">
                  <span
                    v-for="item in distribution"
                    :key="item.id"
                    :style="{ width: `${percent(item.count)}%`, background: item.color }"
                  ></span>
                  <span v-if="!distribution.length" class="dist-empty"></span>
                </div>
                <div v-if="distribution.length" class="dist-legend">
                  <span v-for="item in distribution" :key="item.id" class="dist-item">
                    <i :style="{ background: item.color }"></i>
                    {{ item.name }}
                    <b>{{ item.count }}</b>
                  </span>
                </div>
                <p v-else class="dist-hint">本月还没有待办，点击任意日期开始记录。</p>
              </div>
            </div>
          </section>

          <section class="panel notes-panel">
            <header class="panel-head">
              <div class="panel-title">
                <PencilLine :size="13" :stroke-width="2.1" />
                最近记事
              </div>
              <span class="panel-hint">{{ recentNotes.length }} 篇</span>
            </header>
            <div class="panel-body notes-body">
              <button
                v-for="item in recentNotes"
                :key="item.date"
                class="note-item"
                @click="openDayNote(item.date)"
              >
                <span class="note-icon"><PencilLine :size="12" :stroke-width="2" /></span>
                <span class="note-main">
                  <span class="note-date">
                    {{ monthOf(item.date) }}月{{ dayOf(item.date) }}日 · {{ weekdayCn(item.date) }}
                  </span>
                  <span class="note-snippet">{{ item.snippet }}</span>
                </span>
              </button>
              <div v-if="!recentNotes.length" class="notes-empty">
                <PencilLine :size="16" :stroke-width="1.5" />
                <span>还没有记事，写下今天的第一句吧。</span>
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
  font-size: 11.5px;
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
  font-size: 12px;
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
  font-size: 11.5px;
  color: var(--text-2);
}

.hero-date-meta span:last-child {
  font-size: 11px;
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

.col-main.has-today {
  grid-template-rows: minmax(0, 1.15fr) minmax(0, 1fr);
}

.col-side {
  grid-template-rows: max-content minmax(150px, 1fr);
}

.panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  border-radius: 20px;
  border: 1px solid var(--border);
  background: color-mix(in srgb, var(--surface-solid) 94%, transparent);
  box-shadow: var(--shadow-card);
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
  font-size: 11px;
  font-weight: 600;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.panel-hint {
  font-size: 11px;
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
  font-size: 11.5px;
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

.today-panel {
  max-height: 252px;
}

.col-main.has-today .today-panel {
  max-height: none;
}

.today-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.today-todo {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  padding: 7px 8px 7px 10px;
  border-radius: 10px;
  transition: background-color 0.16s var(--ease-soft);
}

.today-todo:hover {
  background: var(--surface-2);
}

.today-check {
  display: grid;
  place-items: center;
  width: 18px;
  height: 18px;
  flex: none;
  border-radius: 6px;
  border: 1.5px solid var(--border-strong);
  color: #fff;
  background: transparent;
  transition: background-color 0.18s var(--ease-soft), border-color 0.18s var(--ease-soft),
    transform 0.18s var(--ease-out);
}

.today-check:hover {
  border-color: var(--accent);
  transform: scale(1.06);
}

.today-check.checked {
  border-color: transparent;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
}

.today-todo-main {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  text-align: left;
}

.today-todo-title {
  flex: 1;
  min-width: 0;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
  font-size: 13px;
  font-weight: 500;
  line-height: 1.4;
  color: var(--text);
}

.today-todo.done .today-todo-title {
  color: var(--text-3);
  text-decoration: line-through;
}

.today-todo-status {
  flex: none;
  margin-top: 1px;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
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
  transition: border-color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.today-note:hover {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.today-note.filled {
  align-items: flex-start;
  border-style: solid;
  border-color: var(--border);
  background: var(--surface-2);
}

.today-note > svg {
  flex: none;
  align-self: center;
  color: var(--text-3);
}

.today-note.filled .today-note-icon {
  margin-top: 1px;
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
  font-size: 11.5px;
  font-weight: 600;
  color: var(--text-2);
}

.today-note-preview {
  font-size: 11.5px;
  color: var(--text-3);
  white-space: pre-line;
  display: -webkit-box;
  -webkit-line-clamp: var(--note-lines, 3);
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
  line-height: 1.5;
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
  font-size: 11.5px;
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
  font-size: 12px;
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
  font-size: 11px;
  color: var(--text-3);
}

.up-tag {
  align-self: flex-start;
  margin-top: 2px;
  padding: 0 5px;
  border-radius: 999px;
  font-size: 11px;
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
  transition: background-color 0.16s var(--ease-soft);
}

.up-item:hover {
  background: color-mix(in srgb, var(--c) 18%, transparent);
}

.up-dot {
  width: 5px;
  height: 5px;
  flex: none;
  border-radius: 50%;
  background: var(--c);
}

.up-title {
  flex: 1;
  min-width: 0;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
  font-size: 12px;
  font-weight: 500;
  line-height: 1.4;
  color: var(--text);
}

.up-status {
  flex: none;
  font-size: 11px;
  color: var(--text-3);
}

.mini-body {
  padding: 0 16px 14px;
}

.mini-week {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  margin-bottom: 4px;
  font-size: 11px;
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
  font-size: 11.5px;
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

.mini-dots i.done {
  opacity: 0.35;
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
  font-size: 11px;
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
  font-size: 11px;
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
  font-size: 11px;
  color: var(--text-3);
}

.notes-body {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 2px 12px 12px;
}

.note-item {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  width: 100%;
  padding: 8px 9px;
  border-radius: 11px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  text-align: left;
  transition: border-color 0.2s var(--ease-soft), background-color 0.2s var(--ease-soft);
}

.note-item:hover {
  border-color: var(--border-strong);
  background: var(--surface-3);
}

.note-icon {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  flex: none;
  border-radius: 9px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.note-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.note-date {
  font-size: 11px;
  color: var(--text-3);
}

.note-snippet {
  font-size: 12px;
  color: var(--text-2);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
  line-height: 1.45;
}

.notes-empty {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 16px 8px;
  font-size: 11.5px;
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
    padding: 19px 24px;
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

  .notes-panel {
    min-height: 220px;
  }
}

@media (max-width: 760px) {
  .hero-date {
    display: none;
  }
}
</style>
