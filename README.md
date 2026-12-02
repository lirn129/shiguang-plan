# 时光计划

轻盈的个人日程与纪念日管理应用，基于 **Vue 3 + Tauri 2 + SQLite**，界面简洁，支持深浅色主题与细腻动画。

## 功能

- **年度总览 / 整月视图**：两种视图均铺满整个窗口，随窗口尺寸自适应缩放
- **日程管理**：新增、编辑、删除；支持跨天、备注、状态与自定义颜色
- **每日记事**：每一天都可以当记事本，自由书写并自动保存；日历上有记事标记
- **状态与颜色**：可自由增删状态、修改名称与颜色，颜色同步到日历
- **纪念日**：一键标记，支持每年重复，日历中以爱心与玫红色呈现
- **主题**：跟随系统，可手动切换深浅色并持久化
- **动画**：视图切换、月份卡片、日程抽屉、弹窗与提示均有过渡动画
- **本地存储**：数据保存在 SQLite，离线可用，无需账号

## 技术栈

Vue 3 · TypeScript · Vite · Tauri 2 · tauri-plugin-sql(SQLite) · Lucide Icons

## 开发

前置依赖：Node.js、Rust，以及 Windows 上的 MSVC C++ 生成工具（Visual Studio Build Tools）。

```bash
npm install
npm run tauri dev
```

仅预览前端（自动使用 localStorage 作为数据回退）：

```bash
npm run dev
```

## 构建

```bash
npm run tauri build
```

## 数据位置

- Windows：`%APPDATA%\cc.limy.plan\plan.db`
- 数据库迁移：`src-tauri/migrations/`

## 目录

```
src/
  components/   界面组件（年视图、月视图、日程面板、编辑器、状态管理）
  lib/          日期、日程展开、数据库访问
  store/        全局状态与动作
src-tauri/      Tauri 配置、Rust 入口、SQLite 迁移
```
