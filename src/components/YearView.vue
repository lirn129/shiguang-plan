<script setup lang="ts">
import { computed } from 'vue'
import { Heart } from '@lucide/vue'
import {
  monthGrid,
  monthOf,
  todayKey,
  WEEKDAYS_MON,
  yearOf,
  type DayCell,
} from '../lib/date'
import { buildOccurrenceMap, type Occurrence } from '../lib/occurrence'
import { eventColor, openDate, openMonth, state } from '../store/plan'

const MONTHS = Array.from({ length: 12 }, (_, index) => index + 1)

interface MiniDay extends DayCell {
  occs: Occurrence[]
  anniversary: boolean
  note: boolean
}

interface MiniMonth {
  month: number
  cells: MiniDay[]
  count: number
}

const today = todayKey()
const todayYear = Number(today.slice(0, 4))
const todayMonth = Number(today.slice(5, 7))

const occurrenceMap = computed(() => buildOccurrenceMap(state.events, state.year))

const months = computed<MiniMonth[]>(() =>
  MONTHS.map((month) => {
    const cells = monthGrid(state.year, month).map((cell) => {
      const occs = occurrenceMap.value.get(cell.key) ?? []
      return {
        ...cell,
        occs,
        anniversary: occs.some((item) => item.anniversary),
        note: Boolean(state.notes[cell.key]?.trim()),
      }
    })
    const count = cells
      .filter((cell) => cell.inMonth)
      .reduce((total, cell) => total + cell.occs.length, 0)
    return { month, cells, count }
  }),
)

function isCurrentMonth(month: number): boolean {
  return state.year === todayYear && month === todayMonth
}

function dotsFor(cell: MiniDay): Occurrence[] {
  return cell.occs.slice(0, 4)
}

function cellTitle(cell: MiniDay): string {
  const date = `${yearOf(cell.key)}年${monthOf(cell.key)}月${cell.day}日`
  const parts = [date]
  if (cell.occs.length) parts.push(`${cell.occs.length} 项`)
  if (cell.note) parts.push('有记事')
  return parts.join(' · ')
}
</script>

<template>
  <section class="year-view">
    <div class="year-grid">
      <article
        v-for="(item, index) in months"
        :key="item.month"
        class="month-card"
        :class="{ current: isCurrentMonth(item.month) }"
        :style="{ animationDelay: `${index * 22}ms` }"
      >
        <header class="month-head">
          <button class="month-name" @click="openMonth(state.year, item.month)">
            <span class="m-num">{{ item.month }}</span>
            <span class="m-unit">月</span>
          </button>
          <span v-if="item.count" class="month-count">{{ item.count }} 项</span>
        </header>

        <div class="week-row">
          <span v-for="weekday in WEEKDAYS_MON" :key="weekday">{{ weekday }}</span>
        </div>

        <div class="mini-grid">
          <button
            v-for="cell in item.cells"
            :key="cell.key"
            type="button"
            class="mini-day"
            :class="{
              outside: !cell.inMonth,
              weekend: cell.weekend,
              today: cell.key === today,
              selected: cell.key === state.selectedDate,
            }"
            :title="cellTitle(cell)"
            @click="openDate(cell.key)"
          >
            <span class="d-num">{{ cell.day }}</span>
            <span v-if="cell.inMonth && cell.occs.length" class="dots">
              <i
                v-for="(occ, dotIndex) in dotsFor(cell)"
                :key="dotIndex"
                :style="{ background: eventColor(occ.event) }"
              ></i>
              <em v-if="cell.occs.length > 4" class="dot-more">+</em>
            </span>
            <Heart
              v-if="cell.inMonth && cell.anniversary"
              class="mini-heart"
              :size="7"
              fill="currentColor"
              :stroke-width="0"
            />
            <span v-if="cell.inMonth && cell.note" class="mini-note"></span>
          </button>
        </div>
      </article>
    </div>

    <footer class="year-foot">
      <span class="foot-label">状态</span>
      <span v-for="status in state.statuses" :key="status.id" class="legend-item">
        <i :style="{ background: status.color }" />
        {{ status.name }}
      </span>
      <span class="legend-item anniversary">
        <Heart :size="10" fill="currentColor" :stroke-width="0" />
        纪念日
      </span>
      <span class="foot-hint">点击日期可放大到月视图</span>
    </footer>
  </section>
</template>

<style scoped>
.year-view {
  display: flex;
  flex-direction: column;
  gap: 11px;
  height: 100%;
  animation: fadeUp 0.4s var(--ease-out) both;
}

.year-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  grid-template-rows: repeat(3, minmax(0, 1fr));
  gap: 11px;
}

.month-card {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: clamp(7px, 1vh, 11px) clamp(9px, 1.1vw, 13px);
  border-radius: 17px;
  border: 1px solid var(--border);
  background: var(--surface);
  box-shadow: var(--shadow-card);
  backdrop-filter: blur(12px);
  animation: cardIn 0.5s var(--ease-out) both;
  transition: transform 0.28s var(--ease-out), box-shadow 0.28s var(--ease-soft),
    border-color 0.28s var(--ease-soft), background-color 0.28s var(--ease-soft);
}

.month-card::after {
  content: "";
  position: absolute;
  inset: 0;
  border-radius: inherit;
  pointer-events: none;
  background: radial-gradient(
    120% 80% at 50% -20%,
    var(--accent-soft) 0%,
    transparent 60%
  );
  opacity: 0;
  transition: opacity 0.28s var(--ease-soft);
}

.month-card:hover {
  transform: translateY(-2px);
  border-color: var(--border-strong);
  box-shadow: var(--shadow-float);
}

.month-card:hover::after {
  opacity: 0.7;
}

.month-card.current {
  border-color: color-mix(in srgb, var(--accent) 45%, var(--border));
}

.month-card.current::before {
  content: "";
  position: absolute;
  top: -1px;
  left: 22%;
  right: 22%;
  height: 2px;
  border-radius: 0 0 2px 2px;
  background: linear-gradient(90deg, transparent, var(--accent), var(--accent-2), transparent);
}

.month-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  min-height: 22px;
}

.month-name {
  display: inline-flex;
  align-items: baseline;
  gap: 2px;
  color: var(--text-2);
  transition: color 0.2s var(--ease-soft);
}

.month-name:hover {
  color: var(--accent-text);
}

.m-num {
  font-size: clamp(13px, 1.75vh, 17px);
  font-weight: 700;
  letter-spacing: -0.01em;
  font-variant-numeric: tabular-nums;
}

.m-unit {
  font-size: 10px;
  font-weight: 600;
  color: var(--text-3);
}

.current .month-name {
  color: var(--accent-text);
}

.month-count {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 9.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: var(--text-3);
  background: var(--surface-2);
  white-space: nowrap;
}

.week-row {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  margin-top: 3px;
  padding: 3px 0 4px;
  font-size: 9px;
  font-weight: 600;
  color: var(--text-3);
  text-align: center;
  border-bottom: 1px solid var(--border);
}

.mini-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  grid-template-rows: repeat(6, 1fr);
  gap: 1px;
  padding-top: 3px;
}

.mini-day {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 7px;
  font-variant-numeric: tabular-nums;
  transition: background-color 0.16s var(--ease-soft), transform 0.18s var(--ease-out);
}

.d-num {
  display: grid;
  place-items: center;
  min-width: 1.75em;
  height: 1.75em;
  padding: 0 1px;
  border-radius: 999px;
  font-size: clamp(9px, 1.12vh, 11.5px);
  font-weight: 500;
  color: var(--text-2);
  transition: background-color 0.18s var(--ease-soft), color 0.18s var(--ease-soft),
    box-shadow 0.18s var(--ease-soft);
}

.weekend .d-num {
  color: var(--weekend);
}

.outside {
  opacity: 0.28;
  pointer-events: none;
}

.mini-day:hover {
  background: var(--surface-2);
}

.mini-day:hover .d-num {
  color: var(--text);
}

.mini-day.today .d-num {
  color: #fff;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  box-shadow: 0 0 0 3px var(--today-glow);
  font-weight: 700;
}

.mini-day.selected .d-num {
  color: var(--accent-text);
  box-shadow: inset 0 0 0 1.5px var(--accent);
}

.mini-day.selected.today .d-num {
  color: #fff;
}

.dots {
  position: absolute;
  bottom: 1px;
  left: 50%;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 2px;
}

.dots i {
  width: 3.5px;
  height: 3.5px;
  border-radius: 50%;
  opacity: 0.92;
}

.dot-more {
  font-size: 7px;
  font-style: normal;
  line-height: 1;
  color: var(--text-3);
}

.mini-heart {
  position: absolute;
  top: 0;
  right: 1px;
  color: var(--rose);
  opacity: 0.85;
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

.year-foot {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px 14px;
  padding: 0 4px;
  min-height: 20px;
  font-size: 11px;
  color: var(--text-3);
}

.foot-label {
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.12em;
  opacity: 0.8;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  white-space: nowrap;
}

.legend-item i {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.legend-item.anniversary {
  color: var(--rose);
}

.foot-hint {
  margin-left: auto;
  letter-spacing: 0.03em;
  opacity: 0.75;
}

@keyframes cardIn {
  from {
    opacity: 0;
    transform: translateY(12px) scale(0.985);
  }
}

@keyframes fadeUp {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
}

@media (max-width: 1180px) {
  .year-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
    grid-template-rows: repeat(4, minmax(0, 1fr));
    gap: 9px;
  }

  .year-foot {
    gap: 6px 10px;
  }

  .foot-hint {
    display: none;
  }
}

@media (max-width: 880px) {
  .year-view {
    overflow-y: auto;
  }

  .year-grid {
    flex: none;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    grid-template-rows: none;
    grid-auto-rows: 190px;
  }
}
</style>
