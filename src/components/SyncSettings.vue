<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  AlertCircle,
  Check,
  Cloud,
  HardDrive,
  LogOut,
  RefreshCw,
  Server,
  UserRound,
  X,
} from '@lucide/vue'
import {
  closeSyncSettings,
  logoutRemote,
  openAuth,
  setServerUrl,
  setStorageMode,
  state,
  syncNow,
} from '../store/plan'

const serverDraft = ref(state.serverUrl)
const saving = ref(false)
const savedHint = ref(false)

watch(
  () => state.syncSettingsOpen,
  (open) => {
    if (open) {
      serverDraft.value = state.serverUrl
      savedHint.value = false
    }
  },
)

const isRemote = computed(() => state.storageMode === 'remote')
const syncing = computed(() => state.syncStatus === 'syncing')

function chooseMode(mode: 'local' | 'remote'): void {
  if (mode === state.storageMode) return
  setStorageMode(mode)
}

function saveServer(): void {
  if (!serverDraft.value.trim()) return
  setServerUrl(serverDraft.value)
  savedHint.value = true
  window.setTimeout(() => {
    savedHint.value = false
  }, 1600)
}

async function runSync(): Promise<void> {
  saving.value = true
  await syncNow()
  saving.value = false
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="state.syncSettingsOpen" class="modal-scrim" @click.self="closeSyncSettings">
        <div class="dialog sync-dialog" role="dialog" aria-modal="true">
          <header class="dialog-head">
            <div class="head-left">
              <div class="head-icon"><Cloud :size="18" :stroke-width="1.9" /></div>
              <div>
                <h2>账号与同步</h2>
                <p>数据放在本机，或同步到自己的服务器</p>
              </div>
            </div>
            <button class="icon-btn" title="关闭" @click="closeSyncSettings">
              <X :size="18" :stroke-width="2" />
            </button>
          </header>

          <div class="sync-body">
            <section class="sync-section">
              <span class="section-label">存储方式</span>
              <div class="mode-grid">
                <button
                  type="button"
                  class="mode-card"
                  :class="{ active: !isRemote }"
                  @click="chooseMode('local')"
                >
                  <HardDrive :size="18" :stroke-width="1.8" />
                  <span class="mode-text">
                    <b>仅本机</b>
                    <small>数据保存在这台电脑上，不上传</small>
                  </span>
                  <Check v-if="!isRemote" :size="15" :stroke-width="2.6" class="mode-check" />
                </button>
                <button
                  type="button"
                  class="mode-card"
                  :class="{ active: isRemote }"
                  @click="chooseMode('remote')"
                >
                  <Cloud :size="18" :stroke-width="1.8" />
                  <span class="mode-text">
                    <b>远程同步</b>
                    <small>登录账号，多台设备共用一份数据</small>
                  </span>
                  <Check v-if="isRemote" :size="15" :stroke-width="2.6" class="mode-check" />
                </button>
              </div>
            </section>

            <section class="sync-section">
              <div class="section-head">
                <span class="section-label">账号</span>
                <span v-if="!isRemote && state.session" class="section-note">仅本机模式，登录状态保留</span>
              </div>
              <div v-if="state.session" class="account-row">
                <div class="account-main">
                  <span class="account-avatar"><UserRound :size="15" :stroke-width="2" /></span>
                  <div class="account-text">
                    <b>{{ state.session.username }}</b>
                    <small>{{ state.session.server }}</small>
                  </div>
                </div>
                <button class="ghost-btn small logout-btn" type="button" @click="logoutRemote">
                  <LogOut :size="13" :stroke-width="2" />
                  退出登录
                </button>
              </div>
              <button v-else class="primary-btn account-login" type="button" @click="openAuth">
                登录或注册账号
              </button>
              <p v-if="!isRemote" class="section-hint">
                当前数据只保存在本机；切换到「远程同步」后，登录的账号才会参与同步。
              </p>
            </section>

            <template v-if="isRemote">
              <section class="sync-section">
                <span class="section-label">服务器地址</span>
                <div class="server-row">
                  <div class="server-input">
                    <Server :size="15" :stroke-width="1.8" />
                    <input
                      v-model="serverDraft"
                      type="text"
                      placeholder="http://127.0.0.1:8787"
                      spellcheck="false"
                      @keyup.enter="saveServer"
                    />
                  </div>
                  <button class="ghost-btn small" type="button" @click="saveServer">
                    {{ savedHint ? '已保存' : '保存' }}
                  </button>
                </div>
                <p class="section-hint">
                  本机运行服务端时填 <code>http://127.0.0.1:8787</code>；部署到服务器后填对应地址。
                </p>
              </section>

              <section v-if="state.session" class="sync-section">
                <div class="sync-row">
                  <div class="sync-status">
                    <span class="status-dot" :class="state.syncStatus"></span>
                    <span>
                      <b v-if="state.syncStatus === 'syncing'">正在同步…</b>
                      <b v-else-if="state.syncStatus === 'error'">同步失败</b>
                      <b v-else-if="state.lastSyncAt">上次同步 {{ state.lastSyncAt }}</b>
                      <b v-else>尚未同步</b>
                      <small v-if="state.syncMessage">{{ state.syncMessage }}</small>
                    </span>
                  </div>
                  <button
                    class="ghost-btn small"
                    type="button"
                    :disabled="syncing"
                    @click="runSync"
                  >
                    <RefreshCw :size="13" :stroke-width="2" :class="{ spin: syncing || saving }" />
                    立即同步
                  </button>
                </div>
                <p class="section-hint">
                  本地会保留缓存，断网时可以继续使用；恢复网络后自动合并两边的新改动。
                  多设备按各自的设备时间判断新旧，建议开启系统自动校时，避免时间偏差导致覆盖。
                </p>
              </section>

              <p v-if="state.syncStatus === 'error' && state.syncMessage" class="sync-error">
                <AlertCircle :size="13" :stroke-width="2" />
                {{ state.syncMessage }}
              </p>
            </template>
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
}

.dialog {
  width: min(520px, 100%);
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
  padding: 18px 20px 14px;
  border-bottom: 1px solid var(--border);
}

.head-left {
  display: flex;
  align-items: flex-start;
  gap: 11px;
}

.head-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  flex: none;
  border-radius: 10px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.dialog-head h2 {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
}

.dialog-head p {
  margin: 2px 0 0;
  font-size: 11.5px;
  color: var(--text-3);
}

.sync-body {
  padding: 18px 20px 20px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.sync-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.section-note {
  font-size: 10.5px;
  color: var(--text-3);
}

.logout-btn {
  color: var(--rose);
  border-color: color-mix(in srgb, var(--rose) 30%, var(--border));
}

.logout-btn:hover {
  background: color-mix(in srgb, var(--rose) 10%, transparent);
}

.section-label {
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--text-3);
}

.mode-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.mode-card {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 9px;
  padding: 11px 12px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  text-align: left;
  color: var(--text-2);
  transition: border-color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.mode-card:hover {
  border-color: var(--border-strong);
}

.mode-card.active {
  border-color: var(--accent);
  background: var(--accent-soft);
  color: var(--accent-text);
}

.mode-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.mode-text b {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text);
}

.mode-text small {
  font-size: 11px;
  line-height: 1.4;
  color: var(--text-3);
}

.mode-check {
  position: absolute;
  top: 9px;
  right: 9px;
  color: var(--accent-text);
}

.server-row {
  display: flex;
  gap: 8px;
}

.server-input {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  height: 38px;
  padding: 0 11px;
  border-radius: 10px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  color: var(--text-3);
}

.server-input:focus-within {
  border-color: var(--accent);
}

.server-input input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: 0;
  outline: 0;
  background: transparent;
  font-size: 12.5px;
  color: var(--text);
}

.ghost-btn.small {
  height: 38px;
  padding: 0 12px;
  font-size: 12px;
}

.section-hint {
  margin: 0;
  font-size: 11px;
  line-height: 1.55;
  color: var(--text-3);
}

.section-hint code {
  padding: 1px 4px;
  border-radius: 4px;
  font-size: 10.5px;
  background: var(--surface-3);
}

.account-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
}

.account-main {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.account-avatar {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  flex: none;
  border-radius: 50%;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.account-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.account-text b {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text);
}

.account-text small {
  font-size: 10.5px;
  color: var(--text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.account-login {
  width: 100%;
  height: 40px;
  justify-content: center;
}

.sync-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.sync-status {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-2);
  min-width: 0;
}

.sync-status b {
  font-weight: 600;
  font-size: 12px;
  color: var(--text);
}

.sync-status small {
  display: block;
  margin-top: 1px;
  font-size: 11px;
  color: var(--text-3);
}

.status-dot {
  width: 8px;
  height: 8px;
  flex: none;
  border-radius: 50%;
  background: var(--text-3);
  opacity: 0.5;
}

.status-dot.idle {
  background: #10b981;
  opacity: 1;
}

.status-dot.syncing {
  background: var(--accent);
  opacity: 1;
  animation: pulse 1.2s ease-in-out infinite;
}

.status-dot.error {
  background: var(--rose);
  opacity: 1;
}

@keyframes pulse {
  0%,
  100% {
    transform: scale(1);
    opacity: 0.9;
  }
  50% {
    transform: scale(1.35);
    opacity: 1;
  }
}

.sync-error {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  font-size: 11.5px;
  color: var(--rose);
}

.spin {
  animation: spin 0.9s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
