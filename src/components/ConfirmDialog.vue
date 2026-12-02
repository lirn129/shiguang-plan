<script setup lang="ts">
import { AlertTriangle } from '@lucide/vue'
import { cancelConfirm, resolveConfirm, state } from '../store/plan'
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="state.confirm" class="modal-scrim" @click.self="cancelConfirm">
        <div class="dialog" role="alertdialog" aria-modal="true">
          <div class="icon-wrap">
            <AlertTriangle :size="22" :stroke-width="1.8" />
          </div>
          <h2>{{ state.confirm.title }}</h2>
          <p>{{ state.confirm.message }}</p>
          <div class="actions">
            <button class="ghost-btn" @click="cancelConfirm">取消</button>
            <button class="danger-btn" @click="resolveConfirm">
              {{ state.confirm.confirmText }}
            </button>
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
  z-index: 80;
  display: grid;
  place-items: center;
  padding: 22px;
  background: var(--scrim);
  backdrop-filter: blur(6px);
}

.dialog {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: min(360px, 100%);
  padding: 26px 24px 20px;
  border-radius: 20px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  box-shadow: var(--shadow-pop);
  text-align: center;
}

.icon-wrap {
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  margin-bottom: 12px;
  border-radius: 14px;
  color: var(--rose);
  background: var(--rose-soft);
}

.dialog h2 {
  margin: 0 0 6px;
  font-size: 16px;
  font-weight: 700;
}

.dialog p {
  margin: 0 0 20px;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--text-2);
  word-break: break-word;
}

.actions {
  display: flex;
  gap: 9px;
  width: 100%;
}

.actions > * {
  flex: 1;
}

.danger-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 40px;
  border-radius: 12px;
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  background: linear-gradient(135deg, #f43f5e, #fb7185);
  box-shadow: 0 10px 24px -14px #f43f5e;
  transition: transform 0.2s var(--ease-out), filter 0.2s var(--ease-soft);
}

.danger-btn:hover {
  transform: translateY(-1px);
  filter: saturate(1.1);
}

.danger-btn:active {
  transform: scale(0.98);
}
</style>
