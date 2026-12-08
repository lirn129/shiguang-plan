<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { CalendarDays, Cloud, LockKeyhole, Server, UserRound } from '@lucide/vue'
import { loginRemote, registerRemote, setStorageMode, state } from '../store/plan'
import { DEFAULT_SERVER } from '../lib/sync'

const mode = ref<'login' | 'register'>('login')
const server = ref(state.serverUrl || DEFAULT_SERVER)
const username = ref(state.session?.username ?? '')
const password = ref('')
const confirm = ref('')
const error = ref('')
const busy = ref(false)

onMounted(() => {
  document.querySelector<HTMLInputElement>('.auth-field input')?.focus()
})

async function submit(): Promise<void> {
  if (busy.value) return
  const name = username.value.trim()
  if (!server.value.trim()) {
    error.value = '请填写服务器地址'
    return
  }
  if (!/^https?:\/\//i.test(server.value.trim())) {
    error.value = '服务器地址需要以 http:// 或 https:// 开头'
    return
  }
  if (!name) {
    error.value = '请填写用户名'
    return
  }
  if (mode.value === 'register' && password.value.length < 6) {
    error.value = '密码至少 6 位'
    return
  }
  if (mode.value === 'register' && password.value !== confirm.value) {
    error.value = '两次输入的密码不一致'
    return
  }

  busy.value = true
  error.value = ''
  try {
    if (mode.value === 'register') {
      await registerRemote(server.value, name, password.value)
    } else {
      await loginRemote(server.value, name, password.value)
    }
  } catch (err) {
    error.value = err instanceof Error ? err.message : '操作失败，请重试'
  } finally {
    busy.value = false
  }
}

function useLocal(): void {
  setStorageMode('local')
}
</script>

<template>
  <section class="auth-screen">
    <div class="auth-card">
      <div class="auth-logo">
        <CalendarDays :size="24" :stroke-width="1.8" />
      </div>
      <p class="auth-eyebrow">时光计划 · 远程存储</p>
      <h1>{{ mode === 'login' ? '登录账号' : '创建账号' }}</h1>
      <p class="auth-sub">
        {{ mode === 'login' ? '登录后把待办和记事同步到自己的服务器' : '第一次使用，创建一个自己的账号' }}
      </p>

      <div class="auth-mode">
        <button
          type="button"
          class="auth-mode-item"
          :class="{ active: mode === 'login' }"
          @click="mode = 'login'; error = ''"
        >
          登录
        </button>
        <button
          type="button"
          class="auth-mode-item"
          :class="{ active: mode === 'register' }"
          @click="mode = 'register'; error = ''"
        >
          注册
        </button>
      </div>

      <form class="auth-form" @submit.prevent="submit">
        <label class="auth-field">
          <Server :size="16" :stroke-width="1.8" />
          <input
            v-model="server"
            type="text"
            placeholder="服务器地址，如 http://127.0.0.1:8787"
            spellcheck="false"
            :disabled="busy"
          />
        </label>
        <label class="auth-field">
          <UserRound :size="16" :stroke-width="1.8" />
          <input
            v-model="username"
            type="text"
            placeholder="用户名"
            autocomplete="username"
            spellcheck="false"
            :disabled="busy"
          />
        </label>
        <label class="auth-field">
          <LockKeyhole :size="16" :stroke-width="1.8" />
          <input
            v-model="password"
            type="password"
            placeholder="密码"
            :autocomplete="mode === 'register' ? 'new-password' : 'current-password'"
            :disabled="busy"
          />
        </label>
        <label v-if="mode === 'register'" class="auth-field">
          <LockKeyhole :size="16" :stroke-width="1.8" />
          <input
            v-model="confirm"
            type="password"
            placeholder="再输入一次密码"
            autocomplete="new-password"
            :disabled="busy"
          />
        </label>

        <p v-if="error" class="auth-error">{{ error }}</p>

        <button class="primary-btn auth-submit" type="submit" :disabled="busy">
          <Cloud :size="16" :stroke-width="2" />
          {{ busy ? '请稍候…' : mode === 'login' ? '登录并同步' : '注册并同步' }}
        </button>
      </form>

      <div class="auth-foot">
        <span>服务器还没启动？先把服务端跑起来，或继续用本地存储。</span>
        <button class="auth-link" type="button" @click="useLocal">改用本地模式</button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.auth-screen {
  flex: 1;
  min-height: 0;
  display: grid;
  place-items: center;
  padding: 22px;
}

.auth-card {
  width: min(440px, 100%);
  padding: 32px 34px 24px;
  border-radius: 24px;
  border: 1px solid var(--border);
  background: color-mix(in srgb, var(--surface-solid) 92%, transparent);
  box-shadow: var(--shadow-pop);
  backdrop-filter: blur(20px) saturate(1.2);
  text-align: center;
}

.auth-logo {
  display: grid;
  place-items: center;
  width: 54px;
  height: 54px;
  margin: 0 auto 14px;
  border-radius: 16px;
  color: #fff;
  background: linear-gradient(140deg, var(--accent), var(--accent-2));
  box-shadow: 0 16px 30px -14px var(--accent);
}

.auth-eyebrow {
  margin: 0 0 6px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.14em;
  color: var(--text-3);
}

.auth-card h1 {
  margin: 0;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: -0.01em;
}

.auth-sub {
  margin: 6px 0 18px;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--text-2);
}

.auth-mode {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px;
  padding: 3px;
  margin-bottom: 16px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
}

.auth-mode-item {
  height: 34px;
  border-radius: 9px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-3);
  transition: color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.auth-mode-item.active {
  color: var(--text);
  background: var(--surface-solid);
  box-shadow: 0 2px 8px rgba(16, 24, 40, 0.08);
}

.auth-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
  text-align: left;
}

.auth-field {
  display: flex;
  align-items: center;
  gap: 9px;
  height: 44px;
  padding: 0 13px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  color: var(--text-3);
  transition: border-color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.auth-field:focus-within {
  border-color: var(--accent);
  background: var(--surface-solid);
}

.auth-field input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: 0;
  outline: 0;
  background: transparent;
  font-size: 13.5px;
  color: var(--text);
}

.auth-field input::placeholder {
  color: var(--text-3);
  opacity: 0.75;
}

.auth-error {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--rose);
}

.auth-submit {
  width: 100%;
  height: 44px;
  margin-top: 6px;
  justify-content: center;
  gap: 7px;
}

.auth-foot {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-top: 16px;
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--text-3);
}

.auth-link {
  align-self: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--accent-text);
}

.auth-link:hover {
  text-decoration: underline;
}
</style>
