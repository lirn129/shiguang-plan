# 时光计划 · Android

原生 Android 客户端，使用 Kotlin + Jetpack Compose（Material 3）实现，界面与桌面版保持一致的设计语言，数据与桌面版互通。

- 包名：`cc.limy.plan`
- 版本：`0.5.0`
- 最低系统：Android 8.0（API 26）
- 目标系统：Android 15（API 35）

## 功能

- 首页：今日待办、最近记事、迷你月历、近期待办与本月统计
- 周视图：竖排七天日程，支持按周翻页
- 月视图：月历网格、状态色条、点击某天查看待办详情
- 年视图：12 个月缩略日历，点击进入对应月份
- 待办：添加、完成、删除、切换状态与颜色
- 记事：独立入口，不绑定日期；标题 + 正文自动保存，支持多层分类、标签、置顶、收藏
- 搜索：同时搜索待办标题与记事标题、正文、标签，关键词高亮
- 主题：浅色 / 深色 / 跟随系统，6 套颜色主题（默认暖橙）
- 启动密码：4–6 位数字，PBKDF2 加盐哈希保存在本机，不存明文
- 数据备份：导出 / 导入与桌面版相同的 `shiguang-plan` JSON v2 格式，并兼容导入 v1 旧备份
- 账号与同步：注册 / 登录自建同步服务端，多设备共享数据；本地保留缓存，断网可用

## 构建

需要 JDK 17+ 和 Android SDK 35。仓库已包含 Gradle Wrapper：

```bash
cd android
./gradlew assembleDebug
```

APK 输出：

```
app/build/outputs/apk/debug/app-debug.apk
```

安装到已连接的设备：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

也可以直接用 Android Studio 打开 `android/` 目录。

## 同步服务端

默认服务器地址为 `https://sync.limy.cc`，可在「设置 → 账号与同步」中修改为自建服务端。

同步协议与桌面版一致（JWT 登录、快照合并、基于 revision 的乐观锁、按 `updatedAt` 取较新版本）。服务端代码与部署方式见仓库根目录的 [server/README.md](../server/README.md)。

应用允许 HTTP 明文连接，便于连接局域网内的自建服务端；公网使用建议配置 HTTPS。

## 数据存储

- 本地数据：应用内部 SQLite 数据库 `plan.db`
- 启动密码、主题、会话：`SharedPreferences`（文件 `shiguang.xml`）
- 已关闭 Android 系统自动备份，避免把记事和登录令牌同步到第三方云；请使用应用内的「导出备份」

## 目录

```
android/
  app/src/main/java/cc/limy/plan/
    MainActivity.kt
    data/          SQLite、偏好设置、备份、同步 API 与合并逻辑
    ui/            Compose 界面、主题、ViewModel
  app/src/main/res/  图标、主题样式
```

> Gradle Wrapper 默认使用华为云镜像下载 Gradle 发行包，便于国内网络构建；如可直连官方源，可修改 `gradle/wrapper/gradle-wrapper.properties` 中的 `distributionUrl`。
