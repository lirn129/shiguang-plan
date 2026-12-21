import { convertFileSrc } from '@tauri-apps/api/core'

export interface SavedAttachment {
  id: string
  mime: string
  size: number
}

const BROWSER_FILES_KEY = 'shiguang.attachmentFiles.v1'
const MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024
const MAX_IMAGE_EDGE = 2000

let storageDir = ''
let initPromise: Promise<void> | null = null
const browserFiles = new Map<string, string>()
const urlCache = new Map<string, string>()

function isTauri(): boolean {
  return typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window
}

function loadBrowserFiles(): void {
  try {
    const raw = window.localStorage.getItem(BROWSER_FILES_KEY)
    if (!raw) return
    const parsed = JSON.parse(raw) as Record<string, string>
    for (const [id, dataUrl] of Object.entries(parsed)) browserFiles.set(id, dataUrl)
  } catch {
    // ignore invalid browser cache
  }
}

function saveBrowserFiles(): void {
  try {
    const record: Record<string, string> = {}
    for (const [id, dataUrl] of browserFiles) record[id] = dataUrl
    window.localStorage.setItem(BROWSER_FILES_KEY, JSON.stringify(record))
  } catch {
    // localStorage may be full; dev fallback only
  }
}

export async function initAttachmentStorage(): Promise<void> {
  if (!initPromise) {
    initPromise = (async () => {
      if (isTauri()) {
        const { invoke } = await import('@tauri-apps/api/core')
        storageDir = await invoke<string>('attachment_dir')
      } else {
        loadBrowserFiles()
      }
    })()
  }
  return initPromise
}

export function attachmentDisplayUrl(id: string): string {
  if (!id) return ''
  if (isTauri()) {
    const cached = urlCache.get(id)
    if (cached) return cached
    if (!storageDir) return ''
    const url = convertFileSrc(`${storageDir}/${id}`)
    urlCache.set(id, url)
    return url
  }
  return browserFiles.get(id) ?? ''
}

function bytesToBase64(bytes: Uint8Array): string {
  let binary = ''
  const chunk = 0x8000
  for (let index = 0; index < bytes.length; index += chunk) {
    binary += String.fromCharCode(...bytes.subarray(index, index + chunk))
  }
  return window.btoa(binary)
}

function base64ToBytes(base64: string): Uint8Array {
  const binary = window.atob(base64)
  const bytes = new Uint8Array(binary.length)
  for (let index = 0; index < binary.length; index += 1) bytes[index] = binary.charCodeAt(index)
  return bytes
}

function extForMime(mime: string): string {
  switch (mime) {
    case 'image/png':
      return 'png'
    case 'image/jpeg':
      return 'jpg'
    case 'image/webp':
      return 'webp'
    case 'image/gif':
      return 'gif'
    case 'image/bmp':
      return 'bmp'
    default:
      return ''
  }
}

function mimeForExt(ext: string): string {
  switch (ext.toLowerCase()) {
    case 'png':
      return 'image/png'
    case 'jpg':
    case 'jpeg':
      return 'image/jpeg'
    case 'webp':
      return 'image/webp'
    case 'gif':
      return 'image/gif'
    case 'bmp':
      return 'image/bmp'
    default:
      return 'application/octet-stream'
  }
}

async function optimizeImage(
  file: File,
): Promise<{ bytes: Uint8Array; mime: string; ext: string }> {
  const originalMime = file.type === 'image/jpg' ? 'image/jpeg' : file.type
  const originalExt = extForMime(originalMime)
  if (!originalExt) throw new Error('仅支持 PNG、JPG、GIF、WebP、BMP 图片')
  if (file.size > MAX_ATTACHMENT_BYTES) throw new Error('图片过大（最大 10MB）')

  const originalBytes = new Uint8Array(await file.arrayBuffer())
  if (originalMime === 'image/gif') {
    return { bytes: originalBytes, mime: originalMime, ext: originalExt }
  }

  try {
    const image = await createImageBitmap(file)
    const scale = Math.min(1, MAX_IMAGE_EDGE / Math.max(image.width, image.height))
    if (scale === 1 && file.size < 250 * 1024 && originalMime === 'image/webp') {
      image.close()
      return { bytes: originalBytes, mime: originalMime, ext: originalExt }
    }
    const width = Math.max(1, Math.round(image.width * scale))
    const height = Math.max(1, Math.round(image.height * scale))
    const canvas = document.createElement('canvas')
    canvas.width = width
    canvas.height = height
    const context = canvas.getContext('2d')
    if (!context) {
      image.close()
      return { bytes: originalBytes, mime: originalMime, ext: originalExt }
    }
    context.drawImage(image, 0, 0, width, height)
    image.close()
    const lossyBlob = await new Promise<Blob | null>((resolve) =>
      canvas.toBlob(resolve, 'image/webp', 0.9),
    )
    if (lossyBlob) {
      const bytes = new Uint8Array(await lossyBlob.arrayBuffer())
      if (bytes.length <= originalBytes.length || scale < 1) {
        return { bytes, mime: 'image/webp', ext: 'webp' }
      }
    }
    const pngBlob = await new Promise<Blob | null>((resolve) =>
      canvas.toBlob(resolve, 'image/png'),
    )
    if (pngBlob) {
      const bytes = new Uint8Array(await pngBlob.arrayBuffer())
      if (bytes.length <= originalBytes.length) {
        return { bytes, mime: 'image/png', ext: 'png' }
      }
    }
  } catch {
    // 图片解码失败时退回保存原文件
  }
  return { bytes: originalBytes, mime: originalMime, ext: originalExt }
}

function newAttachmentId(ext: string): string {
  const random = crypto.randomUUID ? crypto.randomUUID().replace(/-/g, '') : `${Date.now().toString(16)}${Math.random().toString(16).slice(2)}`
  return `${random}.${ext}`
}

export async function saveImageAttachment(file: File): Promise<SavedAttachment> {
  await initAttachmentStorage()
  const { bytes, mime, ext } = await optimizeImage(file)
  const id = newAttachmentId(ext)
  if (isTauri()) {
    const { invoke } = await import('@tauri-apps/api/core')
    await invoke('save_attachment', { id, data: Array.from(bytes) })
  } else {
    browserFiles.set(id, `data:${mime};base64,${bytesToBase64(bytes)}`)
    saveBrowserFiles()
  }
  return { id, mime, size: bytes.length }
}

export async function readAttachmentBytes(id: string): Promise<Uint8Array> {
  await initAttachmentStorage()
  if (isTauri()) {
    const { invoke } = await import('@tauri-apps/api/core')
    const data = await invoke<number[]>('read_attachment', { id })
    return new Uint8Array(data)
  }
  const dataUrl = browserFiles.get(id) ?? ''
  const base64 = dataUrl.includes(',') ? dataUrl.slice(dataUrl.indexOf(',') + 1) : ''
  if (!base64) throw new Error('附件不存在')
  return base64ToBytes(base64)
}

export async function saveAttachmentBytes(id: string, bytes: Uint8Array): Promise<void> {
  await initAttachmentStorage()
  if (isTauri()) {
    const { invoke } = await import('@tauri-apps/api/core')
    await invoke('save_attachment', { id, data: Array.from(bytes) })
  } else {
    const ext = id.split('.').pop() ?? ''
    browserFiles.set(id, `data:${mimeForExt(ext)};base64,${bytesToBase64(bytes)}`)
    saveBrowserFiles()
  }
  urlCache.delete(id)
}

export async function readAttachmentBase64(id: string): Promise<string> {
  const bytes = await readAttachmentBytes(id)
  return bytesToBase64(bytes)
}

export async function saveAttachmentFromBase64(id: string, base64: string): Promise<void> {
  await saveAttachmentBytes(id, base64ToBytes(base64))
}

export async function deleteAttachmentFile(id: string): Promise<void> {
  await initAttachmentStorage()
  if (isTauri()) {
    const { invoke } = await import('@tauri-apps/api/core')
    await invoke('delete_attachment', { id })
  } else {
    browserFiles.delete(id)
    saveBrowserFiles()
  }
  urlCache.delete(id)
}

export async function attachmentExistsLocal(id: string): Promise<boolean> {
  if (!id) return false
  await initAttachmentStorage()
  if (isTauri()) {
    const { invoke } = await import('@tauri-apps/api/core')
    try {
      return await invoke<boolean>('attachment_exists', { id })
    } catch {
      return false
    }
  }
  return browserFiles.has(id)
}

export function attachmentMimeForId(id: string): string {
  return mimeForExt(id.split('.').pop() ?? '')
}
