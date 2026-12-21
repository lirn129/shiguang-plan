<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { EditorContent, useEditor } from '@tiptap/vue-3'
import { Extension, mergeAttributes, Node as TiptapNode } from '@tiptap/core'
import StarterKit from '@tiptap/starter-kit'
import Underline from '@tiptap/extension-underline'
import TextStyle from '@tiptap/extension-text-style'
import Color from '@tiptap/extension-color'
import Highlight from '@tiptap/extension-highlight'
import TextAlign from '@tiptap/extension-text-align'
import Link from '@tiptap/extension-link'
import TaskList from '@tiptap/extension-task-list'
import TaskItem from '@tiptap/extension-task-item'
import Table from '@tiptap/extension-table'
import TableRow from '@tiptap/extension-table-row'
import TableHeader from '@tiptap/extension-table-header'
import TableCell from '@tiptap/extension-table-cell'
import Placeholder from '@tiptap/extension-placeholder'
import {
  AlignCenter,
  AlignLeft,
  AlignRight,
  Bold,
  Check,
  ChevronDown,
  Code,
  CodeXml,
  Heading1,
  Heading2,
  Heading3,
  Highlighter,
  Image as ImageIcon,
  Italic,
  Link as LinkIcon,
  List,
  ListChecks,
  ListOrdered,
  Minus,
  Palette,
  Pilcrow,
  Quote,
  Redo2,
  RemoveFormatting,
  Strikethrough,
  Table as TableIcon,
  Underline as UnderlineIcon,
  Undo2,
  Unlink,
  X,
} from '@lucide/vue'
import {
  NOTE_FONT_SIZES,
  NOTE_HIGHLIGHT_COLORS,
  NOTE_TEXT_COLORS,
  sanitizeNoteHtml,
} from '../lib/noteHtml'
import { attachmentDisplayUrl } from '../lib/attachments'
import { addNoteImage } from '../store/plan'

const props = defineProps<{
  modelValue: string
  readOnly: boolean
}>()

const emit = defineEmits<{
  (event: 'update:modelValue', value: string): void
}>()

declare module '@tiptap/core' {
  interface Commands<ReturnType> {
    fontSize: {
      setFontSize: (fontSize: string) => ReturnType
      unsetFontSize: () => ReturnType
    }
  }
}

const FontSize = Extension.create({
  name: 'fontSize',
  addOptions() {
    return { types: ['textStyle'] }
  },
  addGlobalAttributes() {
    return [
      {
        types: this.options.types,
        attributes: {
          fontSize: {
            default: null,
            parseHTML: (element: HTMLElement) => element.style.fontSize || null,
            renderHTML: (attributes: Record<string, unknown>) =>
              attributes.fontSize ? { style: `font-size: ${attributes.fontSize}` } : {},
          },
        },
      },
    ]
  },
  addCommands() {
    return {
      setFontSize:
        (fontSize: string) =>
        ({ chain }) =>
          chain().setMark('textStyle', { fontSize }).run(),
      unsetFontSize:
        () =>
        ({ chain }) =>
          chain().setMark('textStyle', { fontSize: null }).removeEmptyTextStyle().run(),
    }
  },
})

const AttachmentImage = TiptapNode.create({
  name: 'attachmentImage',
  group: 'block',
  atom: true,
  draggable: true,
  addAttributes() {
    return {
      id: {
        default: null,
        parseHTML: (element: HTMLElement) => element.getAttribute('data-attachment-id'),
        renderHTML: (attributes: Record<string, unknown>) =>
          attributes.id ? { 'data-attachment-id': attributes.id } : {},
      },
      alt: {
        default: '',
        parseHTML: (element: HTMLElement) => element.getAttribute('alt') || '',
        renderHTML: (attributes: Record<string, unknown>) =>
          attributes.alt ? { alt: attributes.alt } : {},
      },
    }
  },
  parseHTML() {
    return [{ tag: 'img[data-attachment-id]' }]
  },
  renderHTML({ node, HTMLAttributes }) {
    return [
      'img',
      mergeAttributes(HTMLAttributes, {
        src: attachmentDisplayUrl(String(node.attrs.id || '')),
        alt: String(node.attrs.alt || ''),
      }),
    ]
  },
})

const emitContent = (html: string): void => {
  emit('update:modelValue', sanitizeNoteHtml(html))
}

const editor = useEditor({
  content: props.modelValue?.trim() ? props.modelValue : '<p></p>',
  editable: !props.readOnly,
  extensions: [
    StarterKit.configure({ heading: { levels: [1, 2, 3] } }),
    Underline,
    TextStyle,
    Color.configure({ types: ['textStyle'] }),
    FontSize,
    Highlight.configure({ multicolor: true }),
    TextAlign.configure({ types: ['heading', 'paragraph'] }),
    Link.configure({
      openOnClick: false,
      autolink: true,
      linkOnPaste: true,
      protocols: ['http', 'https', 'mailto'],
    }),
    TaskList,
    TaskItem.configure({ nested: true }),
    Table.configure({ resizable: false }),
    TableRow,
    TableHeader,
    TableCell,
    Placeholder.configure({ placeholder: '开始写点什么…' }),
    AttachmentImage,
  ],
  editorProps: {
    attributes: {
      class: 'note-prosemirror',
      spellcheck: 'false',
    },
  },
  onUpdate: ({ editor: instance }) => {
    emitContent(instance.getHTML())
  },
  onTransaction: () => {
    tick.value += 1
  },
})

const tick = ref(0)
const toolbarRef = ref<HTMLElement | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const openPopover = ref<'color' | 'highlight' | 'link' | 'table' | null>(null)
const linkUrl = ref('')

const currentFontSize = computed(() => {
  void tick.value
  const value = editor.value?.getAttributes('textStyle')?.fontSize as string | undefined
  return value && NOTE_FONT_SIZES.some((item) => item.value === value) ? value : '14px'
})

const currentBlock = computed(() => {
  void tick.value
  const instance = editor.value
  if (!instance) return 'p'
  if (instance.isActive('heading', { level: 1 })) return 'h1'
  if (instance.isActive('heading', { level: 2 })) return 'h2'
  if (instance.isActive('heading', { level: 3 })) return 'h3'
  return 'p'
})

const currentColor = computed(() => {
  void tick.value
  const color =
    (editor.value?.getAttributes('textStyle')?.color as string | undefined) ??
    (editor.value?.getAttributes('highlight')?.color as string | undefined) ??
    ''
  return color ? String(color).toLowerCase() : ''
})

function togglePopover(name: 'color' | 'highlight' | 'link' | 'table'): void {
  if (openPopover.value === name) {
    openPopover.value = null
    return
  }
  if (name === 'link') {
    const href = editor.value?.getAttributes('link').href as string | undefined
    linkUrl.value = href || 'https://'
  }
  openPopover.value = name
}

function closePopovers(): void {
  openPopover.value = null
}

function onFontSizeChange(event: Event): void {
  const value = (event.target as HTMLSelectElement).value
  if (value === '14px') editor.value?.chain().focus().unsetFontSize().run()
  else editor.value?.chain().focus().setFontSize(value).run()
}

function onBlockChange(event: Event): void {
  const value = (event.target as HTMLSelectElement).value
  const instance = editor.value
  if (!instance) return
  if (value === 'p') instance.chain().focus().setParagraph().run()
  else if (value === 'h1') instance.chain().focus().toggleHeading({ level: 1 }).run()
  else if (value === 'h2') instance.chain().focus().toggleHeading({ level: 2 }).run()
  else if (value === 'h3') instance.chain().focus().toggleHeading({ level: 3 }).run()
}

function applyColor(value: string | null): void {
  if (value) editor.value?.chain().focus().setColor(value).run()
  else editor.value?.chain().focus().unsetColor().run()
  openPopover.value = null
}

function applyHighlight(value: string | null): void {
  if (value) editor.value?.chain().focus().unsetHighlight().setHighlight({ color: value }).run()
  else editor.value?.chain().focus().unsetHighlight().run()
  openPopover.value = null
}

function applyLink(): void {
  const instance = editor.value
  if (!instance) return
  const raw = linkUrl.value.trim()
  if (!raw) {
    removeLink()
    return
  }
  const href = /^(https?:|mailto:)/i.test(raw) ? raw : `https://${raw}`
  instance.chain().focus().extendMarkRange('link').setLink({ href }).run()
  openPopover.value = null
}

function removeLink(): void {
  editor.value?.chain().focus().extendMarkRange('link').unsetLink().run()
  openPopover.value = null
}

function openImagePicker(): void {
  fileInput.value?.click()
}

async function onFilesSelected(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  for (const file of files) {
    const saved = await addNoteImage(file)
    if (!saved) continue
    editor.value
      ?.chain()
      .focus()
      .insertContent({ type: 'attachmentImage', attrs: { id: saved.id, alt: saved.alt } })
      .run()
  }
}

function insertTable(): void {
  editor.value?.chain().focus().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run()
  openPopover.value = null
}

function openExternal(href: string): void {
  if ('__TAURI_INTERNALS__' in window) {
    import('@tauri-apps/plugin-opener')
      .then(({ openUrl }) => openUrl(href))
      .catch(() => undefined)
  } else {
    window.open(href, '_blank', 'noopener,noreferrer')
  }
}

function onEditorClick(event: MouseEvent): void {
  const target = event.target as HTMLElement | null
  const anchor = target?.closest('a[href]') as HTMLAnchorElement | null
  if (!anchor) return
  if (!props.readOnly && !event.ctrlKey && !event.metaKey) return
  event.preventDefault()
  const href = anchor.getAttribute('href') ?? ''
  if (/^(https?:|mailto:)/i.test(href)) openExternal(href)
}

function onDocumentPointerDown(event: MouseEvent): void {
  if (!openPopover.value) return
  const target = event.target as Node | null
  if (target && toolbarRef.value?.contains(target)) return
  closePopovers()
}

watch(
  () => props.readOnly,
  (value) => {
    editor.value?.setEditable(!value)
    if (value) closePopovers()
  },
)

watch(
  () => props.modelValue,
  (value) => {
    const instance = editor.value
    if (!instance || instance.isFocused) return
    const incoming = sanitizeNoteHtml(value || '')
    if (incoming === sanitizeNoteHtml(instance.getHTML())) return
    instance.commands.setContent(incoming || '<p></p>', false)
  },
)

onMounted(() => {
  document.addEventListener('mousedown', onDocumentPointerDown)
})

onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDocumentPointerDown)
  editor.value?.destroy()
})
</script>

<template>
  <div class="note-editor" :class="{ readonly: readOnly }">
    <div v-if="!readOnly && editor" ref="toolbarRef" class="note-toolbar" role="toolbar" aria-label="格式工具栏">
      <div class="tb-group">
        <button
          type="button"
          class="tb-btn"
          title="撤销（Ctrl+Z）"
          :disabled="!editor.can().undo()"
          @mousedown.prevent
          @click="editor.chain().focus().undo().run()"
        >
          <Undo2 :size="15" :stroke-width="1.9" />
        </button>
        <button
          type="button"
          class="tb-btn"
          title="重做（Ctrl+Shift+Z）"
          :disabled="!editor.can().redo()"
          @mousedown.prevent
          @click="editor.chain().focus().redo().run()"
        >
          <Redo2 :size="15" :stroke-width="1.9" />
        </button>
      </div>

      <span class="tb-sep"></span>

      <div class="tb-group">
        <label class="tb-select-wrap" title="标题级别">
          <span class="tb-select-icon">
            <Heading1 v-if="currentBlock === 'h1'" :size="14" :stroke-width="2" />
            <Heading2 v-else-if="currentBlock === 'h2'" :size="14" :stroke-width="2" />
            <Heading3 v-else-if="currentBlock === 'h3'" :size="14" :stroke-width="2" />
            <Pilcrow v-else :size="14" :stroke-width="2" />
          </span>
          <select class="tb-select block-select" :value="currentBlock" @change="onBlockChange">
            <option value="p">正文</option>
            <option value="h1">标题 1</option>
            <option value="h2">标题 2</option>
            <option value="h3">标题 3</option>
          </select>
          <ChevronDown :size="11" :stroke-width="2.2" class="tb-select-arrow" />
        </label>
        <label class="tb-select-wrap" title="字号">
          <span class="tb-select-prefix">A</span>
          <select class="tb-select size-select" :value="currentFontSize" @change="onFontSizeChange">
            <option v-for="item in NOTE_FONT_SIZES" :key="item.key" :value="item.value">
              {{ item.label }}
            </option>
          </select>
          <ChevronDown :size="11" :stroke-width="2.2" class="tb-select-arrow" />
        </label>
      </div>

      <span class="tb-sep"></span>

      <div class="tb-group">
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('bold') }"
          title="加粗（Ctrl+B）"
          @mousedown.prevent
          @click="editor.chain().focus().toggleBold().run()"
        >
          <Bold :size="15" :stroke-width="2.1" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('italic') }"
          title="斜体（Ctrl+I）"
          @mousedown.prevent
          @click="editor.chain().focus().toggleItalic().run()"
        >
          <Italic :size="15" :stroke-width="2" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('underline') }"
          title="下划线（Ctrl+U）"
          @mousedown.prevent
          @click="editor.chain().focus().toggleUnderline().run()"
        >
          <UnderlineIcon :size="15" :stroke-width="2" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('strike') }"
          title="删除线"
          @mousedown.prevent
          @click="editor.chain().focus().toggleStrike().run()"
        >
          <Strikethrough :size="15" :stroke-width="2" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('code') }"
          title="行内代码"
          @mousedown.prevent
          @click="editor.chain().focus().toggleCode().run()"
        >
          <Code :size="15" :stroke-width="2" />
        </button>
      </div>

      <span class="tb-sep"></span>

      <div class="tb-group">
        <div class="tb-pop-wrap">
          <button
            type="button"
            class="tb-btn tb-color-btn"
            :class="{ active: openPopover === 'color' || currentColor !== '' }"
            title="文字颜色"
            @mousedown.prevent
            @click="togglePopover('color')"
          >
            <Palette :size="15" :stroke-width="1.9" />
            <i class="tb-color-bar" :style="{ background: currentColor || 'var(--text)' }"></i>
            <ChevronDown :size="9" :stroke-width="2.4" />
          </button>
          <div v-if="openPopover === 'color'" class="tb-popover color-popover">
            <div class="tb-pop-title">文字颜色</div>
            <div class="palette-grid">
              <button
                v-for="color in NOTE_TEXT_COLORS"
                :key="color.key"
                type="button"
                class="swatch"
                :class="{ selected: currentColor === color.value }"
                :title="color.label"
                :style="{ '--swatch': color.value }"
                @mousedown.prevent
                @click="applyColor(color.value)"
              >
                <Check v-if="currentColor === color.value" :size="11" :stroke-width="3" />
              </button>
            </div>
            <button type="button" class="popover-text-btn" @mousedown.prevent @click="applyColor(null)">
              <X :size="12" :stroke-width="2.2" />
              默认颜色
            </button>
          </div>
        </div>

        <div class="tb-pop-wrap">
          <button
            type="button"
            class="tb-btn tb-color-btn"
            :class="{ active: openPopover === 'highlight' || editor.isActive('highlight') }"
            title="背景高亮"
            @mousedown.prevent
            @click="togglePopover('highlight')"
          >
            <Highlighter :size="15" :stroke-width="1.9" />
            <ChevronDown :size="9" :stroke-width="2.4" />
          </button>
          <div v-if="openPopover === 'highlight'" class="tb-popover color-popover">
            <div class="tb-pop-title">高亮颜色</div>
            <div class="palette-grid">
              <button
                v-for="color in NOTE_HIGHLIGHT_COLORS"
                :key="color.key"
                type="button"
                class="swatch"
                :title="color.label"
                :style="{ '--swatch': color.value }"
                @mousedown.prevent
                @click="applyHighlight(color.value)"
              ></button>
            </div>
            <button
              type="button"
              class="popover-text-btn"
              @mousedown.prevent
              @click="applyHighlight(null)"
            >
              <X :size="12" :stroke-width="2.2" />
              无高亮
            </button>
          </div>
        </div>
      </div>

      <span class="tb-sep"></span>

      <div class="tb-group">
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive({ textAlign: 'left' }) || editor.isActive('paragraph') && !editor.getAttributes('paragraph').textAlign }"
          title="左对齐"
          @mousedown.prevent
          @click="editor.chain().focus().setTextAlign('left').run()"
        >
          <AlignLeft :size="15" :stroke-width="1.9" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive({ textAlign: 'center' }) }"
          title="居中"
          @mousedown.prevent
          @click="editor.chain().focus().setTextAlign('center').run()"
        >
          <AlignCenter :size="15" :stroke-width="1.9" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive({ textAlign: 'right' }) }"
          title="右对齐"
          @mousedown.prevent
          @click="editor.chain().focus().setTextAlign('right').run()"
        >
          <AlignRight :size="15" :stroke-width="1.9" />
        </button>
      </div>

      <span class="tb-sep"></span>

      <div class="tb-group">
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('bulletList') }"
          title="无序列表"
          @mousedown.prevent
          @click="editor.chain().focus().toggleBulletList().run()"
        >
          <List :size="15" :stroke-width="1.9" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('orderedList') }"
          title="有序列表"
          @mousedown.prevent
          @click="editor.chain().focus().toggleOrderedList().run()"
        >
          <ListOrdered :size="15" :stroke-width="1.9" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('taskList') }"
          title="任务列表"
          @mousedown.prevent
          @click="editor.chain().focus().toggleTaskList().run()"
        >
          <ListChecks :size="15" :stroke-width="1.9" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('blockquote') }"
          title="引用"
          @mousedown.prevent
          @click="editor.chain().focus().toggleBlockquote().run()"
        >
          <Quote :size="15" :stroke-width="1.9" />
        </button>
        <button
          type="button"
          class="tb-btn"
          :class="{ active: editor.isActive('codeBlock') }"
          title="代码块"
          @mousedown.prevent
          @click="editor.chain().focus().toggleCodeBlock().run()"
        >
          <CodeXml :size="15" :stroke-width="1.9" />
        </button>
      </div>

      <span class="tb-sep"></span>

      <div class="tb-group">
        <div class="tb-pop-wrap">
          <button
            type="button"
            class="tb-btn"
            :class="{ active: editor.isActive('link') || openPopover === 'link' }"
            title="插入链接"
            @mousedown.prevent
            @click="togglePopover('link')"
          >
            <LinkIcon :size="15" :stroke-width="1.9" />
          </button>
          <div v-if="openPopover === 'link'" class="tb-popover link-popover">
            <div class="tb-pop-title">{{ editor.isActive('link') ? '编辑链接' : '插入链接' }}</div>
            <div class="link-row">
              <input
                v-model="linkUrl"
                type="url"
                placeholder="https://example.com"
                @keydown.enter.prevent="applyLink"
                @keydown.esc.prevent="closePopovers"
              />
              <button type="button" class="popover-primary-btn" @mousedown.prevent @click="applyLink">
                应用
              </button>
            </div>
            <button
              v-if="editor.isActive('link')"
              type="button"
              class="popover-text-btn"
              @mousedown.prevent
              @click="removeLink"
            >
              <Unlink :size="12" :stroke-width="2" />
              移除链接
            </button>
          </div>
        </div>

        <button
          type="button"
          class="tb-btn"
          title="插入图片附件"
          @mousedown.prevent
          @click="openImagePicker"
        >
          <ImageIcon :size="15" :stroke-width="1.9" />
        </button>

        <div class="tb-pop-wrap">
          <button
            type="button"
            class="tb-btn"
            :class="{ active: editor.isActive('table') || openPopover === 'table' }"
            title="表格"
            @mousedown.prevent
            @click="togglePopover('table')"
          >
            <TableIcon :size="15" :stroke-width="1.9" />
          </button>
          <div v-if="openPopover === 'table'" class="tb-popover table-popover">
            <div class="tb-pop-title">表格</div>
            <button type="button" class="popover-text-btn" @mousedown.prevent @click="insertTable">
              插入 3×3 表格
            </button>
            <template v-if="editor.isActive('table')">
              <button
                type="button"
                class="popover-text-btn"
                @mousedown.prevent
                @click="editor.chain().focus().addRowAfter().run(); closePopovers()"
              >
                在下方添加行
              </button>
              <button
                type="button"
                class="popover-text-btn"
                @mousedown.prevent
                @click="editor.chain().focus().addColumnAfter().run(); closePopovers()"
              >
                在右侧添加列
              </button>
              <button
                type="button"
                class="popover-text-btn"
                @mousedown.prevent
                @click="editor.chain().focus().deleteRow().run(); closePopovers()"
              >
                删除当前行
              </button>
              <button
                type="button"
                class="popover-text-btn"
                @mousedown.prevent
                @click="editor.chain().focus().deleteColumn().run(); closePopovers()"
              >
                删除当前列
              </button>
              <button
                type="button"
                class="popover-text-btn danger"
                @mousedown.prevent
                @click="editor.chain().focus().deleteTable().run(); closePopovers()"
              >
                删除表格
              </button>
            </template>
          </div>
        </div>

        <button
          type="button"
          class="tb-btn"
          title="分割线"
          @mousedown.prevent
          @click="editor.chain().focus().setHorizontalRule().run()"
        >
          <Minus :size="15" :stroke-width="2" />
        </button>
      </div>

      <span class="tb-sep"></span>

      <div class="tb-group">
        <button
          type="button"
          class="tb-btn"
          title="清除格式"
          @mousedown.prevent
          @click="editor.chain().focus().unsetAllMarks().clearNodes().run()"
        >
          <RemoveFormatting :size="15" :stroke-width="1.9" />
        </button>
      </div>

      <input
        ref="fileInput"
        class="hidden-file-input"
        type="file"
        accept="image/png,image/jpeg,image/webp,image/gif,image/bmp"
        multiple
        @change="onFilesSelected"
      />
    </div>

    <div class="editor-scroll" @click="onEditorClick">
      <EditorContent :editor="editor" class="note-editor-content" />
    </div>
  </div>
</template>

<style scoped>
.note-editor {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  min-width: 0;
}

.note-toolbar {
  position: relative;
  z-index: 6;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 2px;
  padding: 6px 14px;
  flex: none;
  border-bottom: 1px solid var(--border);
  background: color-mix(in srgb, var(--surface-2) 55%, transparent);
}

.tb-group {
  display: flex;
  align-items: center;
  gap: 1px;
}

.tb-sep {
  width: 1px;
  height: 20px;
  margin: 0 4px;
  background: var(--border);
}

.tb-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
  min-width: 28px;
  height: 28px;
  padding: 0 5px;
  border-radius: 7px;
  color: var(--text-2);
  transition: color 0.14s var(--ease-soft), background-color 0.14s var(--ease-soft);
}

.tb-btn:hover:not(:disabled) {
  color: var(--text);
  background: var(--surface-solid);
}

.tb-btn:disabled {
  opacity: 0.35;
  cursor: default;
}

.tb-btn.active {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.tb-color-btn {
  position: relative;
  flex-direction: column;
  gap: 0;
  padding-bottom: 5px;
}

.tb-color-btn > svg:first-child {
  margin-top: 2px;
}

.tb-color-btn > svg:last-child {
  position: absolute;
  right: 1px;
  bottom: 2px;
  opacity: 0.6;
}

.tb-color-bar {
  display: block;
  width: 14px;
  height: 2px;
  margin-top: 1px;
  border-radius: 2px;
}

.tb-select-wrap {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  height: 28px;
  padding: 0 4px 0 6px;
  border-radius: 9px;
  border: 1px solid transparent;
  color: var(--text-2);
  transition: color 0.14s var(--ease-soft), background-color 0.14s var(--ease-soft);
}

.tb-select-wrap:hover {
  color: var(--text);
  background: var(--surface-solid);
  border-color: var(--border);
}

.tb-select-wrap:focus-within {
  border-color: var(--accent);
}

.tb-select-icon,
.tb-select-prefix {
  display: grid;
  place-items: center;
  flex: none;
  font-size: 11px;
  font-weight: 700;
}

.tb-select {
  appearance: none;
  -webkit-appearance: none;
  border: 0;
  outline: 0;
  box-shadow: none;
  background: transparent;
  color: inherit;
  font-size: 11.5px;
  font-weight: 500;
  cursor: pointer;
  padding: 0 14px 0 2px;
}

.tb-select option {
  color: #1b2130;
  background: #ffffff;
}

.block-select {
  width: 48px;
}

.size-select {
  width: 40px;
}

.tb-select-arrow {
  position: absolute;
  right: 3px;
  pointer-events: none;
  opacity: 0.65;
}

.tb-pop-wrap {
  position: relative;
  display: inline-flex;
}

.tb-popover {
  position: absolute;
  top: calc(100% + 6px);
  left: 0;
  z-index: 40;
  padding: 10px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  box-shadow: 0 10px 26px -16px rgba(16, 24, 40, 0.24), 0 2px 6px rgba(16, 24, 40, 0.05);
}

.color-popover {
  width: 190px;
}

.tb-pop-title {
  margin-bottom: 8px;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-3);
}

.palette-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 6px;
}

.swatch {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 7px;
  border: 1px solid color-mix(in srgb, var(--text) 12%, transparent);
  background: var(--swatch);
  color: #fff;
  transition: transform 0.14s var(--ease-out);
}

.swatch:hover {
  transform: scale(1.08);
}

.swatch.selected {
  box-shadow: 0 0 0 2px var(--surface-solid), 0 0 0 3px var(--accent);
}

.popover-text-btn {
  display: flex;
  align-items: center;
  gap: 5px;
  width: 100%;
  margin-top: 6px;
  padding: 6px 7px;
  border-radius: 7px;
  text-align: left;
  font-size: 12px;
  color: var(--text-2);
}

.popover-text-btn:hover {
  color: var(--text);
  background: var(--surface-2);
}

.popover-text-btn.danger:hover {
  color: var(--rose);
  background: var(--rose-soft);
}

.link-popover {
  width: 300px;
}

.link-row {
  display: flex;
  gap: 6px;
}

.link-row input {
  flex: 1;
  min-width: 0;
  height: 30px;
  padding: 0 8px;
  border-radius: 8px;
  border: 1px solid var(--border-strong);
  background: var(--surface-2);
  color: var(--text);
  font-size: 12px;
  outline: 0;
}

.link-row input:focus {
  border-color: var(--accent);
}

.popover-primary-btn {
  flex: none;
  height: 30px;
  padding: 0 11px;
  border-radius: 8px;
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
}

.table-popover {
  width: 170px;
}

.table-popover .popover-text-btn {
  margin-top: 2px;
}

.table-popover .tb-pop-title {
  margin-bottom: 4px;
}

.hidden-file-input {
  display: none;
}

.editor-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 14px 24px 24px;
  cursor: text;
}

.note-editor.readonly .editor-scroll {
  cursor: default;
  padding-top: 16px;
}

.note-editor-content {
  height: 100%;
}

.note-editor-content :deep(.note-prosemirror) {
  min-height: 100%;
  outline: none;
  color: var(--text);
  font-size: 14px;
  line-height: 1.8;
  word-break: break-word;
}

.note-editor-content :deep(.note-prosemirror > :first-child) {
  margin-top: 0;
}

.note-editor-content :deep(.note-prosemirror p) {
  margin: 0 0 9px;
}

.note-editor-content :deep(.note-prosemirror h1),
.note-editor-content :deep(.note-prosemirror h2),
.note-editor-content :deep(.note-prosemirror h3) {
  margin: 16px 0 8px;
  font-weight: 700;
  line-height: 1.35;
  color: var(--text);
}

.note-editor-content :deep(.note-prosemirror h1) {
  padding-bottom: 6px;
  border-bottom: 1px solid var(--border);
  font-size: 24px;
}

.note-editor-content :deep(.note-prosemirror h2) {
  padding-bottom: 5px;
  border-bottom: 1px solid var(--border);
  font-size: 20px;
}

.note-editor-content :deep(.note-prosemirror h3) {
  font-size: 17px;
}

.note-editor-content :deep(.note-prosemirror ul),
.note-editor-content :deep(.note-prosemirror ol) {
  margin: 0 0 9px;
  padding-left: 1.45em;
}

.note-editor-content :deep(.note-prosemirror li) {
  margin: 3px 0;
}

.note-editor-content :deep(.note-prosemirror li > p) {
  margin: 0;
}

.note-editor-content :deep(.note-prosemirror blockquote) {
  margin: 9px 0 11px;
  padding: 6px 12px;
  border-left: 3px solid var(--accent);
  border-radius: 0 8px 8px 0;
  background: var(--accent-soft);
  color: var(--text-2);
}

.note-editor-content :deep(.note-prosemirror code) {
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--surface-2);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.9em;
}

.note-editor-content :deep(.note-prosemirror pre) {
  margin: 9px 0 12px;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  overflow-x: auto;
  line-height: 1.6;
}

.note-editor-content :deep(.note-prosemirror pre code) {
  padding: 0;
  background: transparent;
  font-size: 12.5px;
}

.note-editor-content :deep(.note-prosemirror a) {
  color: var(--accent-text);
  text-decoration: underline;
  text-underline-offset: 2px;
  cursor: pointer;
}

.note-editor-content :deep(.note-prosemirror mark) {
  padding: 0 2px;
  border-radius: 3px;
  color: #1f2937;
}

.note-editor-content :deep(.note-prosemirror hr) {
  margin: 14px 0;
  border: 0;
  border-top: 1px solid var(--border);
}

.note-editor-content :deep(.note-prosemirror img) {
  display: block;
  max-width: 100%;
  height: auto;
  margin: 10px 0;
  border-radius: 10px;
  border: 1px solid var(--border);
}

.note-editor-content :deep(.note-prosemirror table) {
  width: 100%;
  margin: 10px 0 14px;
  border-collapse: collapse;
  table-layout: fixed;
  overflow: hidden;
}

.note-editor-content :deep(.note-prosemirror th),
.note-editor-content :deep(.note-prosemirror td) {
  position: relative;
  min-width: 60px;
  padding: 6px 9px;
  border: 1px solid var(--border-strong, var(--border));
  vertical-align: top;
  text-align: left;
}

.note-editor-content :deep(.note-prosemirror th) {
  background: var(--surface-2);
  font-weight: 600;
}

.note-editor-content :deep(.note-prosemirror th p),
.note-editor-content :deep(.note-prosemirror td p) {
  margin: 0;
}

.note-editor-content :deep(.note-prosemirror .selectedCell::after) {
  content: '';
  position: absolute;
  inset: 0;
  pointer-events: none;
  background: color-mix(in srgb, var(--accent) 12%, transparent);
}

.note-editor-content :deep(.note-prosemirror ul[data-type='taskList']) {
  list-style: none;
  padding-left: 0;
}

.note-editor-content :deep(.note-prosemirror li[data-type='taskItem']) {
  display: flex;
  align-items: flex-start;
  gap: 7px;
}

.note-editor-content :deep(.note-prosemirror li[data-type='taskItem'] > label) {
  flex: none;
  margin-top: 4px;
  user-select: none;
}

.note-editor-content :deep(.note-prosemirror li[data-type='taskItem'] > label input) {
  width: 14px;
  height: 14px;
  accent-color: var(--accent);
  cursor: pointer;
}

.note-editor-content :deep(.note-prosemirror li[data-type='taskItem'] > div) {
  flex: 1;
  min-width: 0;
}

.note-editor-content :deep(.note-prosemirror li[data-type='taskItem'][data-checked='true'] > div) {
  color: var(--text-3);
  text-decoration: line-through;
}

.note-editor-content :deep(.note-prosemirror p.is-editor-empty:first-child::before) {
  content: attr(data-placeholder);
  float: left;
  height: 0;
  pointer-events: none;
  color: var(--text-3);
  opacity: 0.7;
}

.note-editor.readonly .note-editor-content :deep(.note-prosemirror p.is-editor-empty:first-child::before) {
  display: none;
}
</style>
