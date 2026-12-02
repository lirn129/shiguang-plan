<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { Check, Heart, Trash2, X } from '@lucide/vue'
import type { EventDraft } from '../types'
import {
  closeEditor,
  removeEvent,
  requestConfirm,
  saveEditing,
  state,
} from '../store/plan'

const PRESET_COLORS = [
  '#6366f1',
  '#3b82f6',
  '#06b6d4',
  '#10b981',
  '#f59e0b',
  '#ef4444',
  '#ec4899',
  '#8b5cf6',
  '#64748b',
]

const form = ref<EventDraft | null>(null)
const titleInput = ref<HTMLInputElement | null>(null)

watch(
  () => state.editing,
  (value) => {
    form.value = value ? { ...value } : null
    if (value) {
      void nextTick(() => titleInput.value?.focus())
    }
  },
  { immediate: true },
)

function onAnniversaryChange(event: Event): void {
  if (!form.value) return
  const checked = (event.target as HTMLInputElement).checked
  form.value.isAnniversary = checked
  if (checked) form.value.repeatYearly = true
}

function onEndDateInput(event: Event): void {
  if (!form.value) return
  form.value.endDate = (event.target as HTMLInputElement).value || null
}

function onCustomColor(event: Event): void {
  if (!form.value) return
  form.value.color = (event.target as HTMLInputElement).value
}

async function submit(): Promise<void> {
  if (!form.value) return
  await saveEditing(form.value)
}

function askDelete(): void {
  if (!form.value?.id) return
  const id = form.value.id
  const title = form.value.title || '这条日程'
  requestConfirm(
    {
      title: '删除日程？',
      message: `「${title}」删除后将无法恢复。`,
      confirmText: '删除',
    },
    () => void removeEvent(id),
  )
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="form" class="modal-scrim" @click.self="closeEditor">
        <div class="dialog" role="dialog" aria-modal="true">
          <header class="dialog-head">
            <div class="head-text">
              <p class="eyebrow">{{ form.id ? '编辑日程' : '新建日程' }}</p>
              <h2>{{ form.id ? '调整这条安排' : '记录一段时光' }}</h2>
            </div>
            <button class="icon-btn" title="关闭" @click="closeEditor">
              <X :size="18" :stroke-width="2" />
            </button>
          </header>

          <form class="dialog-body" @submit.prevent="submit">
            <input
              ref="titleInput"
              v-model="form.title"
              class="title-input"
              placeholder="要安排点什么？"
              maxlength="120"
            />

            <div class="date-grid">
              <div>
                <span class="field-label">开始日期</span>
                <input v-model="form.date" type="date" class="date-input" required />
              </div>
              <div>
                <span class="field-label">结束日期（可选）</span>
                <input
                  :value="form.endDate ?? ''"
                  type="date"
                  class="date-input"
                  @input="onEndDateInput"
                />
              </div>
            </div>

            <div>
              <span class="field-label">状态</span>
              <div class="status-row">
                <button
                  v-for="status in state.statuses"
                  :key="status.id"
                  type="button"
                  class="status-choice"
                  :class="{ active: form.statusId === status.id }"
                  @click="form.statusId = status.id"
                >
                  <i :style="{ background: status.color }"></i>
                  {{ status.name }}
                </button>
                <button
                  type="button"
                  class="status-choice"
                  :class="{ active: form.statusId === null }"
                  @click="form.statusId = null"
                >
                  无状态
                </button>
              </div>
            </div>

            <div>
              <span class="field-label">标记颜色</span>
              <div class="color-row">
                <button
                  type="button"
                  class="color-none"
                  :class="{ active: !form.color }"
                  @click="form.color = null"
                >
                  跟随状态
                </button>
                <button
                  v-for="color in PRESET_COLORS"
                  :key="color"
                  type="button"
                  class="swatch"
                  :class="{ active: form.color === color }"
                  :style="{ background: color }"
                  :title="color"
                  @click="form.color = color"
                >
                  <Check v-if="form.color === color" :size="12" :stroke-width="3" />
                </button>
                <label class="custom-color" title="自定义颜色">
                  <input
                    :value="form.color ?? '#6366f1'"
                    type="color"
                    @input="onCustomColor"
                  />
                  <span>自定义</span>
                </label>
              </div>
            </div>

            <div class="switches">
              <label class="switch-item">
                <span class="switch-text">
                  <span class="switch-title">
                    <Heart :size="13" :stroke-width="2" />
                    标记为纪念日
                  </span>
                  <span class="switch-desc">在日历中显示爱心标记</span>
                </span>
                <span class="switch">
                  <input
                    type="checkbox"
                    :checked="form.isAnniversary"
                    @change="onAnniversaryChange"
                  />
                  <span class="track"><span class="knob"></span></span>
                </span>
              </label>

              <label class="switch-item">
                <span class="switch-text">
                  <span class="switch-title">每年重复</span>
                  <span class="switch-desc">每年同一天自动出现</span>
                </span>
                <span class="switch">
                  <input v-model="form.repeatYearly" type="checkbox" />
                  <span class="track"><span class="knob"></span></span>
                </span>
              </label>
            </div>

            <div>
              <span class="field-label">备注</span>
              <textarea
                v-model="form.note"
                class="note-input"
                placeholder="补充一些细节…"
                maxlength="2000"
              ></textarea>
            </div>

            <footer class="dialog-foot">
              <button
                v-if="form.id"
                type="button"
                class="danger-btn"
                @click="askDelete"
              >
                <Trash2 :size="15" :stroke-width="1.9" />
                删除
              </button>
              <div class="foot-spacer"></div>
              <button type="button" class="ghost-btn" @click="closeEditor">取消</button>
              <button type="submit" class="primary-btn" :disabled="state.saving">
                <Check :size="16" :stroke-width="2.6" />
                {{ state.saving ? '保存中…' : '保存日程' }}
              </button>
            </footer>
          </form>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-scrim {
  position: fixed;
  inset: 0;
  z-index: 60;
  display: grid;
  place-items: center;
  padding: 22px;
  background: var(--scrim);
  backdrop-filter: blur(6px);
}

.dialog {
  width: min(540px, 100%);
  max-height: calc(100vh - 44px);
  display: flex;
  flex-direction: column;
  border-radius: 22px;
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

.eyebrow {
  margin: 0 0 3px;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.16em;
  color: var(--accent-text);
}

.head-text h2 {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0.01em;
}

.dialog-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 4px 22px 20px;
  overflow-y: auto;
}

.title-input {
  width: 100%;
  padding: 8px 2px 12px;
  border: 0;
  border-bottom: 1px solid var(--border);
  background: transparent;
  font-size: 20px;
  font-weight: 600;
  color: var(--text);
  transition: border-color 0.2s var(--ease-soft);
}

.title-input::placeholder {
  color: var(--text-3);
  font-weight: 500;
}

.title-input:focus {
  border-color: var(--accent);
}

.date-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.status-row {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.status-choice {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 11px;
  border-radius: 999px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  font-size: 12px;
  font-weight: 500;
  color: var(--text-2);
  transition: border-color 0.18s var(--ease-soft), color 0.18s var(--ease-soft),
    background-color 0.18s var(--ease-soft), transform 0.18s var(--ease-out);
}

.status-choice:hover {
  color: var(--text);
  border-color: var(--border-strong);
}

.status-choice.active {
  color: var(--text);
  border-color: var(--accent);
  background: var(--accent-soft);
}

.status-choice i {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.color-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.color-none {
  height: 30px;
  padding: 0 11px;
  border-radius: 999px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  font-size: 11.5px;
  color: var(--text-2);
  transition: border-color 0.18s var(--ease-soft), color 0.18s var(--ease-soft),
    background-color 0.18s var(--ease-soft);
}

.color-none:hover {
  color: var(--text);
}

.color-none.active {
  border-color: var(--accent);
  color: var(--accent-text);
  background: var(--accent-soft);
}

.swatch {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 50%;
  color: #fff;
  box-shadow: inset 0 0 0 1px rgba(0, 0, 0, 0.12);
  transition: transform 0.18s var(--ease-out), box-shadow 0.18s var(--ease-soft);
}

.swatch:hover {
  transform: scale(1.14);
}

.swatch.active {
  box-shadow: 0 0 0 2px var(--surface-solid), 0 0 0 4px currentColor;
}

.custom-color {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 10px;
  border-radius: 999px;
  border: 1px dashed var(--border-strong);
  font-size: 11px;
  color: var(--text-3);
  cursor: pointer;
  transition: color 0.18s var(--ease-soft), border-color 0.18s var(--ease-soft);
}

.custom-color:hover {
  color: var(--text-2);
  border-color: var(--accent);
}

.custom-color input {
  width: 16px;
  height: 16px;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: none;
  cursor: pointer;
}

.custom-color input::-webkit-color-swatch-wrapper {
  padding: 0;
}

.custom-color input::-webkit-color-swatch {
  border: none;
  border-radius: 50%;
}

.switches {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.switch-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  cursor: pointer;
}

.switch-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.switch-title {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text);
}

.switch-desc {
  font-size: 10px;
  color: var(--text-3);
}

.switch {
  position: relative;
  flex: none;
}

.switch input {
  position: absolute;
  inset: 0;
  opacity: 0;
  cursor: pointer;
}

.track {
  display: block;
  width: 38px;
  height: 22px;
  padding: 2px;
  border-radius: 999px;
  background: var(--surface-3);
  transition: background-color 0.22s var(--ease-soft);
}

.knob {
  display: block;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 1px 3px rgba(16, 24, 40, 0.25);
  transition: transform 0.22s var(--ease-out);
}

.switch input:checked + .track {
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
}

.switch input:checked + .track .knob {
  transform: translateX(16px);
}

.switch input:focus-visible + .track {
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.dialog-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-top: 4px;
}

.foot-spacer {
  flex: 1;
}

.danger-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 40px;
  padding: 0 13px;
  border-radius: 11px;
  color: var(--rose);
  font-size: 12.5px;
  font-weight: 500;
  transition: background-color 0.18s var(--ease-soft);
}

.danger-btn:hover {
  background: var(--rose-soft);
}

@media (max-width: 560px) {
  .date-grid,
  .switches {
    grid-template-columns: 1fr;
  }

  .dialog-head {
    padding: 16px 16px 10px;
  }

  .dialog-body {
    padding: 4px 16px 16px;
  }
}
</style>
