<script setup lang="ts">
import { computed } from 'vue'
import { Check, PencilLine, Plus } from '@lucide/vue'
import {
  monthGrid,
  monthOf,
  todayKey,
  WEEKDAYS_MON,
  yearOf,
  type DayCell,
} from '../lib/date'
import type { Todo } from '../types'
import { openDayNote, openDayTodo, state, todoColor, todosFor } from '../store/plan'

interface DayView extends DayCell {
  todos: Todo[]
  note: boolean
  noteText: string
}

const today = todayKey()

const cells = computed<DayView[]>(() =>
  monthGrid(state.year, state.month).map((cell) => {
    const noteText = state.notes[cell.key]?.trim() ?? ''
    return {
      ...cell,
      todos: todosFor(cell.key),
      note: Boolean(noteText),
      noteText,
    }
  }),
)

const monthTodos = computed(() => cells.value.reduce((total, cell) => total + cell.todos.length, 0))

function cellTitle(cell: DayView): string {
  const date = `${yearOf(cell.key)}年${monthOf(cell.key)}月${cell.day}日`
  const parts = [date]
  if (cell.todos.length) parts.push(`${cell.todos.length} 项待办`)
  if (cell.note) {
    const summary = noteSummary(cell)
    parts.push(`记事：${summary.length > 50 ? `${summary.slice(0, 50)}…` : summary}`)
  }
  return parts.join(' · ')
}

function visibleTodos(cell: DayView): Todo[] {
  return cell.todos.slice(0, 3)
}

function noteSummary(cell: DayView): string {
  return cell.noteText.replace(/\s+/g, ' ')
}
</script>

<template>
  <section class="month-view" :class="{ 'with-panel': Boolean(state.selectedDate) }">
    <div class="week-head">
      <span
        v-for="(weekday, index) in WEEKDAYS_MON"
        :key="weekday"
        class="weekday"
        :class="{ weekend: index >= 5 }"
      >
        {{ weekday }}
      </span>
      <span class="summary">{{ monthTodos }} 项待办</span>
    </div>

    <div class="month-grid">
      <div
        v-for="cell in cells"
        :key="cell.key"
        class="day-cell"
        :class="{
          outside: !cell.inMonth,
          weekend: cell.weekend,
          today: cell.key === today,
          selected: cell.key === state.selectedDate,
        }"
        :role="cell.inMonth ? 'button' : undefined"
        :tabindex="cell.inMonth ? 0 : -1"
        :aria-hidden="!cell.inMonth"
        :title="cell.inMonth ? cellTitle(cell) : undefined"
        @click="cell.inMonth && openDayTodo(cell.key)"
        @keydown.enter.prevent="cell.inMonth && openDayTodo(cell.key)"
        @keydown.space.prevent="cell.inMonth && openDayTodo(cell.key)"
      >
        <div class="cell-head">
          <span class="date-num">{{ cell.day }}</span>
          <span v-if="cell.key === today" class="today-chip">今天</span>
          <button
            v-if="cell.inMonth && cell.note"
            class="note-mark"
            title="打开当日记事"
            @click.stop="openDayNote(cell.key)"
          >
            <PencilLine :size="11" :stroke-width="1.9" />
          </button>
          <button
            v-if="cell.inMonth"
            class="quick-add"
            title="添加待办"
            @click.stop="openDayTodo(cell.key)"
          >
            <Plus :size="13" :stroke-width="2.4" />
          </button>
        </div>

        <div v-if="cell.inMonth && cell.todos.length" class="chips">
          <button
            v-for="todo in visibleTodos(cell)"
            :key="todo.id"
            class="chip"
            :class="{ done: todo.done }"
            :style="{ '--chip': todoColor(todo.statusId) }"
            @click.stop="openDayTodo(cell.key)"
          >
            <span class="chip-bar"></span>
            <span class="chip-check" :class="{ checked: todo.done }">
              <Check v-if="todo.done" :size="8" :stroke-width="3" />
            </span>
            <span class="chip-title">{{ todo.title }}</span>
          </button>
          <span v-if="cell.todos.length > 3" class="chip-more">
            +{{ cell.todos.length - 3 }} 项
          </span>
        </div>

        <button
          v-else-if="cell.inMonth && cell.note"
          class="note-preview"
          :title="noteSummary(cell)"
          @click.stop="openDayNote(cell.key)"
        >
          <PencilLine class="note-preview-icon" :size="11" :stroke-width="1.9" />
          <span class="note-preview-text">{{ noteSummary(cell) }}</span>
        </button>

        <span v-else-if="cell.inMonth" class="empty-hint">空闲</span>
      </div>
    </div>
  </section>
</template>

<style scoped>
.month-view {
  display: flex;
  flex-direction: column;
  gap: 5px;
  height: 100%;
  animation: fadeUp 0.4s var(--ease-out) both;
  transition: padding-right 0.34s var(--ease-out);
}

.month-view.with-panel {
  padding-right: 388px;
}

.week-head {
  position: relative;
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 6px;
  padding: 0 2px;
  height: 26px;
  align-items: center;
}

.weekday {
  padding-left: 10px;
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
  color: var(--text-3);
}

.weekday.weekend {
  color: var(--weekend);
}

.summary {
  position: absolute;
  right: 6px;
  top: 50%;
  transform: translateY(-50%);
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-3);
  background: var(--surface-2);
}

.month-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  grid-template-rows: repeat(6, minmax(0, 1fr));
  gap: 6px;
}

.day-cell {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 6px 7px 5px;
  border-radius: 13px;
  border: 1px solid var(--border);
  background: var(--surface);
  box-shadow: var(--shadow-card);
  overflow: hidden;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.day-cell:hover {
  border-color: var(--border-strong);
  background: var(--surface-2);
}

.day-cell.outside {
  opacity: 0.4;
  pointer-events: none;
  cursor: default;
  background: transparent;
  border-color: transparent;
  box-shadow: none;
}

.day-cell.today {
  border-color: color-mix(in srgb, var(--accent) 55%, var(--border));
  background: linear-gradient(
    160deg,
    color-mix(in srgb, var(--accent) 8%, var(--surface)) 0%,
    var(--surface) 55%
  );
}

.day-cell.selected {
  border-color: var(--accent);
  box-shadow: 0 0 0 1px var(--accent), var(--shadow-float);
}

.cell-head {
  display: flex;
  align-items: center;
  gap: 5px;
  min-height: 21px;
}

.date-num {
  display: grid;
  place-items: center;
  min-width: 21px;
  height: 21px;
  padding: 0 2px;
  border-radius: 7px;
  font-size: 13px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: var(--text);
  transition: color 0.2s var(--ease-soft), background-color 0.2s var(--ease-soft);
}

.weekend .date-num {
  color: var(--text-2);
}

.outside .date-num {
  color: var(--text-3);
}

.today .date-num {
  color: #fff;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  box-shadow: 0 0 0 3px var(--today-glow);
}

.today-chip {
  white-space: nowrap;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.note-mark {
  display: grid;
  place-items: center;
  width: 20px;
  height: 20px;
  flex: none;
  border-radius: 6px;
  color: var(--text-3);
  transition: color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.note-mark:hover {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.quick-add {
  display: grid;
  place-items: center;
  width: 21px;
  height: 21px;
  margin-left: auto;
  border-radius: 7px;
  color: var(--text-3);
  background: var(--surface-2);
  opacity: 0;
  transform: scale(0.85);
  transition: opacity 0.18s var(--ease-soft), transform 0.2s var(--ease-out),
    color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.day-cell:hover .quick-add {
  opacity: 1;
  transform: scale(1);
}

.quick-add:hover {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.chips {
  display: flex;
  flex-direction: column;
  gap: 3px;
  margin-top: 4px;
  min-height: 0;
  overflow: hidden;
}

.chip {
  position: relative;
  display: flex;
  align-items: center;
  gap: 5px;
  min-height: 20px;
  padding: 2px 6px 2px 10px;
  border-radius: 7px;
  background: color-mix(in srgb, var(--chip) 13%, transparent);
  color: var(--text);
  font-size: 12px;
  line-height: 1.2;
  text-align: left;
  overflow: hidden;
  animation: chipIn 0.28s var(--ease-out) both;
  transition: background-color 0.16s var(--ease-soft);
}

.chip:hover {
  background: color-mix(in srgb, var(--chip) 24%, transparent);
}

.chip-bar {
  position: absolute;
  left: 3px;
  top: 4px;
  bottom: 4px;
  width: 3px;
  border-radius: 999px;
  background: var(--chip);
}

.chip-check {
  display: grid;
  place-items: center;
  width: 12px;
  height: 12px;
  flex: none;
  border-radius: 4px;
  border: 1.3px solid color-mix(in srgb, var(--chip) 55%, var(--border));
  color: #fff;
}

.chip-check.checked {
  border-color: transparent;
  background: var(--chip);
}

.chip-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
}

.chip.done .chip-title {
  color: var(--text-3);
  text-decoration: line-through;
}

.chip-more {
  padding-left: 8px;
  font-size: 11px;
  color: var(--text-3);
}

.note-preview {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 4px;
  padding: 4px 6px;
  min-height: 0;
  border-radius: 7px;
  background: var(--accent-soft);
  color: var(--text-2);
  font-size: 11.5px;
  line-height: 1.35;
  text-align: left;
  overflow: hidden;
  transition: background-color 0.16s var(--ease-soft), color 0.16s var(--ease-soft);
}

.note-preview:hover {
  color: var(--text);
  background: color-mix(in srgb, var(--accent) 18%, transparent);
}

.note-preview-icon {
  flex: none;
  margin-top: 1px;
  color: var(--accent-text);
}

.note-preview-text {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-width: 0;
  word-break: break-word;
}

.empty-hint {
  margin-top: 6px;
  padding-left: 3px;
  font-size: 11px;
  color: var(--text-3);
  opacity: 0;
  transition: opacity 0.2s var(--ease-soft);
}

.day-cell:hover .empty-hint {
  opacity: 0.55;
}

@keyframes chipIn {
  from {
    opacity: 0;
    transform: translateY(3px);
  }
}

@keyframes fadeUp {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
}

@media (max-width: 980px) {
  .month-view.with-panel {
    padding-right: 0;
  }
}

@media (max-width: 760px) {
  .month-grid {
    gap: 4px;
  }

  .day-cell {
    padding: 4px 5px;
    border-radius: 10px;
  }

  .chip {
    font-size: 11px;
    padding-left: 9px;
  }

  .note-preview {
    padding: 3px 5px;
    font-size: 11px;
  }

  .date-num {
    font-size: 12px;
    min-width: 19px;
    height: 19px;
  }
}
</style>
