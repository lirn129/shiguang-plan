<script setup lang="ts">
import { onMounted, onUnmounted } from 'vue'
import { CalendarDays } from '@lucide/vue'
import AppHeader from './components/AppHeader.vue'
import HomeView from './components/HomeView.vue'
import WeekView from './components/WeekView.vue'
import YearView from './components/YearView.vue'
import MonthView from './components/MonthView.vue'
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
  initPlan,
  openSearch,
  state,
  syncNow,
} from './store/plan'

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

  if (typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window) {
    import('@tauri-apps/api/window')
      .then(async ({ getCurrentWindow }) => {
        const win = getCurrentWindow()
        unlistenClose = await win.onCloseRequested(async (event) => {
          if (state.storageMode !== 'remote' || !state.session) return
          event.preventDefault()
          // 关窗前尽力把最后一条改动推上去，最多等 2.5 秒
          await Promise.race([
            syncNow().catch(() => undefined),
            new Promise((resolve) => window.setTimeout(resolve, 2500)),
          ])
          await win.destroy()
        })
      })
      .catch(() => undefined)
  }
})

onUnmounted(() => {
  window.removeEventListener('keydown', handleKeydown)
  unlistenClose?.()
})
</script>

<template>
  <div class="app-shell">
    <div class="ambient" aria-hidden="true">
      <span class="orb orb-a"></span>
      <span class="orb orb-b"></span>
      <span class="orb orb-c"></span>
    </div>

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
            <YearView v-else key="year" />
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

.ambient {
  position: fixed;
  inset: 0;
  z-index: -1;
  overflow: hidden;
  pointer-events: none;
}

.orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(90px);
  opacity: 0.5;
  animation: drift 24s var(--ease-soft) infinite alternate;
}

.orb-a {
  top: -18%;
  left: -8%;
  width: 46vw;
  height: 46vw;
  background: radial-gradient(circle, var(--accent) 0%, transparent 66%);
  opacity: 0.16;
}

.orb-b {
  top: 38%;
  right: -14%;
  width: 44vw;
  height: 44vw;
  background: radial-gradient(circle, var(--accent-2) 0%, transparent 68%);
  opacity: 0.13;
  animation-delay: -8s;
}

.orb-c {
  bottom: -24%;
  left: 28%;
  width: 38vw;
  height: 38vw;
  background: radial-gradient(circle, var(--rose) 0%, transparent 70%);
  opacity: 0.06;
  animation-delay: -14s;
}

@keyframes drift {
  from {
    transform: translate3d(0, 0, 0) scale(1);
  }
  to {
    transform: translate3d(3vw, 2vh, 0) scale(1.08);
  }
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
  backdrop-filter: blur(14px);
}

@media (max-width: 720px) {
  .app-main {
    padding: 0 12px 12px;
  }
}
</style>
