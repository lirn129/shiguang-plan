# 时光计划

轻盈的个人记事与待办应用。桌面版基于 **Vue 3 + Tauri 2 + SQLite**，并提供原生 **Android 客户端（Kotlin + Jetpack Compose）**，界面简洁，支持深浅色主题与细腻动画。

当前版本：**0.6.0**

源码：https://github.com/lirn129/shiguang-plan

## 功能

- **独立记事**：所见即所得富文本编辑器，顶部工具栏支持加粗、斜体、下划线、删除线、固定字号、标题、文字颜色、背景高亮、对齐、列表、任务列表、引用、代码、链接、表格、图片附件；支持多层分类、标签、置顶、收藏和只读模式，桌面端可切换两栏 / 三栏布局
- **受限 HTML 存储**：正文使用受限 HTML 子集并在保存前白名单清洗；图片附件独立存放，正文仅保存引用；旧 Markdown 记事自动迁移
- **日程待办**：按日期管理的独立待办清单，支持添加、勾选完成、删除，并按状态颜色分类
- **首页**：今日待办、近期待办、最近记事、迷你月历与本月统计
- **年度总览 / 整月视图**：作为待办日期导航，显示待办状态点与统计
- **全局搜索**：搜索待办标题与记事标题、正文、标签，支持 `Ctrl + K`
- **状态与颜色**：可自由增删状态、修改名称与颜色，颜色同步到日历与待办
- **启动密码**：可选开启，启动应用时需输入密码；支持修改/关闭；PBKDF2 加盐哈希存储，不保存明文
- **数据备份**：导出/导入 JSON 备份，包含待办、记事、分类、标签与状态；兼容旧版 v1 备份，导入前确认并覆盖当前数据
- **主题**：支持浅色/深色模式与 6 套颜色主题（紫罗兰、海蓝、森野、日落、樱粉、石墨），选择自动保存
- **周视图**：一周七天并排，查看每天的待办，支持按周翻页
- **本地存储**：数据保存在 SQLite，离线可用，无需账号
- **账号与远程同步**：可选开启；注册/登录自己的同步服务端，多台设备共用一份数据，本地保留缓存并可断网使用

## 技术栈

Vue 3 · TypeScript · Vite · Tauri 2 · tauri-plugin-sql(SQLite) · tauri-plugin-dialog · tauri-plugin-fs · Lucide Icons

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

## Android 客户端

`android/` 目录是原生 Android 客户端，使用 Kotlin + Jetpack Compose 实现，功能与桌面版对齐（记事、待办、周/月/年视图、搜索、主题、启动密码、备份导入导出、账号同步）。

```bash
cd android
./gradlew assembleDebug
```

APK 输出：`android/app/build/outputs/apk/debug/app-debug.apk`。详见 [android/README.md](android/README.md)。

## 数据位置

- Windows：`%APPDATA%\cc.limy.plan\plan.db`
- Android：应用内部 SQLite 数据库 `plan.db`（不依赖外部存储）
- 数据库迁移：`src-tauri/migrations/`

## 远程同步服务端

服务端在 `server/` 目录，Rust + Axum + SQLite 单文件程序，可本机运行，也可部署到 NAS / VPS：

```bash
cd server
cargo run --release      # 默认监听 0.0.0.0:8787
```

详见 [server/README.md](server/README.md)。客户端在「账号与同步」里选择「远程同步」，填写服务器地址并注册账号即可。

## 目录

```
src/
  components/   界面组件（首页、周/月/年视图、单日待办/记事、搜索、登录与同步、主题、数据备份）
  lib/          日期、数据库、密码、备份与主题配置
  store/        全局状态与动作
src-tauri/      Tauri 配置、Rust 入口、SQLite 迁移
server/         同步服务端（账号、数据快照、Dockerfile）
android/        原生 Android 客户端（Kotlin + Jetpack Compose）
```

## 开源协议

本项目采用 [MIT License](LICENSE)。
