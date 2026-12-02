<script setup lang="ts">
import { computed } from 'vue'
import {
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  Moon,
  Plus,
  Settings2,
  Sun,
} from '@lucide/vue'
import { todayKey } from '../lib/date'
import {
  goHome,
  goToday,
  navigate,
  newEventForDate,
  openStatusManager,
  setView,
  state,
  toggleTheme,
} from '../store/plan'

const isHome = computed(() => state.view === 'home')
const isMonth = computed(() => state.view === 'month')
const viewIndex = computed(() => ['home', 'year', 'month'].indexOf(state.view))
const periodMain = computed(() => (isMonth.value ? state.month : state.year))
const periodUnit = computed(() => (isMonth.value ? '月' : '年'))
const periodSub = computed(() =>
  isMonth.value ? `${state.year} 年 · 月度视图` : `${state.year} · 年度总览`,
)
</script>

<template>
  <header class="topbar">
    <button class="brand" title="返回首页" @click="goHome">
      <div class="brand-mark">
        <CalendarDays :size="20" :stroke-width="1.9" />
      </div>
      <div class="brand-text">
        <h1>时光计划</h1>
        <p>PLAN · 日程与纪念日</p>
      </div>
    </button>

    <div v-if="!isHome" class="nav">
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
          :class="{ active: state.view === 'year' }"
          role="tab"
          :aria-selected="state.view === 'year'"
          @click="setView('year')"
        >
          年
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
      </div>

      <button
        class="icon-btn theme-btn"
        :title="state.theme === 'dark' ? '切换到浅色' : '切换到深色'"
        @click="toggleTheme"
      >
        <Transition name="icon-swap" mode="out-in">
          <Moon v-if="state.theme === 'light'" key="moon" :size="18" :stroke-width="1.9" />
          <Sun v-else key="sun" :size="18" :stroke-width="1.9" />
        </Transition>
      </button>

      <button class="icon-btn" title="状态与颜色" @click="openStatusManager">
        <Settings2 :size="18" :stroke-width="1.9" />
      </button>

      <button class="primary-btn add-btn" @click="newEventForDate(todayKey())">
        <Plus :size="17" :stroke-width="2.4" />
        <span class="add-text">新建日程</span>
      </button>
    </div>
  </header>
</template>

<style scoped>
.topbar {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr);
  align-items: center;
  gap: 18px;
  height: var(--header-h);
  padding: 0 24px;
  border-bottom: 1px solid var(--border);
  background: color-mix(in srgb, var(--bg) 55%, transparent);
  backdrop-filter: blur(18px) saturate(1.3);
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

.brand-text h1 {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 0.02em;
  white-space: nowrap;
}

.brand-text p {
  margin: 0;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.16em;
  color: var(--text-3);
  white-space: nowrap;
}

.nav {
  grid-column: 2;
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
  font-size: 10px;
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
  display: flex;
  width: 150px;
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
  width: 48px;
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
  border-radius: 9px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-3);
  transition: color 0.2s var(--ease-soft);
}

.seg-item.active {
  color: var(--text);
}

.theme-btn :deep(svg) {
  transition: transform 0.4s var(--ease-out);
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

.add-text {
  white-space: nowrap;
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

  .add-btn {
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
