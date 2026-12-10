import type { ColorTheme } from '../types'

export interface ColorThemeOption {
  id: ColorTheme
  name: string
  desc: string
  colors: [string, string]
}

export const DEFAULT_COLOR_THEME: ColorTheme = 'sunset'

export const COLOR_THEMES: ColorThemeOption[] = [
  {
    id: 'violet',
    name: '紫罗兰',
    desc: '经典靛紫',
    colors: ['#5b5bd6', '#8b5cf6'],
  },
  {
    id: 'ocean',
    name: '海蓝',
    desc: '清透天空',
    colors: ['#0369a1', '#38bdf8'],
  },
  {
    id: 'forest',
    name: '森野',
    desc: '自然青绿',
    colors: ['#047857', '#34d399'],
  },
  {
    id: 'sunset',
    name: '暖橙',
    desc: '明亮橘色',
    colors: ['#ea580c', '#fbbf24'],
  },
  {
    id: 'sakura',
    name: '樱粉',
    desc: '柔和粉调',
    colors: ['#be185d', '#f9a8d4'],
  },
  {
    id: 'graphite',
    name: '石墨',
    desc: '克制灰蓝',
    colors: ['#334155', '#94a3b8'],
  },
]

export function isColorTheme(value: string): value is ColorTheme {
  return COLOR_THEMES.some((theme) => theme.id === value)
}
