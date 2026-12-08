-- 同步所需的稳定标识、更新时间和删除标记
ALTER TABLE statuses ADD COLUMN uid TEXT;
ALTER TABLE statuses ADD COLUMN updated_at TEXT NOT NULL DEFAULT '';
ALTER TABLE statuses ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0;
UPDATE statuses SET uid = lower(hex(randomblob(16))) WHERE uid IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_statuses_uid ON statuses(uid);

ALTER TABLE todos ADD COLUMN uid TEXT;
ALTER TABLE todos ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0;
UPDATE todos SET uid = lower(hex(randomblob(16))) WHERE uid IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS idx_todos_uid ON todos(uid);

ALTER TABLE daily_notes ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0;
