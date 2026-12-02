<script setup lang="ts">
import { computed } from 'vue'
import { Heart, PencilLine, Plus } from '@lucide/vue'
import {
  monthGrid,
  monthOf,
  todayKey,
  WEEKDAYS_MON,
  yearOf,
  type DayCell,
} from '../lib/date'
import { buildOccurrenceMap, type Occurrence } from '../lib/occurrence'
import {
  editEvent,
  eventColor,
  newEventForDate,
  selectDate,
  state,
} from '../store/plan'

interface DayView extends DayCell {
  occs: Occurrence[]
  anniversary: boolean
  note: boolean
}

const today = todayKey()
const occurrenceMap = computed(() => buildOccurrenceMap(state.events, state.year))

const cells = computed<DayView[]>(() =>
  monthGrid(state.year, state.month).map((cell) => {
    const occs = occurrenceMap.value.get(cell.key) ?? []
    return {
      ...cell,
      occs,
      anniversary: occs.some((item) => item.anniversary),
      note: Boolean(state.notes[cell.key]?.trim()),
    }
  }),
)

const monthOccurrences = computed(() =>
  cells.value
    .filter((cell) => cell.inMonth)
    .reduce((total, cell) => total + cell.occs.length, 0),
)

function cellTitle(cell: DayView): string {
  const date = `${yearOf(cell.key)}年${monthOf(cell.key)}月${cell.day}日`
  const parts = [date]
  if (cell.occs.length) parts.push(`${cell.occs.length} 项安排`)
  if (cell.note) parts.push('有记事')
  return parts.join(' · ')
}

function visibleChips(cell: DayView): Occurrence[] {
  return cell.occs.slice(0, 3)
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
      <span class="summary">{{ monthOccurrences }} 项安排</span>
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
        role="button"
        tabindex="0"
        :title="cellTitle(cell)"
        @click="selectDate(cell.key)"
        @keydown.enter.prevent="selectDate(cell.key)"
        @keydown.space.prevent="selectDate(cell.key)"
      >
        <div class="cell-head">
          <span class="date-num">{{ cell.day }}</span>
          <span v-if="cell.key === today" class="today-chip">今天</span>
          <Heart
            v-if="cell.inMonth && cell.anniversary"
            class="anniv-mark"
            :size="11"
            fill="currentColor"
            :stroke-width="0"
          />
          <PencilLine
            v-if="cell.inMonth && cell.note"
            class="note-mark"
            :size="10"
            :stroke-width="1.9"
          />
          <button
            class="quick-add"
            title="添加日程"
            @click.stop="newEventForDate(cell.key)"
          >
            <Plus :size="13" :stroke-width="2.4" />
          </button>
        </div>

        <div v-if="cell.occs.length" class="chips">
          <button
            v-for="(occ, chipIndex) in visibleChips(cell)"
            :key="`${occ.event.id}-${chipIndex}`"
            class="chip"
            :class="{ anniversary: occ.anniversary }"
            :style="{ '--chip': eventColor(occ.event) }"
            @click.stop="editEvent(occ.event)"
          >
            <span class="chip-bar"></span>
            <Heart
              v-if="occ.anniversary"
              class="chip-heart"
              :size="10"
              fill="currentColor"
              :stroke-width="0"
            />
            <span class="chip-title">{{ occ.event.title }}</span>
            <span v-if="!occ.isStart" class="chip-cont">···</span>
          </button>
          <span v-if="cell.occs.length > 3" class="chip-more">
            +{{ cell.occs.length - 3 }} 项
          </span>
        </div>

        <span v-else class="empty-hint">空闲</span>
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
  font-size: 11px;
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
  font-size: 10px;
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
  transition: transform 0.2s var(--ease-out), border-color 0.2s var(--ease-soft),
    box-shadow 0.24s var(--ease-soft), background-color 0.24s var(--ease-soft);
}

.day-cell:hover {
  transform: translateY(-1px);
  border-color: var(--border-strong);
  box-shadow: var(--shadow-float);
}

.day-cell.outside {
  opacity: 0.4;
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
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.anniv-mark {
  color: var(--rose);
  opacity: 0.85;
}

.note-mark {
  color: var(--text-3);
  opacity: 0.8;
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
  font-size: 11px;
  line-height: 1.2;
  text-align: left;
  overflow: hidden;
  animation: chipIn 0.28s var(--ease-out) both;
  transition: background-color 0.16s var(--ease-soft), transform 0.16s var(--ease-out);
}

.chip:hover {
  background: color-mix(in srgb, var(--chip) 24%, transparent);
  transform: translateX(1px);
}

.chip.anniversary {
  background: var(--rose-soft);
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

.chip-heart {
  flex: none;
  color: var(--rose);
}

.chip-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
}

.chip-cont {
  flex: none;
  font-size: 8px;
  letter-spacing: -0.05em;
  color: var(--text-3);
}

.chip-more {
  padding-left: 8px;
  font-size: 9.5px;
  color: var(--text-3);
}

.empty-hint {
  margin-top: 6px;
  padding-left: 3px;
  font-size: 10px;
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
    font-size: 10px;
    padding-left: 9px;
  }

  .date-num {
    font-size: 12px;
    min-width: 19px;
    height: 19px;
  }
}
</style>
