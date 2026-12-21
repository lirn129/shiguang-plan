<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import {
  ChevronDown,
  ChevronRight,
  Columns2,
  Columns3,
  FileText,
  Folder,
  FolderOpen,
  FolderPlus,
  Inbox,
  Lock,
  NotebookPen,
  Pencil,
  Pin,
  Plus,
  Search,
  Star,
  Tag,
  Trash2,
  X,
} from '@lucide/vue'
import type { Note, NoteCategory } from '../types'
import NoteEditor from './NoteEditor.vue'
import { htmlToPlainText, isNoteHtmlEmpty } from '../lib/noteHtml'
import {
  addNoteCategory,
  categoryById,
  descendantCategoryIds,
  newNote,
  notesCountInCategory,
  removeNote,
  removeNoteCategory,
  requestConfirm,
  selectNote,
  setNotesCategoryFilter,
  setNotesLayout,
  state,
  updateNote,
  updateNoteCategory,
} from '../store/plan'

interface CategoryNode {
  category: NoteCategory
  depth: number
  children: CategoryNode[]
}

interface CategoryRow {
  category: NoteCategory
  depth: number
  hasChildren: boolean
  count: number
}

interface CategoryDialogState {
  mode: 'create' | 'edit'
  id: number | null
  parentId: number | null
  name: string
}

const query = ref('')
const tagFilter = ref('')
const tagInput = ref('')
const collapsedIds = ref<Set<number>>(new Set())
const categoryDialog = ref<CategoryDialogState | null>(null)
const categoryNameInput = ref<HTMLInputElement | null>(null)
const readOnly = ref(window.localStorage.getItem('shiguang.notes.readonly') === '1')
watch(readOnly, (value) => {
  window.localStorage.setItem('shiguang.notes.readonly', value ? '1' : '0')
})

const activeCategoryIds = computed(() => new Set(state.noteCategories.map((category) => category.id)))

function effectiveParentId(category: NoteCategory): number | null {
  return category.parentId !== null && activeCategoryIds.value.has(category.parentId)
    ? category.parentId
    : null
}

const categoryTree = computed<CategoryNode[]>(() => {
  const build = (parentId: number | null, depth: number): CategoryNode[] =>
    state.noteCategories
      .filter((category) => effectiveParentId(category) === parentId)
      .sort((a, b) => a.sortOrder - b.sortOrder || a.id - b.id)
      .map((category) => ({
        category,
        depth,
        children: build(category.id, depth + 1),
      }))
  return build(null, 0)
})

const flatTree = computed<Array<{ category: NoteCategory; depth: number }>>(() => {
  const result: Array<{ category: NoteCategory; depth: number }> = []
  const walk = (nodes: CategoryNode[]) => {
    for (const node of nodes) {
      result.push({ category: node.category, depth: node.depth })
      walk(node.children)
    }
  }
  walk(categoryTree.value)
  return result
})

const categoryRows = computed<CategoryRow[]>(() => {
  const rows: CategoryRow[] = []
  const walk = (nodes: CategoryNode[]) => {
    for (const node of nodes) {
      rows.push({
        category: node.category,
        depth: node.depth,
        hasChildren: node.children.length > 0,
        count: notesCountInCategory(node.category.id),
      })
      if (!collapsedIds.value.has(node.category.id)) walk(node.children)
    }
  }
  walk(categoryTree.value)
  return rows
})

function toggleCollapse(id: number): void {
  const next = new Set(collapsedIds.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  collapsedIds.value = next
}

const totalCount = computed(() => state.notes.length)
const favoriteCount = computed(() => state.notes.filter((note) => note.favorite).length)
const uncategorizedCount = computed(
  () =>
    state.notes.filter(
      (note) => note.categoryId === null || !activeCategoryIds.value.has(note.categoryId),
    ).length,
)

const filterTitle = computed(() => {
  const filter = state.notesCategoryFilter
  if (filter === 'all') return '全部记事'
  if (filter === 'favorite') return '收藏'
  if (filter === 'uncategorized') return '未分类'
  return categoryById(filter)?.name ?? '分类'
})

const scopedNotes = computed<Note[]>(() => {
  const filter = state.notesCategoryFilter
  if (filter === 'all') return state.notes
  if (filter === 'favorite') return state.notes.filter((note) => note.favorite)
  if (filter === 'uncategorized') {
    return state.notes.filter(
      (note) => note.categoryId === null || !activeCategoryIds.value.has(note.categoryId),
    )
  }
  const ids = new Set(descendantCategoryIds(filter))
  return state.notes.filter((note) => note.categoryId !== null && ids.has(note.categoryId))
})

const allTags = computed(() =>
  Array.from(new Set(state.notes.flatMap((note) => note.tags))).sort((a, b) =>
    a.localeCompare(b, 'zh-CN'),
  ),
)

watch(allTags, (tags) => {
  if (tagFilter.value && !tags.includes(tagFilter.value)) tagFilter.value = ''
})

const filteredNotes = computed<Note[]>(() => {
  let list = scopedNotes.value
  if (tagFilter.value) list = list.filter((note) => note.tags.includes(tagFilter.value))
  const keyword = query.value.trim().toLowerCase()
  if (keyword) {
    list = list.filter((note) =>
      `${note.title}\n${htmlToPlainText(note.content)}\n${note.tags.join(' ')}`
        .toLowerCase()
        .includes(keyword),
    )
  }
  return [...list].sort(
    (a, b) =>
      Number(b.pinned) - Number(a.pinned) ||
      b.updatedAt.localeCompare(a.updatedAt) ||
      b.id - a.id,
  )
})

const activeNote = computed<Note | null>(
  () => state.notes.find((note) => note.id === state.activeNoteId) ?? null,
)
const activeCategoryName = computed(() =>
  activeNote.value ? categoryById(activeNote.value.categoryId)?.name ?? '未分类' : '',
)
function startNewNote(): void {
  readOnly.value = false
  void newNote()
}

function ensureSelection(): void {
  const list = filteredNotes.value
  if (!list.some((note) => note.id === state.activeNoteId)) {
    state.activeNoteId = list[0]?.id ?? null
  }
}

watch([() => state.notesCategoryFilter, tagFilter, query], ensureSelection)
watch(filteredNotes, (list) => {
  if (state.activeNoteId === null && list.length) {
    state.activeNoteId = list[0].id
  } else if (
    state.activeNoteId !== null &&
    !state.notes.some((note) => note.id === state.activeNoteId)
  ) {
    state.activeNoteId = list[0]?.id ?? null
  }
})
ensureSelection()

function noteTitle(note: Note): string {
  return note.title.trim() || '无标题记事'
}

function noteSnippet(note: Note): string {
  const text = htmlToPlainText(note.content).replace(/\s+/g, ' ').trim()
  if (text) return text
  return isNoteHtmlEmpty(note.content) ? '暂无内容' : '图片记事'
}

function formatTime(iso: string): string {
  if (!iso) return '刚刚'
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return ''
  const now = new Date()
  if (date.toDateString() === now.toDateString()) {
    return date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })
  }
  if (date.getFullYear() === now.getFullYear()) {
    return `${date.getMonth() + 1}月${date.getDate()}日`
  }
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
}

function onTitleInput(event: Event): void {
  if (!activeNote.value || readOnly.value) return
  updateNote(activeNote.value.id, { title: (event.target as HTMLInputElement).value })
}

function onEditorUpdate(html: string): void {
  if (!activeNote.value || readOnly.value) return
  updateNote(activeNote.value.id, { content: html })
}

function togglePin(): void {
  if (!activeNote.value || readOnly.value) return
  updateNote(activeNote.value.id, { pinned: !activeNote.value.pinned })
}

function toggleFavorite(): void {
  if (!activeNote.value || readOnly.value) return
  updateNote(activeNote.value.id, { favorite: !activeNote.value.favorite })
}

function onCategoryChange(event: Event): void {
  const note = activeNote.value
  if (!note || readOnly.value) return
  const value = (event.target as HTMLSelectElement).value
  const categoryId = value ? Number(value) : null
  updateNote(note.id, { categoryId })
  const filter = state.notesCategoryFilter
  if (typeof filter === 'number' || filter === 'uncategorized') {
    state.notesCategoryFilter = categoryId !== null ? categoryId : 'uncategorized'
  }
}

function addTag(): void {
  const note = activeNote.value
  if (!note || readOnly.value) return
  const raw = tagInput.value.trim().replace(/^#+/, '').trim()
  if (!raw) {
    tagInput.value = ''
    return
  }
  const tag = raw.slice(0, 24)
  if (!note.tags.includes(tag)) {
    updateNote(note.id, { tags: [...note.tags, tag] })
  }
  tagInput.value = ''
}

function onTagKeydown(event: KeyboardEvent): void {
  if (readOnly.value) return
  if (event.key === 'Enter' || event.key === ',') {
    event.preventDefault()
    addTag()
    return
  }
  if (event.key === 'Backspace' && !tagInput.value && activeNote.value?.tags.length) {
    updateNote(activeNote.value.id, { tags: activeNote.value.tags.slice(0, -1) })
  }
}

function removeTag(tag: string): void {
  if (!activeNote.value || readOnly.value) return
  updateNote(activeNote.value.id, {
    tags: activeNote.value.tags.filter((item) => item !== tag),
  })
}

function deleteActiveNote(): void {
  const note = activeNote.value
  if (!note || readOnly.value) return
  const title = noteTitle(note)
  requestConfirm(
    {
      title: '删除记事',
      message: `确定删除「${title}」吗？此操作无法撤销。`,
      confirmText: '删除',
    },
    () => {
      void removeNote(note.id)
    },
  )
}

function onTagFilterChange(event: Event): void {
  tagFilter.value = (event.target as HTMLSelectElement).value
}

function onParentChange(event: Event): void {
  if (!categoryDialog.value) return
  const value = (event.target as HTMLSelectElement).value
  categoryDialog.value.parentId = value ? Number(value) : null
}

function openNewCategory(parentId: number | null = null): void {
  categoryDialog.value = { mode: 'create', id: null, parentId, name: '' }
  void nextTick(() => categoryNameInput.value?.focus())
}

function openEditCategory(category: NoteCategory): void {
  categoryDialog.value = {
    mode: 'edit',
    id: category.id,
    parentId: category.parentId,
    name: category.name,
  }
  void nextTick(() => categoryNameInput.value?.focus())
}

const parentOptions = computed(() => {
  const dialog = categoryDialog.value
  if (!dialog) return []
  const excluded =
    dialog.mode === 'edit' && dialog.id !== null
      ? new Set(descendantCategoryIds(dialog.id))
      : new Set<number>()
  return flatTree.value.filter((item) => !excluded.has(item.category.id))
})

const categoryDialogTitle = computed(() => {
  const dialog = categoryDialog.value
  if (!dialog) return ''
  if (dialog.mode === 'edit') return '编辑分类'
  return dialog.parentId !== null ? '新建子分类' : '新建分类'
})

async function saveCategoryDialog(): Promise<void> {
  const dialog = categoryDialog.value
  if (!dialog || !dialog.name.trim()) return
  let ok = false
  if (dialog.mode === 'create') {
    ok = await addNoteCategory(dialog.name, dialog.parentId)
  } else if (dialog.id !== null) {
    ok = await updateNoteCategory(dialog.id, dialog.name, dialog.parentId)
  }
  if (ok) categoryDialog.value = null
}

function categoryOptionLabel(item: { category: NoteCategory; depth: number }): string {
  const prefix = item.depth > 0 ? `${'　'.repeat(item.depth - 1)}└ ` : ''
  return `${prefix}${item.category.name}`
}
</script>

<template>
  <section class="notes-view" :class="`layout-${state.notesLayout}`">
    <div class="notes-left">
      <aside class="panel categories-panel">
        <header class="cat-head">
          <div class="cat-title">
            <FolderOpen :size="15" :stroke-width="1.9" />
            分类
          </div>
          <button class="mini-icon-btn" title="新建分类" @click="openNewCategory(null)">
            <FolderPlus :size="15" :stroke-width="1.9" />
          </button>
        </header>
        <div class="cat-scroll">
          <button
            class="cat-smart"
            :class="{ active: state.notesCategoryFilter === 'all' }"
            @click="setNotesCategoryFilter('all')"
          >
            <FileText :size="14" :stroke-width="1.9" />
            <span>全部记事</span>
            <em>{{ totalCount }}</em>
          </button>
          <button
            class="cat-smart"
            :class="{ active: state.notesCategoryFilter === 'favorite' }"
            @click="setNotesCategoryFilter('favorite')"
          >
            <Star :size="14" :stroke-width="1.9" />
            <span>收藏</span>
            <em>{{ favoriteCount }}</em>
          </button>
          <button
            class="cat-smart"
            :class="{ active: state.notesCategoryFilter === 'uncategorized' }"
            @click="setNotesCategoryFilter('uncategorized')"
          >
            <Inbox :size="14" :stroke-width="1.9" />
            <span>未分类</span>
            <em>{{ uncategorizedCount }}</em>
          </button>

          <div class="cat-divider"></div>

          <div
            v-for="row in categoryRows"
            :key="row.category.id"
            class="cat-row"
            :class="{ active: state.notesCategoryFilter === row.category.id }"
            :style="{ paddingLeft: `${6 + row.depth * 13}px` }"
            @click="setNotesCategoryFilter(row.category.id)"
          >
            <button
              v-if="row.hasChildren"
              class="cat-toggle"
              :title="collapsedIds.has(row.category.id) ? '展开' : '折叠'"
              @click.stop="toggleCollapse(row.category.id)"
            >
              <ChevronRight v-if="collapsedIds.has(row.category.id)" :size="12" :stroke-width="2.2" />
              <ChevronDown v-else :size="12" :stroke-width="2.2" />
            </button>
            <span v-else class="cat-toggle-space"></span>
            <Folder :size="13" :stroke-width="1.9" class="cat-folder" />
            <span class="cat-name" :title="row.category.name">{{ row.category.name }}</span>
            <span class="cat-count">{{ row.count }}</span>
            <span class="cat-actions">
              <button title="新建子分类" @click.stop="openNewCategory(row.category.id)">
                <FolderPlus :size="12" :stroke-width="1.9" />
              </button>
              <button title="编辑分类" @click.stop="openEditCategory(row.category)">
                <Pencil :size="12" :stroke-width="1.9" />
              </button>
              <button title="删除分类" @click.stop="removeNoteCategory(row.category.id)">
                <Trash2 :size="12" :stroke-width="1.9" />
              </button>
            </span>
          </div>

          <div v-if="!categoryRows.length" class="cat-empty">
            <p>还没有自定义分类</p>
            <button class="text-link" @click="openNewCategory(null)">新建分类</button>
          </div>
        </div>
      </aside>

      <aside class="panel list-panel">
        <header class="list-head">
          <div class="list-title-row">
            <h2>{{ filterTitle }}</h2>
            <div class="list-tools">
              <button
                class="layout-btn"
                :class="{ active: state.notesLayout === 'three' }"
                title="三栏布局"
                @click="setNotesLayout('three')"
              >
                <Columns3 :size="15" :stroke-width="1.9" />
              </button>
              <button
                class="layout-btn"
                :class="{ active: state.notesLayout === 'two' }"
                title="两栏布局"
                @click="setNotesLayout('two')"
              >
                <Columns2 :size="15" :stroke-width="1.9" />
              </button>
              <button class="new-note-btn" @click="startNewNote">
                <Plus :size="14" :stroke-width="2.4" />
                新建
              </button>
            </div>
          </div>
          <div class="list-search-row">
            <label class="notes-search">
              <Search :size="14" :stroke-width="1.9" />
              <input v-model="query" type="text" placeholder="搜索记事…" />
              <button v-if="query" title="清空" @click="query = ''">
                <X :size="12" :stroke-width="2.2" />
              </button>
            </label>
            <select
              v-if="allTags.length"
              class="tag-filter"
              :value="tagFilter"
              title="按标签筛选"
              @change="onTagFilterChange"
            >
              <option value="">全部标签</option>
              <option v-for="tag in allTags" :key="tag" :value="tag">#{{ tag }}</option>
            </select>
          </div>
        </header>

        <div class="note-list">
          <button
            v-for="note in filteredNotes"
            :key="note.id"
            class="note-row"
            :class="{ active: note.id === state.activeNoteId }"
            @click="selectNote(note.id)"
          >
            <span class="note-row-top">
              <span class="note-row-title">{{ noteTitle(note) }}</span>
              <span class="note-row-flags">
                <Pin v-if="note.pinned" :size="11" :stroke-width="2.1" />
                <Star v-if="note.favorite" :size="11" :stroke-width="2" fill="currentColor" />
              </span>
            </span>
            <span class="note-row-snippet">{{ noteSnippet(note) }}</span>
            <span class="note-row-foot">
              <span class="note-row-time">{{ formatTime(note.updatedAt) }}</span>
              <span v-for="tag in note.tags.slice(0, 2)" :key="tag" class="note-row-tag">
                #{{ tag }}
              </span>
              <span v-if="note.tags.length > 2" class="note-row-tag">+{{ note.tags.length - 2 }}</span>
            </span>
          </button>

          <div v-if="!filteredNotes.length" class="list-empty">
            <div class="list-empty-icon"><NotebookPen :size="20" :stroke-width="1.6" /></div>
            <p>{{ query || tagFilter ? '没有匹配的记事' : '这里还没有记事' }}</p>
            <button v-if="!query && !tagFilter" class="ghost-mini-btn" @click="startNewNote">
              <Plus :size="13" :stroke-width="2.3" />
              新建记事
            </button>
          </div>
        </div>
      </aside>
    </div>

    <article class="panel editor-panel">
      <div v-if="!activeNote" class="editor-empty">
        <div class="editor-empty-icon"><NotebookPen :size="26" :stroke-width="1.5" /></div>
        <h3>选择或新建一篇记事</h3>
        <p>记事不再绑定日期，可以按分类整理，也可以加上标签、置顶或收藏。</p>
        <button class="primary-mini-btn" @click="startNewNote">
          <Plus :size="15" :stroke-width="2.4" />
          新建记事
        </button>
      </div>

      <template v-else>
        <header class="editor-head">
          <input
            class="title-input"
            :value="activeNote.title"
            type="text"
            placeholder="无标题记事"
            maxlength="120"
            :readonly="readOnly"
            @input="onTitleInput"
          />
          <div class="editor-actions">
            <button
              class="tool-btn"
              :class="{ active: activeNote.pinned }"
              :title="activeNote.pinned ? '取消置顶' : '置顶记事'"
              :disabled="readOnly"
              @click="togglePin"
            >
              <Pin :size="16" :stroke-width="1.9" />
            </button>
            <button
              class="tool-btn favorite"
              :class="{ active: activeNote.favorite }"
              :title="activeNote.favorite ? '取消收藏' : '收藏记事'"
              :disabled="readOnly"
              @click="toggleFavorite"
            >
              <Star :size="16" :stroke-width="1.9" :fill="activeNote.favorite ? 'currentColor' : 'none'" />
            </button>
            <button class="tool-btn danger" title="删除记事" :disabled="readOnly" @click="deleteActiveNote">
              <Trash2 :size="16" :stroke-width="1.9" />
            </button>
          </div>
        </header>

        <div class="editor-meta">
          <label class="category-field">
            <Folder :size="13" :stroke-width="1.9" />
            <span>分类</span>
            <select :value="activeNote.categoryId ?? ''" :disabled="readOnly" @change="onCategoryChange">
              <option value="">未分类</option>
              <option
                v-for="item in flatTree"
                :key="item.category.id"
                :value="item.category.id"
              >
                {{ categoryOptionLabel(item) }}
              </option>
            </select>
          </label>
          <div class="editor-meta-right">
            <button
              type="button"
              class="readonly-toggle"
              :class="{ active: readOnly }"
              :aria-pressed="readOnly"
              :title="readOnly ? '退出只读模式' : '进入只读模式（隐藏工具栏并禁止编辑）'"
              @click="readOnly = !readOnly"
            >
              <Lock v-if="readOnly" :size="12" :stroke-width="2" />
              <Pencil v-else :size="12" :stroke-width="2" />
              {{ readOnly ? '退出只读' : '只读模式' }}
            </button>
            <span class="editor-time">更新于 {{ formatTime(activeNote.updatedAt) }}</span>
          </div>
        </div>

        <div v-if="!readOnly || activeNote.tags.length" class="editor-tags">
          <Tag :size="13" :stroke-width="1.9" class="tag-icon" />
          <span v-for="tag in activeNote.tags" :key="tag" class="tag-chip">
            #{{ tag }}
            <button v-if="!readOnly" title="移除标签" @click="removeTag(tag)">
              <X :size="10" :stroke-width="2.4" />
            </button>
          </span>
          <input
            v-if="!readOnly"
            v-model="tagInput"
            class="tag-input"
            type="text"
            placeholder="添加标签，回车确认"
            maxlength="24"
            @keydown="onTagKeydown"
            @blur="addTag"
          />
        </div>

        <NoteEditor
          :key="activeNote.id"
          :model-value="activeNote.content"
          :read-only="readOnly"
          @update:model-value="onEditorUpdate"
        />

        <footer class="editor-foot">
          <span>{{ htmlToPlainText(activeNote.content).length }} 字</span>
          <span class="foot-dot"></span>
          <span>{{ activeCategoryName }}</span>
          <span class="foot-spacer"></span>
          <span>{{ readOnly ? '只读模式' : '自动保存' }}</span>
        </footer>
      </template>
    </article>

    <Teleport to="body">
      <Transition name="modal">
        <div
          v-if="categoryDialog"
          class="category-scrim"
          @click.self="categoryDialog = null"
        >
          <form class="category-dialog" @submit.prevent="saveCategoryDialog">
            <header class="category-dialog-head">
              <h3>{{ categoryDialogTitle }}</h3>
              <button type="button" class="mini-icon-btn" title="关闭" @click="categoryDialog = null">
                <X :size="16" :stroke-width="2" />
              </button>
            </header>
            <label class="dialog-field">
              <span>分类名称</span>
              <input
                ref="categoryNameInput"
                v-model="categoryDialog.name"
                type="text"
                maxlength="40"
                placeholder="例如：工作、读书、灵感"
              />
            </label>
            <label class="dialog-field">
              <span>上级分类</span>
              <select :value="categoryDialog.parentId ?? ''" @change="onParentChange">
                <option value="">无（顶层分类）</option>
                <option
                  v-for="item in parentOptions"
                  :key="item.category.id"
                  :value="item.category.id"
                >
                  {{ categoryOptionLabel(item) }}
                </option>
              </select>
            </label>
            <footer class="category-dialog-foot">
              <button type="button" class="ghost-mini-btn" @click="categoryDialog = null">
                取消
              </button>
              <button type="submit" class="primary-mini-btn" :disabled="!categoryDialog.name.trim()">
                保存
              </button>
            </footer>
          </form>
        </div>
      </Transition>
    </Teleport>
  </section>
</template>

<style scoped>
.notes-view {
  display: grid;
  grid-template-columns: minmax(0, 560px) minmax(0, 1fr);
  gap: 12px;
  height: 100%;
  min-height: 0;
  padding-top: 4px;
  animation: fadeUp 0.4s var(--ease-out) both;
}

.notes-view.layout-two {
  grid-template-columns: minmax(0, 380px) minmax(0, 1fr);
}

.notes-left {
  display: grid;
  grid-template-columns: 208px minmax(0, 1fr);
  gap: 12px;
  min-width: 0;
  min-height: 0;
}

.layout-two .notes-left {
  grid-template-columns: minmax(0, 1fr);
  grid-template-rows: minmax(130px, 42%) minmax(0, 1fr);
  gap: 10px;
}

.panel {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  border-radius: 20px;
  border: 1px solid var(--border);
  background: color-mix(in srgb, var(--surface-solid) 94%, transparent);
  box-shadow: var(--shadow-card);
  overflow: hidden;
}

.categories-panel {
  background: color-mix(in srgb, var(--surface-solid) 88%, transparent);
}

.cat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 10px 8px 14px;
  flex: none;
}

.cat-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--text-2);
}

.mini-icon-btn {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  color: var(--text-3);
  transition: color 0.16s var(--ease-soft), background-color 0.16s var(--ease-soft);
}

.mini-icon-btn:hover {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.cat-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0 6px 10px;
}

.cat-smart {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  height: 32px;
  padding: 0 9px;
  border-radius: 9px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--text-2);
  text-align: left;
  transition: background-color 0.16s var(--ease-soft), color 0.16s var(--ease-soft);
}

.cat-smart span {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cat-smart em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-3);
  font-variant-numeric: tabular-nums;
}

.cat-smart:hover,
.cat-row:hover {
  background: var(--surface-2);
}

.cat-smart.active {
  color: var(--accent-text);
  background: var(--accent-soft);
  font-weight: 600;
}

.cat-smart.active em {
  color: var(--accent-text);
  opacity: 0.75;
}

.cat-divider {
  height: 1px;
  margin: 7px 6px;
  background: var(--border);
}

.cat-row {
  position: relative;
  display: flex;
  align-items: center;
  gap: 5px;
  height: 31px;
  padding-right: 5px;
  border-radius: 9px;
  font-size: 12.5px;
  color: var(--text-2);
  cursor: pointer;
  transition: background-color 0.16s var(--ease-soft), color 0.16s var(--ease-soft);
}

.cat-row.active {
  color: var(--accent-text);
  background: var(--accent-soft);
  font-weight: 600;
}

.cat-toggle,
.cat-toggle-space {
  display: grid;
  place-items: center;
  width: 16px;
  height: 16px;
  flex: none;
  color: var(--text-3);
}

.cat-toggle:hover {
  color: var(--text);
}

.cat-folder {
  flex: none;
  color: var(--text-3);
}

.cat-row.active .cat-folder {
  color: var(--accent-text);
}

.cat-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cat-count {
  flex: none;
  font-size: 11px;
  color: var(--text-3);
  font-variant-numeric: tabular-nums;
  transition: opacity 0.15s var(--ease-soft);
}

.cat-actions {
  position: absolute;
  right: 4px;
  top: 50%;
  display: flex;
  gap: 1px;
  transform: translateY(-50%);
  padding-left: 8px;
  border-radius: 7px;
  background: linear-gradient(90deg, transparent, var(--surface-solid) 14px);
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.15s var(--ease-soft);
}

.cat-row:hover .cat-actions,
.cat-row:focus-within .cat-actions {
  opacity: 1;
  pointer-events: auto;
}

.cat-row:hover .cat-count,
.cat-row:focus-within .cat-count {
  opacity: 0;
}

.cat-actions button {
  display: grid;
  place-items: center;
  width: 20px;
  height: 22px;
  border-radius: 6px;
  color: var(--text-3);
}

.cat-actions button:hover {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.cat-actions button:last-child:hover {
  color: var(--rose);
  background: var(--rose-soft);
}

.cat-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  padding: 22px 8px 12px;
  font-size: 11.5px;
  color: var(--text-3);
  text-align: center;
}

.text-link {
  color: var(--accent-text);
  font-size: 12px;
  font-weight: 600;
}

.list-head {
  flex: none;
  padding: 12px 12px 10px;
  border-bottom: 1px solid var(--border);
}

.list-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 9px;
}

.list-title-row h2 {
  margin: 0;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 15px;
  font-weight: 700;
  color: var(--text);
}

.list-tools {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: none;
}

.layout-btn {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: 8px;
  color: var(--text-3);
  transition: color 0.16s var(--ease-soft), background-color 0.16s var(--ease-soft);
}

.layout-btn:hover {
  color: var(--text);
  background: var(--surface-2);
}

.layout-btn.active {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.new-note-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 28px;
  padding: 0 9px;
  margin-left: 2px;
  border-radius: 9px;
  font-size: 12px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  box-shadow: 0 6px 14px -8px var(--accent);
  transition: transform 0.16s var(--ease-out), opacity 0.16s var(--ease-soft);
}

.new-note-btn:hover {
  transform: translateY(-1px);
}

.list-search-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.notes-search {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 1;
  min-width: 0;
  height: 31px;
  padding: 0 9px;
  border-radius: 9px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  color: var(--text-3);
  transition: border-color 0.16s var(--ease-soft);
}

.notes-search:focus-within {
  border-color: color-mix(in srgb, var(--accent) 55%, var(--border));
}

.notes-search input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--text);
  font-size: 12px;
}

.notes-search button {
  display: grid;
  place-items: center;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  color: var(--text-3);
}

.notes-search button:hover {
  color: var(--text);
  background: var(--surface-3);
}

.tag-filter {
  flex: none;
  max-width: 112px;
  height: 31px;
  padding: 0 24px 0 9px;
  border-radius: 9px;
  border: 1px solid var(--border);
  background-color: var(--surface-2);
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%237c8594' stroke-width='2.4' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpolyline points='6 9 12 15 18 9'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 7px center;
  background-size: 10px;
  color: var(--text-2);
  font-size: 11.5px;
  line-height: 1;
  outline: 0;
  box-shadow: none;
  -webkit-appearance: none;
  appearance: none;
  cursor: pointer;
  transition: border-color 0.16s var(--ease-soft), color 0.16s var(--ease-soft);
}

.tag-filter:hover {
  color: var(--text);
  border-color: var(--border-strong);
}

.tag-filter:focus {
  border-color: var(--accent);
}

.tag-filter option {
  background: var(--surface-solid);
  color: var(--text);
}

.note-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 8px;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.note-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  padding: 9px 10px;
  border-radius: 11px;
  border: 1px solid transparent;
  text-align: left;
  transition: background-color 0.16s var(--ease-soft), border-color 0.16s var(--ease-soft);
}

.note-row:hover {
  background: var(--surface-2);
}

.note-row.active {
  background: var(--accent-soft);
  border-color: color-mix(in srgb, var(--accent) 30%, transparent);
}

.note-row-top {
  display: flex;
  align-items: center;
  gap: 6px;
}

.note-row-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.note-row-flags {
  display: flex;
  align-items: center;
  gap: 3px;
  flex: none;
  color: var(--accent-text);
}

.note-row-snippet {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--text-2);
  word-break: break-word;
}

.note-row-foot {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  overflow: hidden;
  font-size: 10.5px;
  color: var(--text-3);
}

.note-row-time {
  flex: none;
}

.note-row-tag {
  flex: none;
  max-width: 78px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 0 5px;
  border-radius: 5px;
  background: var(--surface-2);
  color: var(--text-2);
}

.list-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 28px 12px;
  text-align: center;
  color: var(--text-3);
  font-size: 12px;
}

.list-empty-icon,
.editor-empty-icon {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  border-radius: 14px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.ghost-mini-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  height: 31px;
  padding: 0 12px;
  border-radius: 9px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  color: var(--text-2);
  font-size: 12px;
  font-weight: 600;
  transition: border-color 0.16s var(--ease-soft), color 0.16s var(--ease-soft);
}

.ghost-mini-btn:hover {
  color: var(--text);
  border-color: var(--border-strong);
}

.primary-mini-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 32px;
  padding: 0 14px;
  border-radius: 9px;
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  box-shadow: 0 8px 16px -10px var(--accent);
  transition: transform 0.16s var(--ease-out), opacity 0.16s var(--ease-soft);
}

.primary-mini-btn:hover:not(:disabled) {
  transform: translateY(-1px);
}

.primary-mini-btn:disabled {
  opacity: 0.45;
  cursor: default;
}

.editor-panel {
  background: color-mix(in srgb, var(--surface-solid) 96%, transparent);
}

.editor-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 40px 32px;
  text-align: center;
}

.editor-empty-icon {
  width: 56px;
  height: 56px;
  border-radius: 18px;
}

.editor-empty h3 {
  margin: 2px 0 0;
  font-size: 17px;
  font-weight: 700;
  color: var(--text);
}

.editor-empty p {
  margin: 0 0 6px;
  max-width: 320px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--text-3);
}

.editor-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 16px 18px 8px 24px;
  flex: none;
}

.title-input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--text);
  font-size: 24px;
  font-weight: 700;
  line-height: 1.35;
  letter-spacing: -0.01em;
}

.title-input::placeholder {
  color: var(--text-3);
  opacity: 0.6;
}

.title-input[readonly] {
  cursor: default;
}

.editor-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: none;
}

.tool-btn {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  color: var(--text-3);
  transition: color 0.16s var(--ease-soft), background-color 0.16s var(--ease-soft);
}

.tool-btn:hover:not(:disabled) {
  color: var(--text);
  background: var(--surface-2);
}

.tool-btn:disabled {
  opacity: 0.35;
  cursor: default;
}

.tool-btn.active {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.tool-btn.favorite.active {
  color: #f59e0b;
  background: color-mix(in srgb, #f59e0b 14%, transparent);
}

.tool-btn.danger:hover {
  color: var(--rose);
  background: var(--rose-soft);
}

.editor-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 2px 24px 8px;
  flex: none;
  font-size: 11.5px;
  color: var(--text-3);
}

.category-field {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  color: var(--text-3);
}

.category-field select {
  max-width: 190px;
  height: 28px;
  padding: 0 24px 0 9px;
  border-radius: 9px;
  border: 1px solid var(--border);
  background-color: var(--surface-2);
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%237c8594' stroke-width='2.4' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpolyline points='6 9 12 15 18 9'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 7px center;
  background-size: 10px;
  color: var(--text-2);
  font-size: 12px;
  line-height: 1;
  outline: 0;
  box-shadow: none;
  -webkit-appearance: none;
  appearance: none;
  cursor: pointer;
  transition: border-color 0.16s var(--ease-soft), color 0.16s var(--ease-soft),
    background-color 0.16s var(--ease-soft);
}

.category-field select:hover:not(:disabled) {
  color: var(--text);
  border-color: var(--border-strong);
}

.category-field select:focus {
  border-color: var(--accent);
}

.category-field select:disabled {
  opacity: 0.55;
  cursor: default;
}

.category-field select option {
  background: var(--surface-solid);
  color: var(--text);
}

.editor-meta-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
}

.editor-time {
  flex: none;
  white-space: nowrap;
}

.readonly-toggle {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 26px;
  padding: 0 9px;
  border-radius: 8px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  color: var(--text-2);
  font-size: 11px;
  font-weight: 500;
  transition: color 0.16s var(--ease-soft), background-color 0.16s var(--ease-soft),
    border-color 0.16s var(--ease-soft);
}

.readonly-toggle:hover {
  color: var(--text);
  border-color: var(--border-strong);
}

.readonly-toggle.active {
  color: var(--accent-text);
  border-color: color-mix(in srgb, var(--accent) 45%, var(--border));
  background: var(--accent-soft);
}

.editor-preview {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 16px 24px 24px;
  color: var(--text);
  font-size: 14px;
  line-height: 1.8;
  word-break: break-word;
}

.preview-empty {
  padding-top: 4px;
  color: var(--text-3);
  font-size: 13px;
}

.markdown-body :deep(h1),
.markdown-body :deep(h2),
.markdown-body :deep(h3),
.markdown-body :deep(h4),
.markdown-body :deep(h5),
.markdown-body :deep(h6) {
  margin: 18px 0 8px;
  font-weight: 700;
  line-height: 1.35;
  color: var(--text);
}

.markdown-body :deep(> div > :first-child) {
  margin-top: 0;
}

.markdown-body :deep(h1) {
  padding-bottom: 6px;
  border-bottom: 1px solid var(--border);
  font-size: 24px;
}

.markdown-body :deep(h2) {
  padding-bottom: 5px;
  border-bottom: 1px solid var(--border);
  font-size: 20px;
}

.markdown-body :deep(h3) {
  font-size: 17px;
}

.markdown-body :deep(h4) {
  font-size: 15px;
}

.markdown-body :deep(p) {
  margin: 0 0 10px;
}

.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  margin: 0 0 10px;
  padding-left: 1.45em;
}

.markdown-body :deep(li) {
  margin: 3px 0;
}

.markdown-body :deep(li > p) {
  margin: 0;
}

.markdown-body :deep(li > ul),
.markdown-body :deep(li > ol) {
  margin: 3px 0 0;
}

.markdown-body :deep(a) {
  color: var(--accent-text);
  text-decoration: underline;
  text-underline-offset: 2px;
}

.markdown-body :deep(a:hover) {
  opacity: 0.8;
}

.markdown-body :deep(strong) {
  font-weight: 700;
  color: var(--text);
}

.markdown-body :deep(em) {
  font-style: italic;
}

.markdown-body :deep(del) {
  color: var(--text-3);
}

.markdown-body :deep(blockquote) {
  margin: 10px 0 12px;
  padding: 6px 12px;
  border-left: 3px solid var(--accent);
  border-radius: 0 8px 8px 0;
  background: var(--accent-soft);
  color: var(--text-2);
}

.markdown-body :deep(blockquote > :last-child) {
  margin-bottom: 0;
}

.markdown-body :deep(code) {
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--surface-2);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 0.9em;
}

.markdown-body :deep(pre) {
  margin: 10px 0 14px;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  overflow-x: auto;
  line-height: 1.6;
}

.markdown-body :deep(pre code) {
  padding: 0;
  background: transparent;
  font-size: 12.5px;
  white-space: pre;
}

.markdown-body :deep(table) {
  width: 100%;
  margin: 10px 0 14px;
  border-collapse: collapse;
  font-size: 13px;
}

.markdown-body :deep(th),
.markdown-body :deep(td) {
  padding: 6px 9px;
  border: 1px solid var(--border-strong, var(--border));
  text-align: left;
  vertical-align: top;
}

.markdown-body :deep(th) {
  background: var(--surface-2);
  font-weight: 600;
}

.markdown-body :deep(tr:nth-child(even) td) {
  background: color-mix(in srgb, var(--surface-2) 55%, transparent);
}

.markdown-body :deep(hr) {
  margin: 16px 0;
  border: 0;
  border-top: 1px solid var(--border);
}

.markdown-body :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: 10px;
}

.markdown-body :deep(input[type='checkbox']) {
  margin: 0 5px 0 0;
  vertical-align: middle;
  accent-color: var(--accent);
}

.markdown-body :deep(li:has(> input[type='checkbox'])) {
  list-style: none;
  margin-left: -1.2em;
}

.editor-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-height: 34px;
  padding: 0 24px 9px;
  flex: none;
  border-bottom: 1px solid var(--border);
}

.tag-icon {
  color: var(--text-3);
  flex: none;
}

.tag-chip {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 2px 4px 2px 8px;
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--accent-text);
  font-size: 11.5px;
  font-weight: 500;
}

.tag-chip button {
  display: grid;
  place-items: center;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  color: var(--accent-text);
  opacity: 0.65;
}

.tag-chip button:hover {
  opacity: 1;
  background: color-mix(in srgb, var(--accent) 18%, transparent);
}

.tag-input {
  flex: 1;
  min-width: 120px;
  height: 26px;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--text);
  font-size: 12px;
}

.tag-input::placeholder {
  color: var(--text-3);
  opacity: 0.75;
}

.editor-content {
  flex: 1;
  min-height: 0;
  width: 100%;
  padding: 16px 24px 18px;
  border: 0;
  outline: 0;
  resize: none;
  background: transparent;
  color: var(--text);
  font-size: 14.5px;
  line-height: 1.85;
  font-family: inherit;
}

.editor-content::placeholder {
  color: var(--text-3);
  opacity: 0.65;
}

.editor-foot {
  display: flex;
  align-items: center;
  gap: 7px;
  height: 38px;
  padding: 0 24px;
  flex: none;
  border-top: 1px solid var(--border);
  font-size: 11px;
  color: var(--text-3);
}

.foot-dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: var(--text-3);
  opacity: 0.5;
}

.foot-spacer {
  flex: 1;
}

.category-scrim {
  position: fixed;
  inset: 0;
  z-index: 80;
  display: grid;
  place-items: center;
  padding: 24px;
  background: var(--scrim);
}

.category-dialog {
  width: min(400px, 100%);
  padding: 18px;
  border-radius: 18px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  box-shadow: var(--shadow-pop);
}

.category-dialog-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.category-dialog-head h3 {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
}

.dialog-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin-bottom: 12px;
  font-size: 12px;
  color: var(--text-2);
}

.dialog-field input,
.dialog-field select {
  height: 36px;
  padding: 0 10px;
  border-radius: 9px;
  border: 1px solid var(--border-strong);
  background: var(--surface-2);
  color: var(--text);
  font-size: 13px;
  outline: 0;
  box-shadow: none;
}

.dialog-field select {
  padding-right: 28px;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%237c8594' stroke-width='2.4' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpolyline points='6 9 12 15 18 9'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 9px center;
  background-size: 11px;
  -webkit-appearance: none;
  appearance: none;
  cursor: pointer;
}

.dialog-field select option {
  background: var(--surface-solid);
  color: var(--text);
}

.dialog-field input:focus,
.dialog-field select:focus {
  border-color: var(--accent);
}

.category-dialog-foot {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 16px;
}

@media (max-width: 1180px) {
  .notes-view {
    grid-template-columns: minmax(0, 500px) minmax(0, 1fr);
  }

  .notes-left {
    grid-template-columns: 184px minmax(0, 1fr);
  }
}

@media (max-width: 980px) {
  .notes-view {
    grid-template-columns: minmax(0, 44%) minmax(0, 1fr);
  }

  .notes-left {
    grid-template-columns: 160px minmax(0, 1fr);
    gap: 8px;
  }
}
</style>
