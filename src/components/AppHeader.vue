<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import {
  CalendarDays,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Cloud,
  Database,
  ListTodo,
  LockKeyhole,
  Moon,
  PencilLine,
  Search,
  Settings2,
  Sun,
} from '@lucide/vue'
import { addDaysKey, dayOf, monthOf, todayKey, weekNumber } from '../lib/date'
import {
  goHome,
  goToday,
  navigate,
  newNote,
  openDataTransfer,
  openDayTodo,
  openPasswordSettings,
  openSearch,
  openStatusManager,
  openSyncSettings,
  openThemeSettings,
  setView,
  state,
} from '../store/plan'

const version = __APP_VERSION__

const isHome = computed(() => state.view === 'home')
const isMonth = computed(() => state.view === 'month')
const isWeek = computed(() => state.view === 'week')
const isNotes = computed(() => state.view === 'notes')
const viewIndex = computed(() => ['home', 'week', 'month', 'year', 'notes'].indexOf(state.view))

const addMenuOpen = ref(false)
const addGroupRef = ref<HTMLElement | null>(null)

function closeAddMenu(): void {
  addMenuOpen.value = false
}

function toggleAddMenu(): void {
  addMenuOpen.value = !addMenuOpen.value
}

function createTodo(): void {
  closeAddMenu()
  openDayTodo(state.selectedDate ?? todayKey())
}

function createNote(): void {
  closeAddMenu()
  void newNote()
}

function handleDocumentClick(event: MouseEvent): void {
  if (!addMenuOpen.value) return
  if (!addGroupRef.value?.contains(event.target as Node)) closeAddMenu()
}

function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') closeAddMenu()
}

onMounted(() => {
  document.addEventListener('click', handleDocumentClick)
  document.addEventListener('keydown', handleKeydown)
})

onUnmounted(() => {
  document.removeEventListener('click', handleDocumentClick)
  document.removeEventListener('keydown', handleKeydown)
})
const weekEnd = computed(() => addDaysKey(state.weekStart, 6))
const periodMain = computed(() =>
  isWeek.value ? weekNumber(state.weekStart) : isMonth.value ? state.month : state.year,
)
const periodUnit = computed(() => (isWeek.value ? '周' : isMonth.value ? '月' : '年'))
const periodSub = computed(() => {
  if (isWeek.value) {
    return `${monthOf(state.weekStart)}月${dayOf(state.weekStart)}日 – ${monthOf(weekEnd.value)}月${dayOf(weekEnd.value)}日 · ${state.year} 年`
  }
  return isMonth.value ? `${state.year} 年 · 月度视图` : `${state.year} · 年度总览`
})
</script>

<template>
  <header class="topbar">
    <button class="brand" title="返回首页" @click="goHome">
      <div class="brand-mark">
        <CalendarDays :size="20" :stroke-width="1.9" />
      </div>
      <div class="brand-text">
        <h1>时光计划 <span class="brand-version">v{{ version }}</span></h1>
        <p>PLAN · 记事与待办</p>
      </div>
    </button>

    <div v-if="!isHome && !isNotes" class="nav">
      <div class="nav-cluster">
        <button class="icon-btn" title="上一页" @click="navigate(-1)">
          <ChevronLeft :size="18" :stroke-width="2.2" />
        </button>
        <div class="period">
          <div class="period-line">
            <span :key="periodMain" class="period-main">{{ periodMain }}</span>
            <span class="period-unit">{{ periodUnit }}</span>
          </div>
          <span class="period-sub">{{ periodSub }}</span>
        </div>
        <button class="icon-btn" title="下一页" @click="navigate(1)">
          <ChevronRight :size="18" :stroke-width="2.2" />
        </button>
      </div>
      <button class="today-btn" @click="goToday">今天</button>
    </div>

    <div class="actions">
      <div class="segmented" role="tablist" aria-label="视图切换">
        <span
          class="seg-thumb"
          :style="{ transform: `translateX(${viewIndex * 100}%)` }"
        ></span>
        <button
          class="seg-item"
          :class="{ active: state.view === 'home' }"
          role="tab"
          :aria-selected="state.view === 'home'"
          @click="goHome"
        >
          首页
        </button>
        <button
          class="seg-item"
          :class="{ active: isWeek }"
          role="tab"
          :aria-selected="isWeek"
          @click="setView('week')"
        >
          周
        </button>
        <button
          class="seg-item"
          :class="{ active: isMonth }"
          role="tab"
          :aria-selected="isMonth"
          @click="setView('month')"
        >
          月
        </button>
        <button
          class="seg-item"
          :class="{ active: state.view === 'year' }"
          role="tab"
          :aria-selected="state.view === 'year'"
          @click="setView('year')"
        >
          年
        </button>
        <button
          class="seg-item"
          :class="{ active: isNotes }"
          role="tab"
          :aria-selected="isNotes"
          @click="setView('notes')"
        >
          记事
        </button>
      </div>

      <button
        class="icon-btn sync-btn"
        :class="{ active: state.storageMode === 'remote', error: state.syncStatus === 'error' }"
        title="账号与同步"
        @click="openSyncSettings"
      >
        <Cloud :size="18" :stroke-width="1.9" />
        <span v-if="state.storageMode === 'remote'" class="sync-dot" aria-hidden="true"></span>
      </button>

      <button class="icon-btn" title="搜索（Ctrl K）" @click="openSearch">
        <Search :size="18" :stroke-width="1.9" />
      </button>

      <button class="icon-btn theme-btn" title="主题与外观" @click="openThemeSettings">
        <Transition name="icon-swap" mode="out-in">
          <Moon v-if="state.theme === 'light'" key="moon" :size="18" :stroke-width="1.9" />
          <Sun v-else key="sun" :size="18" :stroke-width="1.9" />
        </Transition>
        <span class="theme-dot" aria-hidden="true"></span>
      </button>

      <button class="icon-btn" title="状态与颜色" @click="openStatusManager">
        <Settings2 :size="18" :stroke-width="1.9" />
      </button>

      <button class="icon-btn" title="数据导入导出" @click="openDataTransfer">
        <Database :size="18" :stroke-width="1.9" />
      </button>

      <button
        class="icon-btn"
        :class="{ 'lock-enabled': state.lock.enabled }"
        title="启动密码"
        @click="openPasswordSettings"
      >
        <LockKeyhole :size="18" :stroke-width="1.9" />
      </button>

      <div ref="addGroupRef" class="add-group">
        <button class="primary-btn add-btn" @click="createTodo">
          <ListTodo :size="17" :stroke-width="2.1" />
          <span class="add-text">新建待办</span>
        </button>
        <button class="add-caret" title="更多新建方式" @click.stop="toggleAddMenu">
          <ChevronDown :size="14" :stroke-width="2.4" />
        </button>

        <Transition name="menu">
          <div v-if="addMenuOpen" class="add-menu">
            <button class="add-menu-item" @click="createTodo">
              <span class="add-menu-icon">
                <ListTodo :size="16" :stroke-width="1.9" />
              </span>
              <span class="add-menu-text">
                <b>新建待办</b>
                <small>安排今天要做的事</small>
              </span>
            </button>
            <button class="add-menu-item" @click="createNote">
              <span class="add-menu-icon note">
                <PencilLine :size="16" :stroke-width="1.9" />
              </span>
              <span class="add-menu-text">
                <b>新增记事</b>
                <small>写下想法、笔记与灵感</small>
              </span>
            </button>
          </div>
        </Transition>
      </div>
    </div>
  </header>
</template>

<style scoped>
.topbar {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 18px;
  height: var(--header-h);
  padding: 0 24px;
  border-bottom: 1px solid var(--border);
  background: color-mix(in srgb, var(--bg) 92%, transparent);
  z-index: 10;
}

.brand {
  grid-column: 1;
  display: flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
  text-align: left;
  transition: opacity 0.2s var(--ease-soft);
}

.brand:hover {
  opacity: 0.82;
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  flex: none;
  border-radius: 12px;
  color: #fff;
  background: linear-gradient(140deg, var(--accent), var(--accent-2));
  box-shadow: 0 10px 22px -12px var(--accent);
}

.brand-text {
  min-width: 0;
}

.brand-version {
  display: inline-block;
  margin-left: 6px;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: var(--text-3);
  background: var(--surface-2);
  vertical-align: 2px;
}

.brand-text h1 {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.02em;
  white-space: nowrap;
}

.brand-text p {
  margin: 0;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.16em;
  color: var(--text-3);
  white-space: nowrap;
}

.nav {
  grid-column: 2;
  justify-self: center;
  display: flex;
  align-items: center;
  gap: 10px;
}

.nav-cluster {
  display: flex;
  align-items: center;
  gap: 4px;
}

.period {
  min-width: 108px;
  padding: 0 6px;
  text-align: center;
  user-select: none;
}

.period-line {
  display: flex;
  align-items: baseline;
  justify-content: center;
  gap: 3px;
  line-height: 1.1;
}

.period-main {
  font-size: 23px;
  font-weight: 700;
  letter-spacing: -0.02em;
  font-variant-numeric: tabular-nums;
  animation: periodIn 0.35s var(--ease-out) both;
}

.period-unit {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-3);
}

.period-sub {
  display: block;
  margin-top: 2px;
  font-size: 11px;
  letter-spacing: 0.08em;
  color: var(--text-3);
  white-space: nowrap;
}

@keyframes periodIn {
  from {
    opacity: 0;
    transform: translateY(-5px);
  }
}

.today-btn {
  height: 34px;
  padding: 0 13px;
  border-radius: 10px;
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text-2);
  font-size: 13px;
  font-weight: 500;
  transition: color 0.2s var(--ease-soft), border-color 0.2s var(--ease-soft),
    background-color 0.2s var(--ease-soft);
}

.today-btn:hover {
  color: var(--text);
  border-color: var(--border-strong);
}

.actions {
  grid-column: 3;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.segmented {
  position: relative;
  flex: none;
  display: flex;
  width: 214px;
  height: 38px;
  padding: 3px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--surface-2);
}

.seg-thumb {
  position: absolute;
  top: 3px;
  left: 3px;
  width: calc((100% - 6px) / 5);
  height: calc(100% - 6px);
  border-radius: 9px;
  background: var(--surface-solid);
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.08), 0 6px 14px -8px rgba(16, 24, 40, 0.3);
  transition: transform 0.3s var(--ease-out);
}

.seg-item {
  position: relative;
  z-index: 1;
  flex: 1;
  padding: 0 2px;
  border-radius: 9px;
  font-size: 12px;
  white-space: nowrap;
  font-weight: 600;
  color: var(--text-3);
  transition: color 0.2s var(--ease-soft);
}

.seg-item.active {
  color: var(--text);
}

.theme-btn {
  position: relative;
}

.sync-btn {
  position: relative;
}

.sync-dot {
  position: absolute;
  right: 6px;
  bottom: 6px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #10b981;
  box-shadow: 0 0 0 2px var(--surface-solid);
}

.sync-btn.error .sync-dot {
  background: var(--rose);
}

.sync-btn.active {
  color: var(--accent-text);
}

.theme-btn :deep(svg) {
  transition: transform 0.4s var(--ease-out);
}

.theme-dot {
  position: absolute;
  right: 7px;
  bottom: 7px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  box-shadow: 0 0 0 2px var(--surface-solid);
  transition: background 0.3s var(--ease-soft);
}

.icon-swap-enter-active,
.icon-swap-leave-active {
  transition: opacity 0.18s var(--ease-soft), transform 0.25s var(--ease-out);
}

.icon-swap-enter-from {
  opacity: 0;
  transform: rotate(-70deg) scale(0.6);
}

.icon-swap-leave-to {
  opacity: 0;
  transform: rotate(70deg) scale(0.6);
}

.lock-enabled {
  color: var(--accent-text);
}

.add-text {
  white-space: nowrap;
}

.add-group {
  position: relative;
  display: inline-flex;
  align-items: stretch;
  height: 40px;
  flex: none;
  border-radius: 12px;
  background: linear-gradient(135deg, var(--accent), var(--accent-2));
  box-shadow: 0 10px 24px -12px var(--accent);
  transition: box-shadow 0.2s var(--ease-out);
}

.add-group:hover {
  box-shadow: 0 16px 30px -14px var(--accent);
}

.add-group .add-btn {
  height: 40px;
  padding: 0 12px 0 17px;
  border-radius: 12px 0 0 12px;
  background: transparent;
  box-shadow: none;
}

.add-group .add-btn:hover {
  transform: none;
  box-shadow: none;
  filter: none;
}

.add-caret {
  display: grid;
  place-items: center;
  width: 30px;
  flex: none;
  color: #fff;
  border-left: 1px solid rgba(255, 255, 255, 0.24);
  border-radius: 0 12px 12px 0;
  transition: background-color 0.18s var(--ease-soft);
}

.add-caret:hover {
  background: rgba(255, 255, 255, 0.12);
}

.add-menu {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  z-index: 30;
  width: 218px;
  padding: 6px;
  border-radius: 14px;
  border: 1px solid var(--border);
  background: var(--surface-solid);
  box-shadow: var(--shadow-pop);
  transform-origin: top right;
}

.add-menu-item {
  display: flex;
  align-items: center;
  gap: 9px;
  width: 100%;
  padding: 8px 9px;
  border-radius: 10px;
  text-align: left;
  transition: background-color 0.16s var(--ease-soft);
}

.add-menu-item:hover {
  background: var(--surface-2);
}

.add-menu-icon {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  flex: none;
  border-radius: 9px;
  color: var(--accent-text);
  background: var(--accent-soft);
}

.add-menu-icon.note {
  color: var(--rose);
  background: var(--rose-soft);
}

.add-menu-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.add-menu-text b {
  font-size: 12px;
  font-weight: 600;
  color: var(--text);
}

.add-menu-text small {
  font-size: 11px;
  color: var(--text-3);
}

.menu-enter-active,
.menu-leave-active {
  transition: opacity 0.18s var(--ease-soft), transform 0.2s var(--ease-out);
}

.menu-enter-from,
.menu-leave-to {
  opacity: 0;
  transform: translateY(-4px) scale(0.98);
}

@media (max-width: 1180px) {
  .period {
    min-width: 92px;
  }

  .period-sub {
    display: none;
  }
}

@media (max-width: 1040px) {
  .brand-text p {
    display: none;
  }

  .add-text {
    display: none;
  }

  .add-group .add-btn {
    width: 40px;
    padding: 0;
  }
}

@media (max-width: 880px) {
  .brand-text {
    display: none;
  }

  .topbar {
    gap: 10px;
    padding: 0 14px;
  }
}
</style>
