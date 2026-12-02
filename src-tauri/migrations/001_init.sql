CREATE TABLE IF NOT EXISTS statuses (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  color TEXT NOT NULL,
  sort_order INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS events (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  title TEXT NOT NULL,
  date TEXT NOT NULL,
  end_date TEXT,
  status_id INTEGER REFERENCES statuses(id) ON DELETE SET NULL,
  color TEXT,
  note TEXT NOT NULL DEFAULT '',
  is_anniversary INTEGER NOT NULL DEFAULT 0,
  repeat_yearly INTEGER NOT NULL DEFAULT 0,
  created_at TEXT NOT NULL DEFAULT (datetime('now')),
  updated_at TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS settings (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL DEFAULT ''
);

CREATE INDEX IF NOT EXISTS idx_events_date ON events(date);
CREATE INDEX IF NOT EXISTS idx_events_anniversary ON events(repeat_yearly);

INSERT INTO statuses (name, color, sort_order) VALUES
  ('待办', '#3b82f6', 0),
  ('进行中', '#f59e0b', 1),
  ('已完成', '#10b981', 2),
  ('重要', '#ef4444', 3),
  ('灵感', '#8b5cf6', 4);
