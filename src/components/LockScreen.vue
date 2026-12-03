<script setup lang="ts">
import { nextTick, onMounted, ref } from 'vue'
import { CalendarDays, LockKeyhole } from '@lucide/vue'
import { unlockWithPassword } from '../store/plan'

const password = ref('')
const error = ref('')
const checking = ref(false)
const inputRef = ref<HTMLInputElement | null>(null)

onMounted(() => {
  inputRef.value?.focus()
})

async function submit(): Promise<void> {
  if (checking.value) return
  if (!password.value) {
    error.value = '请输入启动密码'
    inputRef.value?.focus()
    return
  }

  checking.value = true
  error.value = ''
  try {
    const ok = await unlockWithPassword(password.value)
    if (!ok) {
      error.value = '密码不正确，请重试'
      password.value = ''
      await nextTick()
      inputRef.value?.focus()
    }
  } finally {
    checking.value = false
  }
}
</script>

<template>
  <section class="lock-screen">
    <div class="lock-card">
      <div class="lock-logo">
        <CalendarDays :size="25" :stroke-width="1.8" />
      </div>
      <p class="lock-eyebrow">时光计划</p>
      <h1>输入启动密码</h1>
      <p class="lock-sub">进入你的记事与待办</p>

      <form class="lock-form" @submit.prevent="submit">
        <div class="lock-field" :class="{ invalid: Boolean(error) }">
          <LockKeyhole :size="18" :stroke-width="1.9" />
          <input
            ref="inputRef"
            v-model="password"
            type="password"
            placeholder="输入启动密码"
            autocomplete="current-password"
            :disabled="checking"
          />
        </div>
        <p v-if="error" class="lock-error">{{ error }}</p>
        <button class="primary-btn lock-submit" type="submit" :disabled="checking">
          {{ checking ? '验证中…' : '进入' }}
        </button>
      </form>

      <p class="lock-foot">密码仅保存在本机</p>
    </div>
  </section>
</template>

<style scoped>
.lock-screen {
  flex: 1;
  min-height: 0;
  display: grid;
  place-items: center;
  padding: 22px;
}

.lock-card {
  position: relative;
  width: min(380px, 100%);
  padding: 38px 34px 26px;
  border-radius: 24px;
  border: 1px solid var(--border);
  background: color-mix(in srgb, var(--surface-solid) 88%, transparent);
  box-shadow: var(--shadow-pop);
  backdrop-filter: blur(20px) saturate(1.2);
  text-align: center;
  animation: lockIn 0.5s var(--ease-out) both;
}

.lock-logo {
  display: grid;
  place-items: center;
  width: 54px;
  height: 54px;
  margin: 0 auto 14px;
  border-radius: 17px;
  color: #fff;
  background: linear-gradient(140deg, var(--accent), var(--accent-2));
  box-shadow: 0 18px 34px -16px var(--accent);
}

.lock-eyebrow {
  margin: 0 0 4px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.18em;
  color: var(--text-3);
}

.lock-card h1 {
  margin: 0;
  font-size: clamp(22px, 3vh, 27px);
  font-weight: 700;
  letter-spacing: -0.01em;
  color: var(--text);
}

.lock-sub {
  margin: 7px 0 0;
  font-size: 12px;
  color: var(--text-2);
}

.lock-form {
  margin-top: 22px;
}

.lock-field {
  display: flex;
  align-items: center;
  gap: 9px;
  height: 46px;
  padding: 0 13px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  transition: border-color 0.2s var(--ease-soft), box-shadow 0.2s var(--ease-soft),
    background-color 0.2s var(--ease-soft);
}

.lock-field:focus-within {
  border-color: var(--accent);
  background: var(--surface-solid);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.lock-field.invalid {
  border-color: var(--rose);
  box-shadow: 0 0 0 3px var(--rose-soft);
}

.lock-field > svg {
  flex: none;
  color: var(--text-3);
}

.lock-field input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: 0;
  background: transparent;
  color: var(--text);
  font-size: 15px;
  letter-spacing: 0.04em;
}

.lock-field input::placeholder {
  color: var(--text-3);
  letter-spacing: 0;
}

.lock-error {
  margin: 9px 0 0;
  font-size: 11.5px;
  color: var(--rose);
  text-align: left;
}

.lock-submit {
  width: 100%;
  height: 44px;
  margin-top: 13px;
  font-size: 15px;
}

.lock-foot {
  margin: 18px 0 0;
  font-size: 11px;
  color: var(--text-3);
}

@keyframes lockIn {
  from {
    opacity: 0;
    transform: translateY(12px) scale(0.985);
  }
}
</style>
