<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  ChevronRight,
  Database,
  Download,
  Upload,
  X,
} from '@lucide/vue'
import {
  closeDataTransfer,
  exportData,
  importDataFromText,
  notify,
  state,
} from '../store/plan'
import { isTauriEnvironment, pickBackupFile } from '../lib/backupFile'

const fileInput = ref<HTMLInputElement | null>(null)
const exporting = ref(false)

const todoCount = computed(() => state.todos.length)
const noteCount = computed(() => state.notes.length)
const statusCount = computed(() => state.statuses.length)

watch(
  () => state.dataTransferOpen,
  (open) => {
    if (!open) return
    exporting.value = false
  },
)

async function handleExport(): Promise<void> {
  if (exporting.value) return
  exporting.value = true
  try {
    await exportData()
  } finally {
    exporting.value = false
  }
}

async function handleImport(): Promise<void> {
  if (exporting.value) return
  try {
    if (isTauriEnvironment()) {
      const file = await pickBackupFile()
      if (file) await importDataFromText(file.text)
      return
    }
    fileInput.value?.click()
  } catch (error) {
    notify(`读取文件失败：${error instanceof Error ? error.message : String(error)}`)
  }
}

async function handleFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  try {
    await importDataFromText(await file.text())
  } catch (error) {
    notify(`读取文件失败：${error instanceof Error ? error.message : String(error)}`)
  } finally {
    input.value = ''
  }
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div v-if="state.dataTransferOpen" class="modal-scrim" @click.self="closeDataTransfer">
        <div class="dialog transfer-dialog" role="dialog" aria-modal="true">
          <header class="dialog-head">
            <div class="head-left">
              <div class="head-icon"><Database :size="18" :stroke-width="1.9" /></div>
              <div>
                <h2>数据备份</h2>
                <p>导出或导入本机数据</p>
              </div>
            </div>
            <button class="icon-btn" title="关闭" @click="closeDataTransfer">
              <X :size="18" :stroke-width="2" />
            </button>
          </header>

          <div class="transfer-body">
            <div class="stats">
              <div class="stat">
                <b>{{ todoCount }}</b>
                <span>待办</span>
              </div>
              <div class="stat">
                <b>{{ noteCount }}</b>
                <span>记事</span>
              </div>
              <div class="stat">
                <b>{{ statusCount }}</b>
                <span>状态</span>
              </div>
            </div>

            <button class="transfer-action" :disabled="exporting" @click="handleExport">
              <span class="action-icon export"><Download :size="19" :stroke-width="1.9" /></span>
              <span class="action-text">
                <b>导出备份</b>
                <small>保存为 JSON 文件，建议定期备份</small>
              </span>
              <ChevronRight :size="17" :stroke-width="2" class="action-arrow" />
            </button>

            <button class="transfer-action" :disabled="exporting" @click="handleImport">
              <span class="action-icon import"><Upload :size="19" :stroke-width="1.9" /></span>
              <span class="action-text">
                <b>从文件导入</b>
                <small>选择此前导出的 JSON 备份文件</small>
              </span>
              <ChevronRight :size="17" :stroke-width="2" class="action-arrow" />
            </button>

            <p class="transfer-hint">
              备份包含待办、记事、记事分类、标签和状态颜色，并兼容旧版每日记事备份。导入会覆盖当前全部数据，操作前会再次确认。
              启动密码和主题偏好保存在本机设置中，不包含在备份文件里。
            </p>

            <p v-if="state.storageMode === 'remote'" class="transfer-warning">
              当前是远程同步模式：导入的数据会和云端数据合并，可能产生重复。建议先在「账号与同步」切换到「仅本机」再导入。
            </p>

            <input
              ref="fileInput"
              class="file-input"
              type="file"
              accept=".json,application/json"
              @change="handleFileChange"
            />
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

.transfer-body {
  display: flex;
  flex-direction: column;
  gap: 9px;
  padding: 2px 22px 20px;
  overflow-y: auto;
}

.stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  padding: 11px;
  margin-bottom: 3px;
  border-radius: 13px;
  border: 1px solid var(--border);
  background: var(--surface-2);
}

.stat {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.stat b {
  font-size: 19px;
  font-weight: 700;
  line-height: 1.15;
  font-variant-numeric: tabular-nums;
  color: var(--text);
}

.stat span {
  font-size: 11.5px;
  color: var(--text-3);
}

.transfer-action {
  display: flex;
  align-items: center;
  gap: 11px;
  width: 100%;
  padding: 11px 12px;
  border-radius: 13px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  text-align: left;
  transition: border-color 0.18s var(--ease-soft), background-color 0.18s var(--ease-soft),
    transform 0.18s var(--ease-out);
}

.transfer-action:hover:not(:disabled) {
  border-color: var(--border-strong);
  background: var(--surface-2);
  transform: translateY(-1px);
}

.transfer-action:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.action-icon {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  flex: none;
  border-radius: 11px;
}

.action-icon.export {
  color: var(--accent-text);
  background: var(--accent-soft);
}

.action-icon.import {
  color: var(--green);
  background: color-mix(in srgb, var(--green) 13%, transparent);
}

.action-text {
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}

.action-text b {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
}

.action-text small {
  font-size: 11.5px;
  color: var(--text-3);
}

.action-arrow {
  flex: none;
  color: var(--text-3);
}

.transfer-warning {
  margin: 10px 0 0;
  padding: 8px 10px;
  border-radius: 9px;
  font-size: 11.5px;
  line-height: 1.55;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.transfer-hint {
  margin: 3px 1px 0;
  font-size: 11.5px;
  line-height: 1.65;
  color: var(--text-3);
}

.file-input {
  display: none;
}

@media (max-width: 520px) {
  .dialog-head {
    padding: 16px 16px 10px;
  }

  .transfer-body {
    padding: 2px 16px 16px;
  }
}
</style>
