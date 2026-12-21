-- 记事图片附件元数据（文件本体保存在应用数据目录 attachments/ 下）
CREATE TABLE IF NOT EXISTS attachments (
  uid TEXT PRIMARY KEY,
  mime TEXT NOT NULL DEFAULT '',
  size INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL DEFAULT '',
  updated_at TEXT NOT NULL DEFAULT '',
  deleted INTEGER NOT NULL DEFAULT 0
);
