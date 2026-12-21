<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { Search, X } from '@lucide/vue'
import { dayOf, monthOf, weekdayCn, yearOf } from '../lib/date'
import type { Todo } from '../types'
import { htmlToPlainText } from '../lib/noteHtml'
import {
  categoryById,
  closeSearch,
  openDayTodo,
  openNote,
  state,
  statusById,
  todoColor,
} from '../store/plan'

interface SearchItem {
  key: string
  type: 'todo' | 'note'
  meta: string
  title: string
  snippet: string
  todo?: Todo
  noteId?: number
}

const query = ref('')
const selectedIndex = ref(0)
const inputRef = ref<HTMLInputElement | null>(null)
const listRef = ref<HTMLElement | null>(null)

watch(
  () => state.searchOpen,
  (open) => {
    if (!open) return
    query.value = ''
    selectedIndex.value = 0
    void nextTick(() => inputRef.value?.focus())
  },
)

const normalizedQuery = computed(() => query.value.trim().toLowerCase())

function makeSnippet(text: string, keyword: string): string {
  const clean = text.replace(/\s+/g, ' ').trim()
  if (!clean) return ''
  const index = clean.toLowerCase().indexOf(keyword)
  if (index < 0) return clean.slice(0, 72)
  const start = Math.max(0, index - 26)
  const end = Math.min(clean.length, index + keyword.length + 40)
  return `${start > 0 ? '…' : ''}${clean.slice(start, end)}${end < clean.length ? '…' : ''}`
}

const results = computed<SearchItem[]>(() => {
  const keyword = normalizedQuery.value
  if (!keyword) return []
  const items: SearchItem[] = []

  const todoItems: SearchItem[] = []
  for (const todo of state.todos) {
    if (!todo.title.toLowerCase().includes(keyword)) continue
    todoItems.push({
      key: `todo-${todo.id}`,
      type: 'todo',
      meta: dateLabel(todo.date),
      title: todo.title,
      snippet: todo.done ? '已完成' : '待办',
      todo,
    })
  }
  todoItems.sort((a, b) => (b.todo?.date ?? '').localeCompare(a.todo?.date ?? ''))
  items.push(...todoItems)

  const noteItems: SearchItem[] = []
  for (const note of state.notes) {
    const title = note.title.trim() || '无标题记事'
    const plain = htmlToPlainText(note.content).replace(/\s+/g, ' ').trim()
    const haystack = `${note.title} ${plain} ${note.tags.join(' ')}`.toLowerCase()
    if (!haystack.includes(keyword)) continue
    const categoryName = categoryById(note.categoryId)?.name ?? '未分类'
    const content = plain
    noteItems.push({
      key: `note-${note.id}`,
      type: 'note',
      meta: `记事 · ${categoryName}${note.tags.length ? ` · #${note.tags.join(' #')}` : ''}`,
      title,
      snippet: content ? makeSnippet(content, keyword) : '',
      noteId: note.id,
    })
  }
  noteItems.sort((a, b) => {
    const aNote = state.notes.find((note) => note.id === a.noteId)
    const bNote = state.notes.find((note) => note.id === b.noteId)
    return (bNote?.updatedAt ?? '').localeCompare(aNote?.updatedAt ?? '')
  })
  items.push(...noteItems)

  return items
})

watch(query, () => {
  selectedIndex.value = 0
})

watch(results, () => {
  selectedIndex.value = 0
})

watch(selectedIndex, () => {
  void nextTick(() => {
    listRef.value?.querySelector('.search-result.selected')?.scrollIntoView({ block: 'nearest' })
  })
})

function dateLabel(date: string): string {
  return `${yearOf(date)}年${monthOf(date)}月${dayOf(date)}日 · ${weekdayCn(date)}`
}

function highlightParts(text: string): Array<{ text: string; match: boolean }> {
  const keyword = normalizedQuery.value
  if (!keyword) return [{ text, match: false }]
  const lower = text.toLowerCase()
  const parts: Array<{ text: string; match: boolean }> = []
  let cursor = 0
  while (cursor < text.length) {
    const index = lower.indexOf(keyword, cursor)
    if (index < 0) {
      parts.push({ text: text.slice(cursor), match: false })
      break
    }
    if (index > cursor) parts.push({ text: text.slice(cursor, index), match: false })
    parts.push({ text: text.slice(index, index + keyword.length), match: true })
    cursor = index + keyword.length
  }
  return parts
}

function openItem(item: SearchItem): void {
  if (item.type === 'todo' && item.todo) {
    closeSearch()
    openDayTodo(item.todo.date)
    return
  }
  if (item.noteId !== undefined) {
    closeSearch()
    openNote(item.noteId)
  }
}

function itemColor(item: SearchItem): string {
  return item.todo ? todoColor(item.todo.statusId) : 'var(--rose)'
}

function statusName(item: SearchItem): string {
  return item.todo ? statusById(item.todo.statusId)?.name ?? '' : ''
}

function moveSelection(delta: number): void {
  if (!results.value.length) return
  const length = results.value.length
  selectedIndex.value = (selectedIndex.value + delta + length) % length
}

function openSelected(): void {
  const item = results.value[selectedIndex.value]
  if (item) openItem(item)
}

function clearQuery(): void {
  query.value = ''
  void nextTick(() => inputRef.value?.focus())
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="state.searchOpen" class="modal-scrim search-scrim" @click.self="closeSearch">
        <div class="dialog search-dialog" role="dialog" aria-modal="true" aria-label="搜索">
          <div class="search-head">
            <Search class="search-icon" :size="19" :stroke-width="2" />
            <input
              ref="inputRef"
              v-model="query"
              class="search-input"
              type="text"
              placeholder="搜索待办标题、记事内容…"
              @keydown.down.prevent="moveSelection(1)"
              @keydown.up.prevent="moveSelection(-1)"
              @keydown.enter.prevent="openSelected"
            />
            <button v-if="query" class="search-clear" title="清空" @click="clearQuery">
              <X :size="15" :stroke-width="2" />
            </button>
            <kbd class="search-kbd">Ctrl K</kbd>
          </div>

          <div ref="listRef" class="search-results">
            <div v-if="!normalizedQuery" class="search-placeholder">
              <div class="placeholder-icon">
                <Search :size="22" :stroke-width="1.6" />
              </div>
              <p>输入关键字，搜索待办与记事</p>
              <span>待办标题、记事标题、正文和标签都可以搜到</span>
            </div>

            <div v-else-if="!results.length" class="search-placeholder">
              <div class="placeholder-icon">
                <Search :size="22" :stroke-width="1.6" />
              </div>
              <p>没有找到「{{ query.trim() }}」</p>
              <span>换个关键字试试</span>
            </div>

            <button
              v-for="(item, index) in results"
              :key="item.key"
              class="search-result"
              :class="{ selected: index === selectedIndex, note: item.type === 'note' }"
              @mouseenter="selectedIndex = index"
              @click="openItem(item)"
            >
              <span
                class="result-bar"
                :class="{ note: item.type === 'note' }"
                :style="{ background: itemColor(item) }"
              ></span>
              <span class="result-body">
                <span class="result-top">
                  <span class="result-type" :class="{ note: item.type === 'note' }">
                    {{ item.type === 'todo' ? '待办' : '记事' }}
                  </span>
                  <span class="result-title" :class="{ done: item.todo?.done }">
                    <template
                      v-for="(part, partIndex) in highlightParts(item.title)"
                      :key="partIndex"
                    >
                      <span :class="{ hit: part.match }">{{ part.text }}</span>
                    </template>
                  </span>
                </span>
                <span class="result-meta">
                  {{ item.meta }}
                  <template v-if="statusName(item)"> · {{ statusName(item) }}</template>
                </span>
                <span v-if="item.snippet" class="result-snippet">
                  <template
                    v-for="(part, partIndex) in highlightParts(item.snippet)"
                    :key="partIndex"
                  >
                    <span :class="{ hit: part.match }">{{ part.text }}</span>
                  </template>
                </span>
              </span>
              <span class="result-open">↵</span>
            </button>
          </div>

          <footer class="search-foot">
            <span>{{ results.length }} 条结果</span>
            <span class="search-tip">↑↓ 选择 · Enter 打开 · Esc 关闭</span>
          </footer>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-scrim {
  position: fixed;
  inset: 0;
  z-index: 75;
  display: grid;
  place-items: start center;
  padding: 8vh 22px 22px;
  background: var(--scrim);
}

.search-dialog {
  width: min(680px, 100%);
  max-height: 74vh;
  display: flex;
  flex-direction: column;
  border-radius: 20px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  box-shadow: var(--shadow-pop);
  overflow: hidden;
}

.search-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 18px;
  border-bottom: 1px solid var(--border);
}

.search-icon {
  flex: none;
  color: var(--text-3);
}

.search-input {
  flex: 1;
  min-width: 0;
  height: 30px;
  border: 0;
  background: transparent;
  color: var(--text);
  font-size: 15px;
  font-weight: 500;
}

.search-input::placeholder {
  color: var(--text-3);
  font-weight: 400;
}

.search-clear {
  display: grid;
  place-items: center;
  width: 24px;
  height: 24px;
  flex: none;
  border-radius: 7px;
  color: var(--text-3);
  transition: color 0.15s var(--ease-soft), background-color 0.15s var(--ease-soft);
}

.search-clear:hover {
  color: var(--text);
  background: var(--surface-2);
}

.search-kbd {
  flex: none;
  padding: 2px 7px;
  border-radius: 6px;
  border: 1px solid var(--border);
  font-family: inherit;
  font-size: 11px;
  color: var(--text-3);
  background: var(--surface-2);
}

.search-results {
  flex: 1;
  min-height: 140px;
  overflow-y: auto;
  padding: 6px;
}

.search-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  min-height: 190px;
  text-align: center;
}

.placeholder-icon {
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  margin-bottom: 4px;
  border-radius: 14px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.search-placeholder p {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.search-placeholder span {
  font-size: 11.5px;
  color: var(--text-3);
}

.search-result {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  width: 100%;
  padding: 10px 12px 10px 16px;
  border-radius: 11px;
  text-align: left;
  transition: background-color 0.15s var(--ease-soft);
}

.search-result.selected {
  background: var(--accent-soft);
}

.result-bar {
  position: absolute;
  left: 6px;
  top: 12px;
  bottom: 12px;
  width: 3px;
  border-radius: 999px;
  background: var(--accent);
}

.result-bar.note {
  background: var(--rose);
}

.result-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.result-top {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}

.result-type {
  flex: none;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 700;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.result-type.note {
  color: var(--rose);
  background: var(--rose-soft);
}

.result-title {
  min-width: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.result-title.done {
  color: var(--text-3);
  text-decoration: line-through;
}

.result-meta {
  font-size: 11px;
  color: var(--text-3);
}

.result-snippet {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.55;
  color: var(--text-2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.hit {
  padding: 0 1px;
  border-radius: 3px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.result-open {
  flex: none;
  margin-top: 3px;
  font-size: 13px;
  color: var(--text-3);
  opacity: 0;
  transition: opacity 0.15s var(--ease-soft);
}

.search-result.selected .result-open {
  opacity: 1;
}

.search-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 18px;
  border-top: 1px solid var(--border);
  font-size: 11px;
  color: var(--text-3);
}

.search-tip {
  letter-spacing: 0.02em;
}

@media (max-width: 600px) {
  .modal-scrim {
    padding: 4vh 12px 12px;
  }

  .search-kbd {
    display: none;
  }

  .search-input {
    font-size: 14px;
  }
}
</style>
