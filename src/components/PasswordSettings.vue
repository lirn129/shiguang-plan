<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { LockKeyhole, X } from '@lucide/vue'
import {
  changeStartupPassword,
  closePasswordSettings,
  disableStartupPassword,
  setStartupPassword,
  state,
} from '../store/plan'

const currentPassword = ref('')
const newPassword = ref('')
const confirmPassword = ref('')
const error = ref('')
const saving = ref(false)

const enabled = computed(() => state.lock.enabled)

watch(
  () => state.passwordSettingsOpen,
  (open) => {
    if (!open) return
    currentPassword.value = ''
    newPassword.value = ''
    confirmPassword.value = ''
    error.value = ''
    saving.value = false
  },
)

function validateNewPassword(): string {
  if (newPassword.value.length < 4) return '新密码至少需要 4 位'
  if (newPassword.value !== confirmPassword.value) return '两次输入的新密码不一致'
  return ''
}

function resetFields(): void {
  currentPassword.value = ''
  newPassword.value = ''
  confirmPassword.value = ''
}

async function enablePassword(): Promise<void> {
  error.value = validateNewPassword()
  if (error.value) return

  saving.value = true
  try {
    const ok = await setStartupPassword(newPassword.value)
    if (ok) {
      resetFields()
    } else {
      error.value = '设置失败，请稍后重试'
    }
  } finally {
    saving.value = false
  }
}

async function updatePassword(): Promise<void> {
  if (!currentPassword.value) {
    error.value = '请输入当前密码'
    return
  }
  error.value = validateNewPassword()
  if (error.value) return

  saving.value = true
  try {
    const ok = await changeStartupPassword(currentPassword.value, newPassword.value)
    if (ok) {
      resetFields()
    } else {
      error.value = '当前密码不正确或修改失败'
    }
  } finally {
    saving.value = false
  }
}

async function removePassword(): Promise<void> {
  if (!currentPassword.value) {
    error.value = '请输入当前密码'
    return
  }

  error.value = ''
  saving.value = true
  try {
    const ok = await disableStartupPassword(currentPassword.value)
    if (ok) {
      resetFields()
    } else {
      error.value = '当前密码不正确'
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="state.passwordSettingsOpen" class="modal-scrim" @click.self="closePasswordSettings">
        <div class="dialog password-dialog" role="dialog" aria-modal="true">
          <header class="dialog-head">
            <div class="head-left">
              <div class="head-icon"><LockKeyhole :size="18" :stroke-width="1.9" /></div>
              <div>
                <h2>启动密码</h2>
                <p>进入应用前需要输入密码</p>
              </div>
            </div>
            <button class="icon-btn" title="关闭" @click="closePasswordSettings">
              <X :size="18" :stroke-width="2" />
            </button>
          </header>

          <div class="password-body">
            <div class="lock-status" :class="{ on: enabled }">
              <span class="status-dot"></span>
              <div>
                <b>{{ enabled ? '启动密码已开启' : '启动密码未开启' }}</b>
                <span>
                  {{
                    enabled
                      ? '下次启动应用需要输入密码'
                      : '开启后每次启动应用都需要输入密码'
                  }}
                </span>
              </div>
            </div>

            <label v-if="enabled" class="password-field">
              <span>当前密码</span>
              <input
                v-model="currentPassword"
                type="password"
                autocomplete="current-password"
                placeholder="输入当前密码"
              />
            </label>

            <label class="password-field">
              <span>{{ enabled ? '新密码' : '设置密码' }}</span>
              <input
                v-model="newPassword"
                type="password"
                autocomplete="new-password"
                placeholder="至少 4 位"
              />
            </label>

            <label class="password-field">
              <span>确认密码</span>
              <input
                v-model="confirmPassword"
                type="password"
                autocomplete="new-password"
                placeholder="再次输入密码"
              />
            </label>

            <p v-if="error" class="password-error">{{ error }}</p>

            <div class="password-actions">
              <button
                v-if="enabled"
                type="button"
                class="danger-text"
                :disabled="saving"
                @click="removePassword"
              >
                关闭启动密码
              </button>
              <span class="actions-spacer"></span>
              <button
                v-if="enabled"
                type="button"
                class="primary-btn"
                :disabled="saving"
                @click="updatePassword"
              >
                {{ saving ? '处理中…' : '修改密码' }}
              </button>
              <button
                v-else
                type="button"
                class="primary-btn"
                :disabled="saving"
                @click="enablePassword"
              >
                {{ saving ? '处理中…' : '启用密码' }}
              </button>
            </div>

            <p class="password-hint">
              至少 4 位；启动密码只限制进入应用，不加密本地数据库文件。
            </p>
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
  width: min(440px, 100%);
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

.password-body {
  display: flex;
  flex-direction: column;
  gap: 13px;
  padding: 4px 22px 20px;
  overflow-y: auto;
}

.lock-status {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  padding: 11px 12px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
}

.status-dot {
  width: 8px;
  height: 8px;
  margin-top: 5px;
  flex: none;
  border-radius: 50%;
  background: var(--text-3);
}

.lock-status.on {
  border-color: color-mix(in srgb, var(--green) 40%, var(--border));
  background: color-mix(in srgb, var(--green) 8%, var(--surface-2));
}

.lock-status.on .status-dot {
  background: var(--green);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--green) 18%, transparent);
}

.lock-status b {
  display: block;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text);
}

.lock-status span {
  display: block;
  margin-top: 2px;
  font-size: 11px;
  color: var(--text-3);
}

.password-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.password-field > span {
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: var(--text-2);
}

.password-field input {
  width: 100%;
  height: 38px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--surface-2);
  padding: 0 12px;
  font-size: 13px;
  color: var(--text);
  transition: border-color 0.18s var(--ease-soft), box-shadow 0.18s var(--ease-soft),
    background-color 0.18s var(--ease-soft);
}

.password-field input::placeholder {
  color: var(--text-3);
}

.password-field input:focus {
  border-color: var(--accent);
  background: var(--surface-solid);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.password-error {
  margin: -2px 0 0;
  font-size: 11.5px;
  color: var(--rose);
}

.password-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 2px;
}

.actions-spacer {
  flex: 1;
}

.danger-text {
  height: 38px;
  padding: 0 4px;
  font-size: 11.5px;
  font-weight: 500;
  color: var(--rose);
  transition: opacity 0.18s var(--ease-soft);
}

.danger-text:hover {
  opacity: 0.75;
}

.danger-text:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.password-hint {
  margin: 2px 0 0;
  font-size: 11px;
  line-height: 1.6;
  color: var(--text-3);
}

@media (max-width: 520px) {
  .dialog-head {
    padding: 16px 16px 10px;
  }

  .password-body {
    padding: 4px 16px 16px;
  }
}
</style>
