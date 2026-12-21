import DOMPurify from 'dompurify'
import { marked } from 'marked'

marked.use({
  gfm: true,
  breaks: true,
})

let hookInstalled = false

function ensureHook(): void {
  if (hookInstalled) return
  hookInstalled = true
  DOMPurify.addHook('afterSanitizeAttributes', (node) => {
    if (node.tagName === 'A') {
      node.setAttribute('target', '_blank')
      node.setAttribute('rel', 'noopener noreferrer')
    }
  })
}

/** 将记事正文中的 Markdown 渲染为安全的 HTML（GFM，支持表格与任务列表） */
export function renderMarkdown(source: string): string {
  ensureHook()
  const raw = marked.parse(source || '', { async: false, gfm: true, breaks: true })
  return DOMPurify.sanitize(raw, {
    ADD_ATTR: ['target'],
    FORBID_TAGS: ['style', 'iframe', 'object', 'embed', 'form', 'textarea', 'select'],
    FORBID_ATTR: ['onerror', 'onload', 'onclick', 'style'],
  })
}
