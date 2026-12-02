<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { CalendarPlus, Heart, PencilLine, Plus, Trash2, X } from '@lucide/vue'
import {
  dayOf,
  diffDays,
  monthOf,
  todayKey,
  weekdayCn,
  yearOf,
} from '../lib/date'
import { buildOccurrenceMap } from '../lib/occurrence'
import type { PlanEvent } from '../types'
import {
  closeDayPanel,
  editEvent,
  eventColor,
  newEventForDate,
  removeEvent,
  requestConfirm,
  saveDailyNote,
  state,
  statusById,
} from '../store/plan'

const selected = computed(() => state.selectedDate)

const occurrences = computed(() => {
  if (!selected.value) return []
  return buildOccurrenceMap(state.events, yearOf(selected.value)).get(selected.value) ?? []
})

const anniversaryCount = computed(
  () => occurrences.value.filter((occurrence) => occurrence.anniversary).length,
)

const activeTab = ref<'events' | 'note'>('events')
const noteText = ref('')
const noteStatus = ref('自动保存')
const noteArea = ref<HTMLTextAreaElement | null>(null)
let noteDate = ''
let saveTimer: number | undefined
let noteDirty = false

const hasNote = computed(() => Boolean(selected.value && state.notes[selected.value]?.trim()))

function noteTime(): string {
  return new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
}

async function persistNote(date: string): Promise<void> {
  if (!noteDirty || !date) return
  const content = noteText.value
  noteDirty = false
  noteStatus.value = '保存中…'
  try {
    await saveDailyNote(date, content)
    if (noteDate === date) noteStatus.value = `已保存 ${noteTime()}`
  } catch {
    if (noteDate === date) {
      noteDirty = true
      noteStatus.value = '保存失败'
    }
  }
}

function flushNote(): void {
  if (saveTimer) {
    window.clearTimeout(saveTimer)
    saveTimer = undefined
  }
  if (noteDate) void persistNote(noteDate)
}

function onNoteInput(event: Event): void {
  noteText.value = (event.target as HTMLTextAreaElement).value
  noteDirty = true
  noteStatus.value = '编辑中…'
  if (saveTimer) window.clearTimeout(saveTimer)
  const date = noteDate
  saveTimer = window.setTimeout(() => {
    saveTimer = undefined
    if (noteDate === date) void persistNote(date)
  }, 700)
}

watch(
  selected,
  (key, previous) => {
    if (previous) flushNote()
    if (!key) {
      noteDate = ''
      noteText.value = ''
      return
    }
    noteDate = key
    noteText.value = state.notes[key] ?? ''
    noteDirty = false
    noteStatus.value = noteText.value.trim() ? '已保存' : '自动保存'
  },
  { immediate: true },
)

watch(
  () => state.pendingNoteDate,
  (key) => {
    if (key && key === state.selectedDate) {
      activeTab.value = 'note'
      state.pendingNoteDate = null
    }
  },
  { immediate: true },
)

watch(activeTab, (tab) => {
  if (tab === 'note') {
    void nextTick(() => noteArea.value?.focus())
  }
})

onBeforeUnmount(flushNote)

const relative = computed(() => {
  if (!selected.value) return ''
  const gap = diffDays(todayKey(), selected.value)
  if (gap === 0) return '今天'
  if (gap === 1) return '明天'
  if (gap === -1) return '昨天'
  if (gap > 1) return `还有 ${gap} 天`
  return `已过去 ${-gap} 天`
})

function rangeLabel(event: PlanEvent): string {
  if (!event.endDate || event.endDate === event.date) return ''
  const start = `${monthOf(event.date)}月${dayOf(event.date)}日`
  const end = `${monthOf(event.endDate)}月${dayOf(event.endDate)}日`
  return `${start} — ${end}`
}

function askDelete(event: PlanEvent): void {
  requestConfirm(
    {
      title: '删除日程？',
      message: `「${event.title}」删除后将无法恢复。`,
      confirmText: '删除',
    },
    () => void removeEvent(event.id),
  )
}
</script>

<template>
  <Teleport to="body">
    <Transition name="drawer">
      <aside v-if="state.view === 'month' && selected" class="day-panel">
        <header class="panel-head">
          <div class="date-block">
            <span class="date-day">{{ dayOf(selected) }}</span>
            <div class="date-meta">
              <span class="date-main">{{ monthOf(selected) }}月 · {{ weekdayCn(selected) }}</span>
              <span class="date-year">{{ yearOf(selected) }} 年</span>
            </div>
            <span class="relative-chip" :class="{ past: diffDays(todayKey(), selected) < 0 }">
              {{ relative }}
            </span>
          </div>
          <div class="head-actions">
            <button class="icon-btn" title="添加日程" @click="newEventForDate(selected)">
              <Plus :size="17" :stroke-width="2.2" />
            </button>
            <button class="icon-btn" title="关闭" @click="closeDayPanel">
              <X :size="17" :stroke-width="2" />
            </button>
          </div>
        </header>

        <div class="panel-tabs">
          <button
            class="panel-tab"
            :class="{ active: activeTab === 'events' }"
            @click="activeTab = 'events'"
          >
            日程
            <span class="tab-count">{{ occurrences.length }}</span>
          </button>
          <button
            class="panel-tab"
            :class="{ active: activeTab === 'note' }"
            @click="activeTab = 'note'"
          >
            记事
            <i v-if="hasNote" class="tab-dot"></i>
          </button>
          <span class="tab-spacer"></span>
          <span v-if="activeTab === 'events' && anniversaryCount" class="tab-anniv">
            <Heart :size="10" fill="currentColor" :stroke-width="0" />
            {{ anniversaryCount }} 个纪念日
          </span>
          <span v-else-if="activeTab === 'events'" class="tab-hint">
            {{ occurrences.length }} 项安排
          </span>
          <span v-else class="tab-hint">
            <PencilLine :size="10" :stroke-width="2" />
            自动保存
          </span>
        </div>

        <div v-if="activeTab === 'events'" class="event-list">
          <article
            v-for="(occurrence, index) in occurrences"
            :key="`${occurrence.event.id}-${index}`"
            class="event-item"
            :class="{ anniversary: occurrence.anniversary }"
            :style="{ '--c': eventColor(occurrence.event), animationDelay: `${index * 40}ms` }"
            @click="editEvent(occurrence.event)"
          >
            <span class="item-bar"></span>
            <div class="item-body">
              <div class="item-top">
                <Heart
                  v-if="occurrence.anniversary"
                  class="item-heart"
                  :size="12"
                  fill="currentColor"
                  :stroke-width="0"
                />
                <span class="item-title">{{ occurrence.event.title }}</span>
                <span
                  v-if="statusById(occurrence.event.statusId)"
                  class="status-pill"
                >
                  {{ statusById(occurrence.event.statusId)?.name }}
                </span>
                <span v-if="occurrence.event.repeatYearly" class="repeat-pill">每年</span>
              </div>
              <p v-if="occurrence.event.note" class="item-note">{{ occurrence.event.note }}</p>
              <p v-if="rangeLabel(occurrence.event)" class="item-range">
                {{ rangeLabel(occurrence.event) }}
              </p>
            </div>
            <button
              class="item-delete"
              title="删除"
              @click.stop="askDelete(occurrence.event)"
            >
              <Trash2 :size="14" :stroke-width="1.9" />
            </button>
          </article>

          <div v-if="!occurrences.length" class="empty-state">
            <div class="empty-icon">
              <CalendarPlus :size="22" :stroke-width="1.6" />
            </div>
            <p class="empty-title">这一天还没有安排</p>
            <p class="empty-text">留一点空白，也很美好。</p>
            <button class="primary-btn" @click="newEventForDate(selected)">
              <Plus :size="16" :stroke-width="2.4" />
              添加日程
            </button>
          </div>
        </div>

        <div v-else class="note-pane">
          <textarea
            ref="noteArea"
            class="note-area"
            :value="noteText"
            placeholder="写给今天，写给自己…"
            maxlength="20000"
            @input="onNoteInput"
          ></textarea>
          <div class="note-foot">
            <span class="note-char">{{ noteText.length }} 字</span>
            <span class="note-status">{{ noteStatus }}</span>
          </div>
        </div>

        <footer class="panel-foot">
          <span>{{ activeTab === 'events' ? '点击条目可编辑' : '内容会自动保存' }}</span>
          <span class="foot-dot"></span>
          <span>Esc 关闭</span>
        </footer>
      </aside>
    </Transition>
  </Teleport>
</template>

<style scoped>
.day-panel {
  position: fixed;
  top: calc(var(--header-h) + 10px);
  right: 14px;
  bottom: 14px;
  z-index: 40;
  display: flex;
  flex-direction: column;
  width: min(372px, calc(100vw - 28px));
  border-radius: 20px;
  border: 1px solid var(--border);
  background: color-mix(in srgb, var(--surface-solid) 92%, transparent);
  box-shadow: var(--shadow-pop);
  backdrop-filter: blur(20px) saturate(1.2);
  overflow: hidden;
}

.drawer-enter-active,
.drawer-leave-active {
  transition: opacity 0.24s var(--ease-soft), transform 0.32s var(--ease-out);
}

.drawer-enter-from,
.drawer-leave-to {
  opacity: 0;
  transform: translateX(26px) scale(0.985);
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  padding: 18px 18px 12px;
  border-bottom: 1px solid var(--border);
}

.date-block {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.date-day {
  font-size: 42px;
  font-weight: 700;
  line-height: 1;
  letter-spacing: -0.03em;
  font-variant-numeric: tabular-nums;
  background: linear-gradient(140deg, var(--accent), var(--accent-2));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.date-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.date-main {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.date-year {
  font-size: 11px;
  color: var(--text-3);
  letter-spacing: 0.04em;
}

.relative-chip {
  padding: 3px 9px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.03em;
  color: var(--accent-text);
  background: var(--accent-soft);
  white-space: nowrap;
}

.relative-chip.past {
  color: var(--text-3);
  background: var(--surface-2);
}

.head-actions {
  display: flex;
  gap: 2px;
}

.panel-tabs {
  display: flex;
  align-items: center;
  gap: 3px;
  padding: 5px 14px 6px;
  border-bottom: 1px solid var(--border);
}

.panel-tab {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 10px;
  border-radius: 9px;
  font-size: 12px;
  font-weight: 500;
  color: var(--text-3);
  transition: color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.panel-tab:hover {
  color: var(--text);
  background: var(--surface-2);
}

.panel-tab.active {
  color: var(--text);
  background: var(--surface-2);
  font-weight: 600;
}

.panel-tab.active::after {
  content: "";
  position: absolute;
  left: 10px;
  right: 10px;
  bottom: -7px;
  height: 2px;
  border-radius: 2px;
  background: linear-gradient(90deg, var(--accent), var(--accent-2));
}

.tab-count {
  display: inline-grid;
  place-items: center;
  min-width: 17px;
  height: 17px;
  padding: 0 5px;
  border-radius: 999px;
  font-size: 9.5px;
  font-weight: 600;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.tab-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--accent);
}

.tab-spacer {
  flex: 1;
}

.tab-anniv {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 9.5px;
  color: var(--rose);
  white-space: nowrap;
}

.tab-hint {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 9.5px;
  color: var(--text-3);
  white-space: nowrap;
}

.event-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 2px 14px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.event-item {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 4px;
  padding: 10px 8px 10px 15px;
  border-radius: 13px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  cursor: pointer;
  animation: itemIn 0.32s var(--ease-out) both;
  transition: border-color 0.2s var(--ease-soft), background-color 0.2s var(--ease-soft),
    transform 0.2s var(--ease-out), box-shadow 0.2s var(--ease-soft);
}

.event-item:hover {
  transform: translateY(-1px);
  border-color: var(--border-strong);
  box-shadow: var(--shadow-float);
}

.event-item.anniversary {
  background: color-mix(in srgb, var(--rose-soft) 55%, var(--surface-2));
}

.item-bar {
  position: absolute;
  left: 6px;
  top: 11px;
  bottom: 11px;
  width: 3px;
  border-radius: 999px;
  background: var(--c);
}

.item-body {
  flex: 1;
  min-width: 0;
}

.item-top {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.item-heart {
  flex: none;
  color: var(--rose);
}

.item-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
  word-break: break-word;
}

.status-pill {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 9.5px;
  font-weight: 600;
  color: var(--text-2);
  background: color-mix(in srgb, var(--c) 16%, transparent);
}

.repeat-pill {
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 9px;
  font-weight: 600;
  color: var(--text-3);
  border: 1px solid var(--border);
}

.item-note {
  margin: 5px 0 0;
  font-size: 11.5px;
  line-height: 1.55;
  color: var(--text-2);
  white-space: pre-wrap;
  word-break: break-word;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.item-range {
  margin: 5px 0 0;
  font-size: 10px;
  font-weight: 500;
  color: var(--text-3);
  font-variant-numeric: tabular-nums;
}

.item-delete {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  flex: none;
  border-radius: 8px;
  color: var(--text-3);
  opacity: 0;
  transition: opacity 0.18s var(--ease-soft), color 0.18s var(--ease-soft),
    background-color 0.18s var(--ease-soft);
}

.event-item:hover .item-delete {
  opacity: 1;
}

.item-delete:hover {
  color: var(--rose);
  background: var(--rose-soft);
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  flex: 1;
  gap: 4px;
  padding: 40px 20px;
  text-align: center;
}

.empty-icon {
  display: grid;
  place-items: center;
  width: 52px;
  height: 52px;
  margin-bottom: 6px;
  border-radius: 16px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.empty-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.empty-text {
  margin: 0 0 12px;
  font-size: 11.5px;
  color: var(--text-3);
}

.note-pane {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 10px 16px 12px;
}

.note-area {
  flex: 1;
  min-height: 0;
  resize: none;
  border: 1px solid var(--border);
  border-radius: 14px;
  background: var(--surface-2);
  padding: 13px 15px;
  font-size: 12.5px;
  line-height: 1.8;
  color: var(--text);
  transition: border-color 0.2s var(--ease-soft), box-shadow 0.2s var(--ease-soft),
    background-color 0.2s var(--ease-soft);
}

.note-area::placeholder {
  color: var(--text-3);
}

.note-area:focus {
  border-color: var(--accent);
  background: var(--surface-solid);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.note-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px;
  font-size: 10px;
  color: var(--text-3);
}

.note-char {
  font-variant-numeric: tabular-nums;
}

.note-status {
  color: var(--accent-text);
  font-weight: 500;
}

.panel-foot {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 11px;
  border-top: 1px solid var(--border);
  font-size: 10px;
  color: var(--text-3);
}

.foot-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--text-3);
  opacity: 0.6;
}

@keyframes itemIn {
  from {
    opacity: 0;
    transform: translateX(10px);
  }
}

@media (max-width: 760px) {
  .day-panel {
    top: auto;
    left: 10px;
    right: 10px;
    bottom: 10px;
    width: auto;
    max-height: 70vh;
  }

  .drawer-enter-from,
  .drawer-leave-to {
    transform: translateY(24px);
  }
}
</style>
