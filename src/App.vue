<script setup lang="ts">
import { onMounted, onUnmounted } from 'vue'
import { CalendarDays } from '@lucide/vue'
import AppHeader from './components/AppHeader.vue'
import HomeView from './components/HomeView.vue'
import WeekView from './components/WeekView.vue'
import YearView from './components/YearView.vue'
import MonthView from './components/MonthView.vue'
import NotesView from './components/NotesView.vue'
import DayPanel from './components/DayPanel.vue'
import StatusManager from './components/StatusManager.vue'
import SearchDialog from './components/SearchDialog.vue'
import LockScreen from './components/LockScreen.vue'
import AuthScreen from './components/AuthScreen.vue'
import SyncSettings from './components/SyncSettings.vue'
import PasswordSettings from './components/PasswordSettings.vue'
import ThemeSettings from './components/ThemeSettings.vue'
import DataTransfer from './components/DataTransfer.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
import {
  cancelConfirm,
  closeDataTransfer,
  closeDayPanel,
  closeAuth,
  closePasswordSettings,
  closeSearch,
  closeStatusManager,
  closeSyncSettings,
  closeThemeSettings,
  flushAllNotes,
  initPlan,
  openSearch,
  state,
  syncNow,
} from './store/plan'

const EDITABLE_SELECTOR =
  'input, textarea, [contenteditable="true"], [contenteditable=""], [contenteditable="plaintext-only"]'

function handleContextMenu(event: MouseEvent) {
  const target = event.target
  if (target instanceof Element && target.closest(EDITABLE_SELECTOR)) return
  // 有选中文本时保留右键复制菜单
  const selection = window.getSelection()
  if (selection && !selection.isCollapsed && selection.toString().trim().length > 0) return
  event.preventDefault()
}

function handleKeydown(event: KeyboardEvent) {
  if (state.locked) return

  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    if (state.searchOpen) {
      closeSearch()
    } else {
      openSearch()
    }
    return
  }

  if (event.key !== 'Escape') return
  if (state.searchOpen) {
    closeSearch()
  } else if (state.confirm) {
    cancelConfirm()
  } else if (state.authOpen) {
    closeAuth()
  } else if (state.syncSettingsOpen) {
    closeSyncSettings()
  } else if (state.passwordSettingsOpen) {
    closePasswordSettings()
  } else if (state.themeSettingsOpen) {
    closeThemeSettings()
  } else if (state.dataTransferOpen) {
    closeDataTransfer()
  } else if (state.statusManagerOpen) {
    closeStatusManager()
  } else if (state.selectedDate) {
    closeDayPanel()
  }
}

let unlistenClose: (() => void) | undefined

onMounted(() => {
  void initPlan()
  window.addEventListener('keydown', handleKeydown)
  window.addEventListener('contextmenu', handleContextMenu)

  if (typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window) {
    import('@tauri-apps/api/window')
      .then(async ({ getCurrentWindow }) => {
        const win = getCurrentWindow()
        unlistenClose = await win.onCloseRequested(async (event) => {
          event.preventDefault()
          await flushAllNotes().catch(() => undefined)
          if (state.storageMode === 'remote' && state.session) {
            // 关窗前尽力把最后一条改动推上去，最多等 2.5 秒
            await Promise.race([
              syncNow().catch(() => undefined),
              new Promise((resolve) => window.setTimeout(resolve, 2500)),
            ])
          }
          await win.destroy()
        })
      })
      .catch(() => undefined)
  }
})

onUnmounted(() => {
  window.removeEventListener('keydown', handleKeydown)
  window.removeEventListener('contextmenu', handleContextMenu)
  unlistenClose?.()
})
</script>

<template>
  <div class="app-shell">
    <div v-if="!state.ready" class="boot-screen">
      <div class="boot-logo"><CalendarDays :size="24" :stroke-width="1.8" /></div>
      <p>正在展开你的时光…</p>
    </div>

    <template v-else>
      <div v-if="state.error" class="boot-screen">
        <div class="boot-logo is-error"><CalendarDays :size="24" :stroke-width="1.8" /></div>
        <p class="boot-error-title">本地数据加载失败</p>
        <p class="boot-error-text">{{ state.error }}</p>
      </div>

      <LockScreen v-else-if="state.locked" />
      <AuthScreen v-else-if="state.authOpen" />

      <template v-else>
        <AppHeader />
        <main class="app-main">
          <Transition name="view" mode="out-in">
            <HomeView v-if="state.view === 'home'" key="home" />
            <WeekView v-else-if="state.view === 'week'" key="week" />
            <MonthView v-else-if="state.view === 'month'" key="month" />
            <YearView v-else-if="state.view === 'year'" key="year" />
            <NotesView v-else key="notes" />
          </Transition>
        </main>
        <DayPanel />
        <StatusManager />
        <PasswordSettings />
        <ThemeSettings />
        <DataTransfer />
        <SyncSettings />
        <SearchDialog />
        <ConfirmDialog />
        <Teleport to="body">
          <Transition name="toast">
            <div v-if="state.toast" class="toast">{{ state.toast }}</div>
          </Transition>
        </Teleport>
      </template>
    </template>
  </div>
</template>

<style scoped>
.app-shell {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
  isolation: isolate;
}

/* 静态柔光背景：不用 filter/backdrop-filter，避免 WebKit 每次重绘都重新合成模糊层 */
.app-shell::before {
  content: "";
  position: fixed;
  inset: 0;
  z-index: -1;
  pointer-events: none;
  background:
    radial-gradient(
      52vw 52vw at -6% -12%,
      color-mix(in srgb, var(--accent) 18%, transparent) 0%,
      transparent 66%
    ),
    radial-gradient(
      48vw 48vw at 104% 64%,
      color-mix(in srgb, var(--accent-2) 15%, transparent) 0%,
      transparent 68%
    ),
    radial-gradient(
      42vw 42vw at 34% 112%,
      color-mix(in srgb, var(--rose) 9%, transparent) 0%,
      transparent 70%
    ),
    var(--bg);
}

.app-main {
  position: relative;
  flex: 1;
  min-height: 0;
  padding: 0 22px 18px;
}

.boot-screen {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
  color: var(--text-2);
  animation: bootFade 0.6s var(--ease-out) both;
}

.boot-logo {
  display: grid;
  place-items: center;
  width: 58px;
  height: 58px;
  border-radius: 18px;
  color: #fff;
  background: linear-gradient(140deg, var(--accent), var(--accent-2));
  box-shadow: 0 20px 40px -18px var(--accent);
  animation: breathe 2.4s var(--ease-soft) infinite;
}

.boot-logo.is-error {
  background: linear-gradient(140deg, #f43f5e, #fb923c);
  animation: none;
}

.boot-screen p {
  margin: 0;
  font-size: 13px;
  letter-spacing: 0.08em;
}

.boot-error-title {
  font-size: 15px !important;
  font-weight: 600;
  color: var(--text) !important;
}

.boot-error-text {
  max-width: 520px;
  text-align: center;
  color: var(--text-3) !important;
  letter-spacing: 0 !important;
}

@keyframes bootFade {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
}

@keyframes breathe {
  0%,
  100% {
    transform: scale(1);
    box-shadow: 0 20px 40px -18px var(--accent);
  }
  50% {
    transform: scale(1.04);
    box-shadow: 0 26px 50px -16px var(--accent);
  }
}

.toast {
  position: fixed;
  left: 50%;
  bottom: 26px;
  transform: translate(-50%, 0);
  z-index: 100;
  padding: 10px 18px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 500;
  color: var(--text);
  background: var(--surface-solid);
  border: 1px solid var(--border);
  box-shadow: var(--shadow-float);
}

@media (max-width: 720px) {
  .app-main {
    padding: 0 12px 12px;
  }
}
</style>
