<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { Check, ListTodo, PencilLine, Plus, Trash2, X } from '@lucide/vue'
import { dayOf, diffDays, monthOf, todayKey, weekdayCn, yearOf } from '../lib/date'
import type { Todo } from '../types'
import {
  addTodo,
  closeDayPanel,
  removeTodo,
  saveDailyNote,
  setTodoDone,
  setTodoStatus,
  state,
  statusById,
  todoColor,
  todosFor,
} from '../store/plan'

const selected = computed(() => state.selectedDate)
const todos = computed(() => (selected.value ? todosFor(selected.value) : []))
const remainingCount = computed(() => todos.value.filter((todo) => !todo.done).length)
const hasNote = computed(() => Boolean(selected.value && state.notes[selected.value]?.trim()))

const activeTab = ref<'todos' | 'note'>('todos')
const newTodoTitle = ref('')
const newTodoStatusId = ref<number | null>(state.statuses[0]?.id ?? null)
const statusTouched = ref(false)
const todoInput = ref<HTMLInputElement | null>(null)
const newTodoColor = computed(
  () => statusById(newTodoStatusId.value)?.color ?? 'var(--text-3)',
)

watch(
  () => state.statuses,
  (statuses) => {
    if (
      newTodoStatusId.value !== null &&
      !statuses.some((status) => status.id === newTodoStatusId.value)
    ) {
      newTodoStatusId.value = statuses[0]?.id ?? null
      return
    }
    if (!statusTouched.value && newTodoStatusId.value === null && statuses.length) {
      newTodoStatusId.value = statuses[0].id
    }
  },
  { deep: true },
)

function statusValue(event: Event): number | null {
  const value = (event.target as HTMLSelectElement).value
  return value ? Number(value) : null
}

async function addTodoItem(): Promise<void> {
  if (!selected.value) return
  const title = newTodoTitle.value.trim()
  if (!title) {
    todoInput.value?.focus()
    return
  }
  const created = await addTodo(selected.value, title, newTodoStatusId.value)
  if (created) {
    newTodoTitle.value = ''
    todoInput.value?.focus()
  }
}

function toggleTodo(todo: Todo): void {
  void setTodoDone(todo.id, !todo.done)
}

function changeTodoStatus(todo: Todo, event: Event): void {
  void setTodoStatus(todo.id, statusValue(event))
}

function deleteTodoItem(todo: Todo): void {
  void removeTodo(todo.id)
}

const relative = computed(() => {
  if (!selected.value) return ''
  const gap = diffDays(todayKey(), selected.value)
  if (gap === 0) return '今天'
  if (gap === 1) return '明天'
  if (gap === -1) return '昨天'
  if (gap > 1) return `还有 ${gap} 天`
  return `已过去 ${-gap} 天`
})

const noteText = ref('')
const noteStatus = ref('自动保存')
const noteArea = ref<HTMLTextAreaElement | null>(null)
let noteDate = ''
let saveTimer: number | undefined
let noteDirty = false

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
    newTodoTitle.value = ''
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
  () => state.pendingDayTab,
  (tab) => {
    if (!tab) return
    activeTab.value = tab
    state.pendingDayTab = null
    void nextTick(() => {
      if (tab === 'note') noteArea.value?.focus()
      else todoInput.value?.focus()
    })
  },
  { immediate: true },
)

watch(activeTab, (tab) => {
  void nextTick(() => {
    if (tab === 'note') noteArea.value?.focus()
    else todoInput.value?.focus()
  })
})

onBeforeUnmount(flushNote)
</script>

<template>
  <Teleport to="body">
    <Transition name="drawer">
      <aside v-if="(state.view === 'month' || state.view === 'week') && selected" class="day-panel">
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
            <button class="icon-btn" title="关闭" @click="closeDayPanel">
              <X :size="17" :stroke-width="2" />
            </button>
          </div>
        </header>

        <div class="panel-tabs">
          <button
            class="panel-tab"
            :class="{ active: activeTab === 'todos' }"
            @click="activeTab = 'todos'"
          >
            待办
            <span class="tab-count">{{ todos.length }}</span>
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
          <span v-if="activeTab === 'todos'" class="tab-hint">
            {{ remainingCount }} 项未完成
          </span>
          <span v-else class="tab-hint">
            <PencilLine :size="10" :stroke-width="2" />
            自动保存
          </span>
        </div>

        <div v-if="activeTab === 'todos'" class="todo-pane">
          <div class="todo-add">
            <select
              v-model="newTodoStatusId"
              class="todo-status-select"
              :style="{ color: newTodoColor }"
              title="待办状态"
              @change="statusTouched = true"
            >
              <option v-for="status in state.statuses" :key="status.id" :value="status.id">
                {{ status.name }}
              </option>
              <option :value="null">无状态</option>
            </select>
            <input
              ref="todoInput"
              v-model="newTodoTitle"
              class="todo-input"
              placeholder="添加一条待办，回车保存…"
              maxlength="200"
              @keydown.enter.prevent="addTodoItem"
            />
            <button
              class="todo-add-btn"
              :disabled="!newTodoTitle.trim()"
              title="添加待办"
              @click="addTodoItem"
            >
              <Plus :size="15" :stroke-width="2.6" />
            </button>
          </div>

          <div class="todo-list">
            <div
              v-for="todo in todos"
              :key="todo.id"
              class="todo-item"
              :class="{ done: todo.done }"
            >
              <button
                class="todo-check"
                :class="{ checked: todo.done }"
                :title="todo.done ? '标记为未完成' : '标记完成'"
                @click="toggleTodo(todo)"
              >
                <Check v-if="todo.done" :size="11" :stroke-width="3" />
              </button>
              <span class="todo-title">{{ todo.title }}</span>
              <select
                class="todo-status"
                :value="todo.statusId ?? ''"
                :style="{ color: todoColor(todo.statusId) }"
                title="待办状态"
                @change="changeTodoStatus(todo, $event)"
              >
                <option v-for="status in state.statuses" :key="status.id" :value="status.id">
                  {{ status.name }}
                </option>
                <option value="">无状态</option>
              </select>
              <button class="todo-delete" title="删除待办" @click="deleteTodoItem(todo)">
                <Trash2 :size="13" :stroke-width="1.9" />
              </button>
            </div>

            <div v-if="!todos.length" class="todo-empty">
              <div class="empty-icon"><ListTodo :size="20" :stroke-width="1.7" /></div>
              <p>这一天还没有待办</p>
              <span>在上方输入一条，回车即可添加</span>
            </div>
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
          <span>{{ activeTab === 'todos' ? '勾选完成 · 回车添加' : '内容会自动保存' }}</span>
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
  font-size: 11.5px;
  color: var(--text-3);
  letter-spacing: 0.04em;
}

.relative-chip {
  padding: 3px 9px;
  border-radius: 999px;
  font-size: 11px;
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
  font-size: 12.5px;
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
  font-size: 11px;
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

.tab-hint {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--text-3);
  white-space: nowrap;
}

.todo-pane {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.todo-add {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--border);
}

.todo-status-select {
  width: 72px;
  height: 32px;
  flex: none;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--surface-2);
  font-size: 11px;
  font-weight: 600;
  padding: 0 5px;
}

.todo-input {
  flex: 1;
  min-width: 0;
  height: 32px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--surface-2);
  padding: 0 10px;
  font-size: 13px;
  transition: border-color 0.18s var(--ease-soft), box-shadow 0.18s var(--ease-soft);
}

.todo-input::placeholder {
  color: var(--text-3);
}

.todo-input:focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
  background: var(--surface-solid);
}

.todo-add-btn {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  flex: none;
  border-radius: 9px;
  color: var(--accent-text);
  background: var(--accent-soft);
  transition: background-color 0.18s var(--ease-soft), color 0.18s var(--ease-soft);
}

.todo-add-btn:hover {
  color: #fff;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
}

.todo-add-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.todo-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 7px 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.todo-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 8px 8px 10px;
  border-radius: 10px;
  transition: background-color 0.16s var(--ease-soft);
}

.todo-item:hover {
  background: var(--surface-2);
}

.todo-check {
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

.todo-check:hover {
  border-color: var(--accent);
  transform: scale(1.06);
}

.todo-check.checked {
  border-color: transparent;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
}

.todo-title {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  line-height: 1.45;
  color: var(--text);
  word-break: break-word;
}

.todo-item.done .todo-title {
  color: var(--text-3);
  text-decoration: line-through;
}

.todo-status {
  width: 68px;
  height: 25px;
  flex: none;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: var(--surface-2);
  font-size: 11px;
  font-weight: 600;
  padding: 0 4px;
}

.todo-delete {
  display: grid;
  place-items: center;
  width: 25px;
  height: 25px;
  flex: none;
  border-radius: 7px;
  color: var(--text-3);
  opacity: 0;
  transition: opacity 0.16s var(--ease-soft), color 0.16s var(--ease-soft),
    background-color 0.16s var(--ease-soft);
}

.todo-item:hover .todo-delete {
  opacity: 1;
}

.todo-delete:hover {
  color: var(--rose);
  background: var(--rose-soft);
}

.todo-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 46px 20px;
  text-align: center;
}

.todo-empty .empty-icon {
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  margin-bottom: 5px;
  border-radius: 14px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.todo-empty p {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.todo-empty span {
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
  font-size: 13px;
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
  font-size: 11px;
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
  font-size: 11px;
  color: var(--text-3);
}

.foot-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--text-3);
  opacity: 0.6;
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
