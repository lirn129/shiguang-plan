<script setup lang="ts">
import { ref, watch } from 'vue'
import { Plus, SlidersHorizontal, Trash2, X } from '@lucide/vue'
import type { Status } from '../types'
import {
  addStatus,
  closeStatusManager,
  removeStatus,
  requestConfirm,
  state,
  updateStatus,
} from '../store/plan'

const rows = ref<Status[]>([])
const newName = ref('')
const newColor = ref('#6366f1')

watch(
  () => state.statusManagerOpen,
  (open) => {
    if (!open) return
    rows.value = state.statuses.map((status) => ({ ...status }))
    newName.value = ''
    newColor.value = '#6366f1'
  },
)

watch(
  () => state.statuses,
  (statuses) => {
    if (!state.statusManagerOpen) return
    rows.value = statuses.map((status) => ({ ...status }))
  },
)

function countFor(id: number): number {
  return state.events.filter((event) => event.statusId === id).length
}

function commit(row: Status): void {
  if (!row.name.trim()) return
  void updateStatus(row)
}

function blurRow(row: Status): void {
  if (!row.name.trim()) {
    const original = state.statuses.find((status) => status.id === row.id)
    row.name = original?.name ?? ''
    return
  }
  commit(row)
}

async function add(): Promise<void> {
  if (!newName.value.trim()) return
  await addStatus(newName.value, newColor.value)
  newName.value = ''
}

function askDelete(row: Status): void {
  requestConfirm(
    {
      title: '删除状态？',
      message: `「${row.name}」下的日程会保留，但不再带有此状态。`,
      confirmText: '删除',
    },
    () => void removeStatus(row.id),
  )
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="state.statusManagerOpen" class="modal-scrim" @click.self="closeStatusManager">
        <div class="dialog status-dialog" role="dialog" aria-modal="true">
          <header class="dialog-head">
            <div class="head-left">
              <div class="head-icon"><SlidersHorizontal :size="18" :stroke-width="1.9" /></div>
              <div>
                <h2>状态与颜色</h2>
                <p>为日程建立自己的分类方式</p>
              </div>
            </div>
            <button class="icon-btn" title="关闭" @click="closeStatusManager">
              <X :size="18" :stroke-width="2" />
            </button>
          </header>

          <div class="status-body">
            <div class="status-rows">
              <div v-for="row in rows" :key="row.id" class="status-row">
                <label class="swatch-wrap" :style="{ background: row.color }" title="选择颜色">
                  <input v-model="row.color" type="color" @change="commit(row)" />
                </label>
                <input
                  v-model="row.name"
                  class="name-input"
                  maxlength="16"
                  @blur="blurRow(row)"
                  @keydown.enter.prevent="($event.target as HTMLElement).blur()"
                />
                <span class="usage">{{ countFor(row.id) }} 项</span>
                <button class="row-delete" title="删除状态" @click="askDelete(row)">
                  <Trash2 :size="14" :stroke-width="1.9" />
                </button>
              </div>

              <p v-if="!rows.length" class="no-status">还没有状态，先在下方添加一个吧。</p>
            </div>

            <div class="add-row">
              <label class="swatch-wrap" :style="{ background: newColor }" title="选择颜色">
                <input v-model="newColor" type="color" />
              </label>
              <input
                v-model="newName"
                class="name-input"
                maxlength="16"
                placeholder="新状态名称，如「阅读」"
                @keydown.enter.prevent="add"
              />
              <button class="primary-btn add-status" @click="add">
                <Plus :size="15" :stroke-width="2.5" />
                添加
              </button>
            </div>

            <p class="hint">
              颜色会同步到年视图、月视图与日程条目。纪念日的爱心标记是独立的，不受状态影响。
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
  z-index: 70;
  display: grid;
  place-items: center;
  padding: 22px;
  background: var(--scrim);
  backdrop-filter: blur(6px);
}

.dialog {
  width: min(500px, 100%);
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
  font-size: 11px;
  color: var(--text-3);
}

.status-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 4px 22px 20px;
  overflow-y: auto;
}

.status-rows {
  display: flex;
  flex-direction: column;
  gap: 7px;
  max-height: 48vh;
  overflow-y: auto;
}

.status-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
  transition: border-color 0.18s var(--ease-soft);
}

.status-row:focus-within {
  border-color: var(--accent);
}

.swatch-wrap {
  position: relative;
  display: block;
  width: 28px;
  height: 28px;
  flex: none;
  border-radius: 9px;
  box-shadow: inset 0 0 0 1px rgba(0, 0, 0, 0.12);
  cursor: pointer;
  overflow: hidden;
}

.swatch-wrap input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  padding: 0;
  border: 0;
  opacity: 0;
  cursor: pointer;
}

.name-input {
  flex: 1;
  min-width: 0;
  border: 0;
  background: transparent;
  font-size: 13px;
  font-weight: 500;
  color: var(--text);
}

.name-input::placeholder {
  color: var(--text-3);
  font-weight: 400;
}

.usage {
  flex: none;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  color: var(--text-3);
  background: var(--surface-solid);
}

.row-delete {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  flex: none;
  border-radius: 8px;
  color: var(--text-3);
  transition: color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft);
}

.row-delete:hover {
  color: var(--rose);
  background: var(--rose-soft);
}

.add-row {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 9px 10px;
  border-radius: 12px;
  border: 1px dashed var(--border-strong);
  background: var(--surface-2);
}

.add-row .name-input {
  height: 26px;
}

.add-status {
  height: 34px;
  padding: 0 13px;
  font-size: 12px;
}

.no-status {
  margin: 4px 0;
  font-size: 12px;
  color: var(--text-3);
  text-align: center;
}

.hint {
  margin: 0;
  font-size: 11px;
  line-height: 1.6;
  color: var(--text-3);
}

@media (max-width: 520px) {
  .dialog-head {
    padding: 16px 16px 10px;
  }

  .status-body {
    padding: 4px 16px 16px;
  }
}
</style>
