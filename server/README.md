# 时光计划同步服务端

给「时光计划」桌面应用用的轻量同步服务：账号注册 / 登录，按用户保存一份数据快照，客户端负责本地缓存与合并。

- Rust + Axum + SQLite，单文件可执行
- 支持两种用法：**内置**（直接跑在自己电脑上）和**外置**（部署到 NAS / VPS）
- 密码用 Argon2 加盐哈希存储，登录后发放 30 天有效的 JWT
- 数据按用户隔离，每个用户一份 `{ statuses, todos, noteCategories, notes, attachments }` 快照，带版本号做冲突检测
- 支持记事图片附件独立上传 / 下载（按用户隔离，存储在 SQLite BLOB 中）

## 快速开始

### 方式一：直接运行编译好的二进制

```bash
./shiguang-server
# 默认监听 0.0.0.0:8787，数据库文件 shiguang.db
```

### 方式二：从源码运行

```bash
cd server
cargo run --release
```

### 方式三：Docker

```bash
docker build -t shiguang-server .
docker run -d --name shiguang-server \
  -p 8787:8787 \
  -v /srv/shiguang:/data \
  --restart unless-stopped \
  shiguang-server
```

### 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `SHIGUANG_BIND` | `0.0.0.0:8787` | 监听地址 |
| `SHIGUANG_DB` | `shiguang.db` | SQLite 文件路径 |
| `SHIGUANG_SECRET` | 自动生成 | JWT 签名密钥；不设置时生成到 `secret.key` |
| `SHIGUANG_SECRET_FILE` | 与数据库同目录的 `secret.key` | 密钥文件路径 |
| `SHIGUANG_ALLOW_REGISTER` | `1` | 设为 `0` 关闭开放注册，仅保留登录 |

> `secret.key` 和数据库都需要备份，丢失密钥会导致所有人需要重新登录。

## 在客户端里连接

1. 打开「时光计划」→ 右上角云朵图标「账号与同步」
2. 选择「远程同步」
3. 服务器地址：
   - 本机运行：`http://127.0.0.1:8787`
   - 局域网 / 服务器：`http://<服务器地址>:8787`
4. 注册一个账号（或登录已有账号），首次会同步本地数据

客户端会保留本地 SQLite 缓存，断网时继续可用；联网后按条目 `updatedAt` 做「最后写入优先」的合并，删除操作用墓碑记录，避免另一台设备把数据又同步回来。

## API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/health` | 健康检查 |
| POST | `/api/register` | `{ username, password }` → `{ token, username }` |
| POST | `/api/login` | `{ username, password }` → `{ token, username }` |
| GET | `/api/me` | 当前账号 |
| GET | `/api/data` | `{ revision, data }` |
| PUT | `/api/data` | `{ base_revision, data }` → `{ revision }`；版本不一致返回 409 |
| PUT | `/api/attachments/{uid}` | 上传图片附件（原始二进制请求体，最大 12 MB） |
| GET | `/api/attachments/{uid}` | 下载图片附件（返回图片 Content-Type 与二进制内容） |
| DELETE | `/api/attachments/{uid}` | 删除图片附件 |

`data` 结构（v0.3.0）：

```json
{
  "statuses": [{ "uid": "...", "name": "待办", "color": "#3b82f6", "sortOrder": 0, "updatedAt": "...", "deleted": false }],
  "todos": [{ "uid": "...", "date": "2026-12-08", "title": "买菜", "statusUid": "...", "done": false, "sortOrder": 1, "updatedAt": "...", "deleted": false }],
  "noteCategories": [{ "uid": "...", "name": "工作", "parentUid": null, "sortOrder": 0, "updatedAt": "...", "deleted": false }],
  "notes": [{ "uid": "...", "categoryUid": null, "title": "标题", "content": "<p>受限 HTML</p>", "contentFormat": "html", "tags": [], "pinned": false, "favorite": false, "createdAt": "...", "updatedAt": "...", "deleted": false }],
  "attachments": [{ "uid": "abc123.webp", "mime": "image/webp", "size": 12345, "createdAt": "...", "updatedAt": "...", "deleted": false }]
}
```

附件接口要求与数据接口相同的 `Authorization: Bearer <token>`；不同用户的附件互相隔离。附件只允许 `png / jpg / jpeg / gif / webp / bmp`，ID 形如 `<字母数字_-不超过80位>.<扩展名>`，单文件上限 12 MB。

## 安全限制

- 登录按用户名限流：5 分钟内最多 10 次，超出返回 429
- 注册按用户名限流：10 分钟内最多 5 次
- 设置 `SHIGUANG_ALLOW_REGISTER=0` 可关闭开放注册
- 数据接口请求体上限 8 MB；附件上传上限 12 MB

## 部署建议

- 公网访问请放在 HTTPS 反向代理（Nginx / Caddy / Cloudflare Tunnel）后面，不要直接暴露明文 HTTP
- 建议用 systemd 或 Docker 的 `restart` 策略常驻
- 定期备份 `shiguang.db` 与 `secret.key`
- 服务端已内置登录/注册限流，公网部署仍建议在反向代理层增加访问日志与额外限流

## systemd 示例

```ini
[Unit]
Description=Shiguang Sync Server
After=network.target

[Service]
WorkingDirectory=/srv/shiguang
ExecStart=/usr/local/bin/shiguang-server
Environment=SHIGUANG_DB=/srv/shiguang/shiguang.db
Restart=on-failure
User=shiguang

[Install]
WantedBy=multi-user.target
```
