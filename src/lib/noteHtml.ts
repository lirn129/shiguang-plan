import DOMPurify from 'dompurify'
import { marked } from 'marked'

export interface PaletteColor {
  key: string
  label: string
  value: string
}

export interface FontSizeOption {
  key: string
  label: string
  value: string
}

export const NOTE_FONT_SIZES: FontSizeOption[] = [
  { key: 'sm', label: '小', value: '12px' },
  { key: 'md', label: '正文', value: '14px' },
  { key: 'lg', label: '中', value: '16px' },
  { key: 'xl', label: '大', value: '18px' },
  { key: '2xl', label: '特大', value: '22px' },
]

export const NOTE_TEXT_COLORS: PaletteColor[] = [
  { key: 'red', label: '红色', value: '#dc2626' },
  { key: 'orange', label: '橙色', value: '#ea580c' },
  { key: 'amber', label: '琥珀', value: '#d97706' },
  { key: 'green', label: '绿色', value: '#059669' },
  { key: 'teal', label: '青色', value: '#0d9488' },
  { key: 'blue', label: '蓝色', value: '#2563eb' },
  { key: 'purple', label: '紫色', value: '#7c3aed' },
  { key: 'pink', label: '粉色', value: '#db2777' },
  { key: 'gray', label: '灰色', value: '#64748b' },
]

export const NOTE_HIGHLIGHT_COLORS: PaletteColor[] = [
  { key: 'yellow', label: '黄色', value: '#fef08a' },
  { key: 'green', label: '绿色', value: '#bbf7d0' },
  { key: 'blue', label: '蓝色', value: '#bfdbfe' },
  { key: 'pink', label: '粉色', value: '#fbcfe8' },
  { key: 'purple', label: '紫色', value: '#e9d5ff' },
  { key: 'orange', label: '橙色', value: '#fed7aa' },
  { key: 'gray', label: '灰色', value: '#e2e8f0' },
]

/** 受限 HTML 子集允许的标签 */
export const NOTE_HTML_TAGS = [
  'p',
  'br',
  'div',
  'h1',
  'h2',
  'h3',
  'h4',
  'blockquote',
  'pre',
  'code',
  'ul',
  'ol',
  'li',
  'hr',
  'strong',
  'b',
  'em',
  'i',
  'u',
  's',
  'strike',
  'del',
  'span',
  'mark',
  'a',
  'img',
  'table',
  'thead',
  'tbody',
  'tr',
  'th',
  'td',
  'colgroup',
  'col',
]

const ALLOWED_ATTRS = [
  'href',
  'title',
  'alt',
  'colspan',
  'rowspan',
  'style',
  'data-attachment-id',
  'data-type',
  'data-checked',
  'data-color',
  'start',
]

const TEXT_COLOR_SET = new Set(NOTE_TEXT_COLORS.map((item) => item.value.toLowerCase()))
const HIGHLIGHT_COLOR_SET = new Set(NOTE_HIGHLIGHT_COLORS.map((item) => item.value.toLowerCase()))
const FONT_SIZE_SET = new Set(NOTE_FONT_SIZES.map((item) => item.value.toLowerCase()))
const ALIGN_SET = new Set(['left', 'center', 'right', 'justify'])
const ATTACHMENT_ID_PATTERN = /^[a-zA-Z0-9_-]{1,80}\.(png|jpe?g|gif|webp|bmp)$/i

function rgbToHex(value: string): string | null {
  const match = /^rgba?\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})(?:\s*,\s*[\d.]+)?\s*\)$/i.exec(
    value.trim(),
  )
  if (!match) return null
  const parts = match.slice(1, 4).map((part) => Math.max(0, Math.min(255, Number(part))))
  return `#${parts.map((part) => part.toString(16).padStart(2, '0')).join('')}`
}

function normalizeColor(value: string): string | null {
  const trimmed = value.trim().toLowerCase()
  if (/^#[0-9a-f]{6}$/.test(trimmed)) return trimmed
  if (/^#[0-9a-f]{3}$/.test(trimmed)) {
    return `#${trimmed
      .slice(1)
      .split('')
      .map((char) => char + char)
      .join('')}`
  }
  return rgbToHex(trimmed)
}

function parseStyle(style: string): Array<[string, string]> {
  const result: Array<[string, string]> = []
  for (const part of style.split(';')) {
    const idx = part.indexOf(':')
    if (idx < 0) continue
    const prop = part.slice(0, idx).trim().toLowerCase()
    const value = part
      .slice(idx + 1)
      .replace(/!important/gi, '')
      .trim()
    if (prop && value) result.push([prop, value])
  }
  return result
}

function sanitizeInlineStyle(tag: string, style: string): string {
  const kept: string[] = []
  for (const [prop, value] of parseStyle(style)) {
    if ((tag === 'span' || tag === 'mark') && prop === 'color') {
      const color = normalizeColor(value)
      if (color && TEXT_COLOR_SET.has(color)) kept.push(`color: ${color}`)
      continue
    }
    if (tag === 'span' && prop === 'font-size') {
      const size = value.toLowerCase().replace(/\s+/g, '')
      if (FONT_SIZE_SET.has(size)) kept.push(`font-size: ${size}`)
      continue
    }
    if (tag === 'mark' && prop === 'background-color') {
      const color = normalizeColor(value)
      if (color && HIGHLIGHT_COLOR_SET.has(color)) kept.push(`background-color: ${color}`)
      continue
    }
    if (
      ['p', 'div', 'h1', 'h2', 'h3', 'h4', 'li', 'blockquote', 'td', 'th'].includes(tag) &&
      prop === 'text-align'
    ) {
      const align = value.toLowerCase()
      if (ALIGN_SET.has(align)) kept.push(`text-align: ${align}`)
    }
  }
  return kept.join('; ')
}

function sanitizeElementAttributes(el: Element, tag: string): boolean {
  const get = (name: string): string => el.getAttribute(name) ?? ''
  const href = get('href')
  const title = get('title')
  const alt = get('alt')
  const style = get('style')
  const attachmentId = get('data-attachment-id')
  const dataType = get('data-type')
  const dataChecked = get('data-checked')
  const dataColor = get('data-color')
  const colspan = get('colspan')
  const rowspan = get('rowspan')
  const start = get('start')

  for (const attr of [...el.attributes]) el.removeAttribute(attr.name)

  if (tag === 'a') {
    if (/^(https?:|mailto:)/i.test(href.trim())) el.setAttribute('href', href.trim())
    if (title.trim()) el.setAttribute('title', title.trim())
    return true
  }

  if (tag === 'img') {
    if (!ATTACHMENT_ID_PATTERN.test(attachmentId)) return false
    el.setAttribute('data-attachment-id', attachmentId)
    if (alt.trim()) el.setAttribute('alt', alt.trim())
    return true
  }

  if (tag === 'span' || tag === 'mark') {
    const safeStyle = sanitizeInlineStyle(tag, style)
    if (safeStyle) el.setAttribute('style', safeStyle)
    if (tag === 'mark') {
      const color = normalizeColor(dataColor)
      if (color && HIGHLIGHT_COLOR_SET.has(color)) el.setAttribute('data-color', color)
    }
    return true
  }

  if (['p', 'div', 'h1', 'h2', 'h3', 'h4', 'li', 'blockquote', 'td', 'th'].includes(tag)) {
    const safeStyle = sanitizeInlineStyle(tag, style)
    if (safeStyle) el.setAttribute('style', safeStyle)
    if (tag === 'td' || tag === 'th') {
      const col = Math.min(50, Math.max(1, parseInt(colspan, 10) || 1))
      const row = Math.min(50, Math.max(1, parseInt(rowspan, 10) || 1))
      if (col > 1) el.setAttribute('colspan', String(col))
      if (row > 1) el.setAttribute('rowspan', String(row))
    }
    if (tag === 'li' && ['taskItem', 'taskList'].includes(dataType)) {
      el.setAttribute('data-type', 'taskItem')
      el.setAttribute('data-checked', dataChecked === 'true' ? 'true' : 'false')
    }
    return true
  }

  if (tag === 'ul') {
    if (dataType === 'taskList') el.setAttribute('data-type', 'taskList')
    return true
  }

  if (tag === 'ol') {
    const num = parseInt(start, 10)
    if (Number.isFinite(num) && num > 1) el.setAttribute('start', String(Math.min(9999, num)))
    return true
  }

  return true
}

/** 白名单清洗记事 HTML：只保留受限标签、预设颜色/字号、安全链接与附件引用 */
export function sanitizeNoteHtml(html: string): string {
  if (!html) return ''
  const cleaned = DOMPurify.sanitize(html, {
    ALLOWED_TAGS: NOTE_HTML_TAGS,
    ALLOWED_ATTR: ALLOWED_ATTRS,
    ALLOW_DATA_ATTR: false,
  })
  const container = document.createElement('div')
  container.innerHTML = cleaned
  const elements = [...container.querySelectorAll('*')]
  for (const el of elements) {
    const tag = el.tagName.toLowerCase()
    if (!NOTE_HTML_TAGS.includes(tag)) {
      el.remove()
      continue
    }
    const keep = sanitizeElementAttributes(el, tag)
    if (!keep) {
      el.remove()
      continue
    }
    if (tag === 'span' && el.attributes.length === 0) {
      el.replaceWith(...Array.from(el.childNodes))
    }
    if (tag === 'mark' && !el.hasAttribute('style') && !el.hasAttribute('data-color')) {
      el.replaceWith(...Array.from(el.childNodes))
    }
  }
  return container.innerHTML
}

/** 旧 Markdown 记事迁移：转换为受限 HTML 子集 */
export function markdownToNoteHtml(markdown: string): string {
  marked.use({ gfm: true, breaks: true })
  const raw = marked.parse(markdown || '', { async: false, gfm: true, breaks: true })
  return sanitizeNoteHtml(raw)
}

/** 从受限 HTML 中提取纯文本，用于列表摘要与搜索 */
export function htmlToPlainText(html: string): string {
  if (!html) return ''
  if (typeof DOMParser === 'undefined') return html.replace(/<[^>]+>/g, ' ')
  const doc = new DOMParser().parseFromString(html, 'text/html')
  doc.body.querySelectorAll('br').forEach((br) => br.replaceWith('\n'))
  doc.body
    .querySelectorAll('p, div, h1, h2, h3, h4, li, blockquote, pre, tr')
    .forEach((el) => el.append('\n'))
  return (doc.body.textContent ?? '')
    .replace(/\u00a0/g, ' ')
    .replace(/[ \t]+\n/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim()
}

export function isNoteHtmlEmpty(html: string): boolean {
  if (/<img\b/i.test(html)) return false
  return htmlToPlainText(html).replace(/\s+/g, '') === ''
}
