import type { BackupData } from './backup'

const IS_TAURI = typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window
const FILE_FILTERS = [{ name: 'JSON 备份', extensions: ['json'] }]

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

function backupFileName(): string {
  const now = new Date()
  return `时光计划备份-${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(
    now.getDate(),
  )}-${pad(now.getHours())}${pad(now.getMinutes())}.json`
}

export function isTauriEnvironment(): boolean {
  return IS_TAURI
}

export async function saveBackupFile(data: BackupData): Promise<string | null> {
  const text = JSON.stringify(data, null, 2)
  const name = backupFileName()

  if (IS_TAURI) {
    const [{ save }, { writeTextFile }] = await Promise.all([
      import('@tauri-apps/plugin-dialog'),
      import('@tauri-apps/plugin-fs'),
    ])
    const path = await save({ defaultPath: name, filters: FILE_FILTERS })
    if (!path) return null
    await writeTextFile(path, text)
    return path
  }

  const blob = new Blob([text], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = name
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 0)
  return name
}

export async function pickBackupFile(): Promise<{ name: string; text: string } | null> {
  if (!IS_TAURI) return null

  const [{ open }, { readTextFile }] = await Promise.all([
    import('@tauri-apps/plugin-dialog'),
    import('@tauri-apps/plugin-fs'),
  ])
  const path = await open({
    multiple: false,
    directory: false,
    filters: FILE_FILTERS,
  })
  if (!path || Array.isArray(path)) return null

  const text = await readTextFile(path)
  const name = path.split(/[\\/]/).pop() ?? path
  return { name, text }
}
