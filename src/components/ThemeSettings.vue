<script setup lang="ts">
import { computed } from 'vue'
import { Check, Moon, Palette, Sun, X } from '@lucide/vue'
import { COLOR_THEMES } from '../lib/themes'
import {
  closeThemeSettings,
  setColorTheme,
  setTheme,
  state,
} from '../store/plan'
import type { ThemeMode } from '../types'

const modes: Array<{ id: ThemeMode; label: string; icon: typeof Sun }> = [
  { id: 'light', label: '浅色', icon: Sun },
  { id: 'dark', label: '深色', icon: Moon },
]

const activeThemeName = computed(
  () => COLOR_THEMES.find((theme) => theme.id === state.colorTheme)?.name ?? '紫罗兰',
)
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="state.themeSettingsOpen" class="modal-scrim" @click.self="closeThemeSettings">
        <div class="dialog theme-dialog" role="dialog" aria-modal="true">
          <header class="dialog-head">
            <div class="head-left">
              <div class="head-icon"><Palette :size="18" :stroke-width="1.9" /></div>
              <div>
                <h2>主题与外观</h2>
                <p>选择喜欢的显示模式与配色</p>
              </div>
            </div>
            <button class="icon-btn" title="关闭" @click="closeThemeSettings">
              <X :size="18" :stroke-width="2" />
            </button>
          </header>

          <div class="theme-body">
            <section class="theme-section">
              <span class="section-label">显示模式</span>
              <div class="mode-switch">
                <button
                  v-for="mode in modes"
                  :key="mode.id"
                  type="button"
                  class="mode-item"
                  :class="{ active: state.theme === mode.id }"
                  @click="setTheme(mode.id)"
                >
                  <component :is="mode.icon" :size="16" :stroke-width="1.9" />
                  <span>{{ mode.label }}</span>
                </button>
              </div>
            </section>

            <section class="theme-section">
              <div class="section-head">
                <span class="section-label">颜色主题</span>
                <span class="section-note">{{ activeThemeName }}</span>
              </div>
              <div class="theme-grid">
                <button
                  v-for="theme in COLOR_THEMES"
                  :key="theme.id"
                  type="button"
                  class="theme-option"
                  :class="{ active: state.colorTheme === theme.id }"
                  @click="setColorTheme(theme.id)"
                >
                  <span
                    class="theme-swatch"
                    :style="{
                      background: `linear-gradient(135deg, ${theme.colors[0]}, ${theme.colors[1]})`,
                    }"
                  >
                    <Check
                      v-if="state.colorTheme === theme.id"
                      :size="15"
                      :stroke-width="3"
                    />
                  </span>
                  <span class="theme-name">{{ theme.name }}</span>
                  <span class="theme-desc">{{ theme.desc }}</span>
                </button>
              </div>
            </section>

            <div class="theme-preview">
              <div class="preview-top">
                <span class="preview-dot"></span>
                <span class="preview-label">预览</span>
                <span class="preview-date">12 月 3 日 · 周四</span>
              </div>
              <div class="preview-body">
                <p>今天也要好好的</p>
                <span class="preview-chip">今日待办 3</span>
              </div>
            </div>

            <p class="theme-hint">主题会同时适配浅色与深色模式，选择自动保存在本机。</p>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-scrim {
  position: fixed;
  inset: 0;
  z-index: 78;
  display: grid;
  place-items: center;
  padding: 22px;
  background: var(--scrim);
  backdrop-filter: blur(6px);
}

.dialog {
  width: min(480px, 100%);
  max-height: calc(100vh - 44px);
  display: flex;
  flex-direction: column;
  border-radius: 20px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  box-shadow: var(--shadow-pop);
  overflow: hidden;
}

.dialog-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 20px 22px 14px;
}

.head-left {
  display: flex;
  align-items: center;
  gap: 11px;
}

.head-icon {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  flex: none;
  border-radius: 12px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.dialog-head h2 {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
}

.dialog-head p {
  margin: 2px 0 0;
  font-size: 11.5px;
  color: var(--text-3);
}

.theme-body {
  display: flex;
  flex-direction: column;
  gap: 15px;
  padding: 2px 22px 20px;
  overflow-y: auto;
}

.theme-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.section-label {
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.05em;
  color: var(--text-2);
}

.section-note {
  font-size: 11px;
  color: var(--text-3);
}

.mode-switch {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px;
  padding: 4px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
}

.mode-item {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  height: 34px;
  border-radius: 9px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--text-3);
  transition: color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft),
    box-shadow 0.18s var(--ease-soft);
}

.mode-item:hover {
  color: var(--text);
}

.mode-item.active {
  color: var(--text);
  background: var(--surface-solid);
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.06), 0 6px 14px -10px rgba(16, 24, 40, 0.3);
}

.theme-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 7px;
}

.theme-option {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 11px 6px 9px;
  border-radius: 13px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  transition: border-color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft),
    transform 0.18s var(--ease-out);
}

.theme-option:hover {
  border-color: var(--border-strong);
  transform: translateY(-1px);
}

.theme-option.active {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.theme-swatch {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  margin-bottom: 2px;
  border-radius: 50%;
  color: #fff;
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.28), 0 8px 16px -10px rgba(16, 24, 40, 0.5);
}

.theme-name {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text);
}

.theme-desc {
  font-size: 11px;
  color: var(--text-3);
}

.theme-preview {
  padding: 11px 13px 12px;
  border-radius: 14px;
  border: 1px solid var(--border);
  background: linear-gradient(
    135deg,
    color-mix(in srgb, var(--accent) 10%, var(--surface-2)),
    color-mix(in srgb, var(--accent-2) 9%, var(--surface-2))
  );
}

.preview-top {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  color: var(--text-3);
}

.preview-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
}

.preview-label {
  font-weight: 600;
  letter-spacing: 0.05em;
}

.preview-date {
  margin-left: auto;
}

.preview-body {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 8px;
}

.preview-body p {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: -0.01em;
  color: var(--text);
}

.preview-chip {
  flex: none;
  padding: 4px 9px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  box-shadow: 0 6px 14px -8px var(--accent);
}

.theme-hint {
  margin: -4px 1px 0;
  font-size: 11px;
  line-height: 1.6;
  color: var(--text-3);
}

@media (max-width: 520px) {
  .dialog-head {
    padding: 16px 16px 10px;
  }

  .theme-body {
    padding: 2px 16px 16px;
  }
}
</style>
