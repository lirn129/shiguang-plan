<script setup lang="ts">
import { computed } from 'vue'
import { Check, PencilLine, Plus } from '@lucide/vue'
import {
  addDaysKey,
  dayOf,
  monthOf,
  todayKey,
  weekdayCn,
} from '../lib/date'
import type { Todo } from '../types'
import {
  openDayNote,
  openDayTodo,
  selectDate,
  setTodoDone,
  state,
  todoColor,
  todosFor,
} from '../store/plan'

const today = todayKey()

interface WeekDay {
  key: string
  day: number
  month: number
  weekday: string
  isToday: boolean
  isWeekend: boolean
  todos: Todo[]
  note: string
}

const days = computed<WeekDay[]>(() => {
  const list: WeekDay[] = []
  for (let index = 0; index < 7; index += 1) {
    const key = addDaysKey(state.weekStart, index)
    const note = state.notes[key] ?? ''
    list.push({
      key,
      day: dayOf(key),
      month: monthOf(key),
      weekday: weekdayCn(key),
      isToday: key === today,
      isWeekend: index >= 5,
      todos: todosFor(key),
      note: note.replace(/\s+/g, ' ').trim(),
    })
  }
  return list
})

const weekTodos = computed(() => days.value.reduce((total, day) => total + day.todos.length, 0))
const weekDone = computed(() =>
  days.value.reduce((total, day) => total + day.todos.filter((todo) => todo.done).length, 0),
)
const weekNotes = computed(() => days.value.filter((day) => day.note).length)

const rangeLabel = computed(() => {
  const first = days.value[0]
  const last = days.value[6]
  return `${first.month}月${first.day}日 – ${last.month}月${last.day}日`
})

function toggleTodo(todo: Todo): void {
  void setTodoDone(todo.id, !todo.done)
}
</script>

<template>
  <section class="week-view" :class="{ 'with-panel': Boolean(state.selectedDate) }">
    <div class="week-bar">
      <div class="week-stats">
        <span>{{ rangeLabel }}</span>
        <span class="bar-dot"></span>
        <span><b>{{ weekTodos }}</b> 项待办</span>
        <span class="bar-dot"></span>
        <span><b>{{ weekDone }}</b> 已完成</span>
        <span class="bar-dot"></span>
        <span><b>{{ weekNotes }}</b> 篇记事</span>
      </div>
      <span class="week-hint">点击某一天查看详情</span>
    </div>

    <div class="week-grid">
      <article
        v-for="day in days"
        :key="day.key"
        class="week-col"
        :class="{
          today: day.isToday,
          weekend: day.isWeekend,
          selected: day.key === state.selectedDate,
        }"
        @click="selectDate(day.key)"
      >
        <header class="col-head">
          <div class="col-date">
            <span class="col-weekday">{{ day.weekday }}</span>
            <span class="col-day">{{ day.day }}</span>
            <span v-if="day.isToday" class="col-today">今天</span>
          </div>
          <button class="col-add" title="添加待办" @click.stop="openDayTodo(day.key)">
            <Plus :size="13" :stroke-width="2.4" />
          </button>
        </header>

        <div class="col-body">
          <button
            v-for="todo in day.todos"
            :key="todo.id"
            class="wk-todo"
            :class="{ done: todo.done }"
            :style="{ '--c': todoColor(todo.statusId) }"
            :title="todo.title"
            @click.stop="selectDate(day.key)"
          >
            <span
              class="wk-check"
              :class="{ checked: todo.done }"
              role="checkbox"
              :aria-checked="todo.done"
              @click.stop="toggleTodo(todo)"
            >
              <Check v-if="todo.done" :size="9" :stroke-width="3" />
            </span>
            <span class="wk-title">{{ todo.title }}</span>
            <i class="wk-dot"></i>
          </button>

          <button
            v-if="day.note"
            class="wk-note"
            title="打开当日记事"
            @click.stop="openDayNote(day.key)"
          >
            <PencilLine :size="11" :stroke-width="2" />
            <span>{{ day.note }}</span>
          </button>

          <button
            v-if="!day.todos.length && !day.note"
            class="wk-empty"
            @click.stop="openDayTodo(day.key)"
          >
            <Plus :size="12" :stroke-width="2.2" />
            添加
          </button>
        </div>
      </article>
    </div>
  </section>
</template>

<style scoped>
.week-view {
  display: flex;
  flex-direction: column;
  gap: 8px;
  height: 100%;
  animation: fadeUp 0.4s var(--ease-out) both;
  transition: padding-right 0.34s var(--ease-out);
}

.week-view.with-panel {
  padding-right: 388px;
}

.week-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  height: 26px;
  padding: 0 4px;
  font-size: 11.5px;
  color: var(--text-3);
}

.week-stats {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  white-space: nowrap;
}

.week-stats b {
  color: var(--text-2);
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.bar-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--text-3);
  opacity: 0.5;
}

.week-hint {
  flex: none;
  color: var(--text-3);
  opacity: 0.8;
}

.week-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 8px;
}

.week-col {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 9px 9px 10px;
  border-radius: 14px;
  border: 1px solid var(--border);
  background: var(--surface);
  box-shadow: var(--shadow-card);
  overflow: hidden;
  cursor: pointer;
  transition: transform 0.2s var(--ease-out), border-color 0.2s var(--ease-soft),
    box-shadow 0.24s var(--ease-soft);
}

.week-col:hover {
  border-color: var(--border-strong);
  transform: translateY(-1px);
}

.week-col.today {
  border-color: color-mix(in srgb, var(--accent) 45%, var(--border));
  box-shadow: 0 0 0 1px var(--today-glow), var(--shadow-card);
}

.week-col.selected {
  border-color: var(--accent);
  box-shadow: 0 0 0 2px var(--accent-soft), var(--shadow-card);
}

.col-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 4px;
  padding-bottom: 7px;
  border-bottom: 1px solid var(--border);
}

.col-date {
  display: flex;
  align-items: baseline;
  gap: 5px;
  min-width: 0;
}

.col-weekday {
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--text-3);
}

.weekend .col-weekday,
.weekend .col-day {
  color: var(--weekend);
}

.col-day {
  font-size: 22px;
  font-weight: 700;
  line-height: 1;
  letter-spacing: -0.03em;
  font-variant-numeric: tabular-nums;
  color: var(--text);
}

.col-today {
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.col-add {
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  flex: none;
  border-radius: 7px;
  color: var(--text-3);
  opacity: 0;
  transition: opacity 0.16s var(--ease-soft), background-color 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft);
}

.week-col:hover .col-add {
  opacity: 1;
}

.col-add:hover {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.col-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 7px;
  overflow-y: auto;
  scrollbar-width: thin;
}

.wk-todo {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 6px;
  padding: 5px 6px 5px 6px;
  border-radius: 8px;
  background: color-mix(in srgb, var(--c) 8%, transparent);
  text-align: left;
  transition: background-color 0.16s var(--ease-soft);
}

.wk-todo:hover {
  background: color-mix(in srgb, var(--c) 16%, transparent);
}

.wk-check {
  display: grid;
  place-items: center;
  width: 14px;
  height: 14px;
  flex: none;
  margin-top: 1px;
  border-radius: 5px;
  border: 1.5px solid color-mix(in srgb, var(--c) 55%, var(--border-strong));
  color: #fff;
  background: transparent;
  transition: background-color 0.18s var(--ease-soft), border-color 0.18s var(--ease-soft);
}

.wk-check:hover {
  border-color: var(--c);
}

.wk-check.checked {
  border-color: transparent;
  background: var(--c);
}

.wk-title {
  flex: 1;
  min-width: 0;
  font-size: 11.5px;
  font-weight: 500;
  line-height: 1.4;
  color: var(--text);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
}

.wk-todo.done .wk-title {
  color: var(--text-3);
  text-decoration: line-through;
}

.wk-dot {
  position: absolute;
  top: 8px;
  right: 5px;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: var(--c);
  opacity: 0.75;
}

.wk-note {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  padding: 5px 6px;
  border-radius: 8px;
  border: 1px dashed var(--border-strong);
  font-size: 11px;
  line-height: 1.45;
  color: var(--text-2);
  text-align: left;
  transition: border-color 0.16s var(--ease-soft), background-color 0.16s var(--ease-soft);
}

.wk-note svg {
  flex: none;
  margin-top: 1px;
  color: var(--accent-text);
}

.wk-note span {
  flex: 1;
  min-width: 0;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
}

.wk-note:hover {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.wk-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 3px;
  min-height: 40px;
  border-radius: 8px;
  border: 1px dashed transparent;
  font-size: 11px;
  color: var(--text-3);
  opacity: 0;
  transition: opacity 0.16s var(--ease-soft), border-color 0.16s var(--ease-soft);
}

.week-col:hover .wk-empty {
  opacity: 1;
  border-color: var(--border-strong);
}

.wk-empty:hover {
  color: var(--accent-text);
  border-color: var(--accent);
  background: var(--accent-soft);
}

@media (max-width: 1100px) {
  .week-bar {
    font-size: 10.5px;
  }

  .week-hint {
    display: none;
  }
}
</style>
