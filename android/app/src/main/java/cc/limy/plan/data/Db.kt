package cc.limy.plan.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

class Db(context: Context) : SQLiteOpenHelper(context, "plan.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE statuses(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uid TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                color TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                updated_at TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL(
            """CREATE TABLE todos(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uid TEXT NOT NULL UNIQUE,
                date TEXT NOT NULL,
                title TEXT NOT NULL,
                status_id INTEGER,
                done INTEGER NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL DEFAULT 0,
                updated_at TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL("CREATE INDEX idx_todos_date ON todos(date)")
        db.execSQL(
            """CREATE TABLE daily_notes(
                date TEXT PRIMARY KEY,
                content TEXT NOT NULL DEFAULT '',
                updated_at TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0
            )"""
        )
        DEFAULT_STATUSES.forEachIndexed { index, (name, color) ->
            db.insert("statuses", null, ContentValues().apply {
                put("uid", newUid())
                put("name", name)
                put("color", color)
                put("sort_order", index)
                put("updated_at", "")
                put("deleted", 0)
            })
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun loadStatuses(): List<Status> {
        val list = mutableListOf<Status>()
        readableDatabase.rawQuery(
            "SELECT id, uid, name, color, sort_order, updated_at, deleted FROM statuses WHERE deleted = 0 ORDER BY sort_order, id",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                list += Status(
                    c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                    c.getInt(4), c.getString(5), c.getInt(6) != 0,
                )
            }
        }
        return list
    }

    fun loadTodos(): List<Todo> {
        val list = mutableListOf<Todo>()
        readableDatabase.rawQuery(
            "SELECT id, uid, date, title, status_id, done, sort_order, updated_at, deleted FROM todos WHERE deleted = 0 ORDER BY date, done, sort_order, id",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                list += Todo(
                    c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                    if (c.isNull(4)) null else c.getLong(4),
                    c.getInt(5) != 0, c.getInt(6), c.getString(7), c.getInt(8) != 0,
                )
            }
        }
        return list
    }

    fun loadNotes(): Map<String, String> {
        val map = linkedMapOf<String, String>()
        readableDatabase.rawQuery(
            "SELECT date, content FROM daily_notes WHERE deleted = 0 ORDER BY date",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val content = c.getString(1)
                if (content.isNotBlank()) map[c.getString(0)] = content
            }
        }
        return map
    }

    fun addTodo(date: String, title: String, statusId: Long?): Todo {
        val db = writableDatabase
        val sortOrder = db.rawQuery(
            "SELECT COALESCE(MAX(sort_order), 0) + 1 FROM todos WHERE date = ?",
            arrayOf(date),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 1L }.toInt()
        val uid = newUid()
        val now = nowIso()
        val id = db.insertOrThrow("todos", null, ContentValues().apply {
            put("uid", uid)
            put("date", date)
            put("title", title)
            put("status_id", statusId)
            put("done", 0)
            put("sort_order", sortOrder)
            put("updated_at", now)
            put("deleted", 0)
        })
        return Todo(id, uid, date, title, statusId, false, sortOrder, now, false)
    }

    fun setTodoDone(id: Long, done: Boolean) {
        writableDatabase.execSQL(
            "UPDATE todos SET done = ?, updated_at = ? WHERE id = ?",
            arrayOf(if (done) 1 else 0, nowIso(), id),
        )
    }

    fun setTodoStatus(id: Long, statusId: Long?) {
        writableDatabase.execSQL(
            "UPDATE todos SET status_id = ?, updated_at = ? WHERE id = ?",
            arrayOf(statusId, nowIso(), id),
        )
    }

    fun deleteTodo(id: Long) {
        writableDatabase.execSQL(
            "UPDATE todos SET deleted = 1, updated_at = ? WHERE id = ?",
            arrayOf(nowIso(), id),
        )
    }

    fun saveNote(date: String, content: String) {
        val empty = content.isBlank()
        val db = writableDatabase
        val existing = db.rawQuery("SELECT date FROM daily_notes WHERE date = ?", arrayOf(date)).use { it.moveToFirst() }
        val values = ContentValues().apply {
            put("content", content)
            put("updated_at", nowIso())
            put("deleted", if (empty) 1 else 0)
        }
        if (existing) {
            db.update("daily_notes", values, "date = ?", arrayOf(date))
        } else {
            values.put("date", date)
            db.insert("daily_notes", null, values)
        }
    }

    fun saveStatus(id: Long?, name: String, color: String, sortOrder: Int): Long {
        val db = writableDatabase
        val now = nowIso()
        return if (id != null) {
            db.update("statuses", ContentValues().apply {
                put("name", name)
                put("color", color)
                put("sort_order", sortOrder)
                put("updated_at", now)
            }, "id = ?", arrayOf(id.toString()))
            id
        } else {
            db.insertOrThrow("statuses", null, ContentValues().apply {
                put("uid", newUid())
                put("name", name)
                put("color", color)
                put("sort_order", sortOrder)
                put("updated_at", now)
                put("deleted", 0)
            })
        }
    }

    fun deleteStatus(id: Long) {
        val db = writableDatabase
        val now = nowIso()
        db.execSQL("UPDATE todos SET status_id = NULL, updated_at = ? WHERE status_id = ?", arrayOf(now, id))
        db.execSQL("UPDATE statuses SET deleted = 1, updated_at = ? WHERE id = ?", arrayOf(now, id))
    }

    fun exportSnapshot(): Snapshot {
        val db = readableDatabase
        val statuses = mutableListOf<SyncStatus>()
        val idToUid = mutableMapOf<Long, String>()
        db.rawQuery("SELECT id, uid, name, color, sort_order, updated_at, deleted FROM statuses", null).use { c ->
            while (c.moveToNext()) {
                idToUid[c.getLong(0)] = c.getString(1)
                statuses += SyncStatus(c.getString(1), c.getString(2), c.getString(3), c.getInt(4), c.getString(5), c.getInt(6) != 0)
            }
        }
        val todos = mutableListOf<SyncTodo>()
        db.rawQuery("SELECT uid, date, title, status_id, done, sort_order, updated_at, deleted FROM todos", null).use { c ->
            while (c.moveToNext()) {
                todos += SyncTodo(
                    c.getString(0), c.getString(1), c.getString(2),
                    if (c.isNull(3)) null else idToUid[c.getLong(3)],
                    c.getInt(4) != 0, c.getInt(5), c.getString(6), c.getInt(7) != 0,
                )
            }
        }
        val notes = mutableListOf<SyncNote>()
        db.rawQuery("SELECT date, content, updated_at, deleted FROM daily_notes", null).use { c ->
            while (c.moveToNext()) {
                notes += SyncNote(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) != 0)
            }
        }
        return Snapshot(statuses, todos, notes)
    }

    fun applySnapshot(snapshot: Snapshot, replace: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (replace) {
                db.delete("todos", null, null)
                db.delete("daily_notes", null, null)
                db.delete("statuses", null, null)
            }
            val uidToId = mutableMapOf<String, Long>()
            for (status in snapshot.statuses) {
                val existingId = db.rawQuery("SELECT id FROM statuses WHERE uid = ?", arrayOf(status.uid)).use { c ->
                    if (c.moveToFirst()) c.getLong(0) else null
                }
                val values = ContentValues().apply {
                    put("name", status.name)
                    put("color", status.color)
                    put("sort_order", status.sortOrder)
                    put("updated_at", status.updatedAt)
                    put("deleted", if (status.deleted) 1 else 0)
                }
                val id = if (existingId != null) {
                    db.update("statuses", values, "id = ?", arrayOf(existingId.toString()))
                    existingId
                } else {
                    values.put("uid", status.uid)
                    db.insertOrThrow("statuses", null, values)
                }
                uidToId[status.uid] = id
            }
            for (todo in snapshot.todos) {
                val existingId = db.rawQuery("SELECT id FROM todos WHERE uid = ?", arrayOf(todo.uid)).use { c ->
                    if (c.moveToFirst()) c.getLong(0) else null
                }
                val statusId = todo.statusUid?.let { uidToId[it] }
                val values = ContentValues().apply {
                    put("date", todo.date)
                    put("title", todo.title)
                    put("status_id", statusId)
                    put("done", if (todo.done) 1 else 0)
                    put("sort_order", todo.sortOrder)
                    put("updated_at", todo.updatedAt)
                    put("deleted", if (todo.deleted) 1 else 0)
                }
                if (existingId != null) {
                    db.update("todos", values, "id = ?", arrayOf(existingId.toString()))
                } else {
                    values.put("uid", todo.uid)
                    db.insertOrThrow("todos", null, values)
                }
            }
            for (note in snapshot.notes) {
                val values = ContentValues().apply {
                    put("content", note.content)
                    put("updated_at", note.updatedAt)
                    put("deleted", if (note.deleted) 1 else 0)
                }
                val existing = db.rawQuery("SELECT date FROM daily_notes WHERE date = ?", arrayOf(note.date)).use { it.moveToFirst() }
                if (existing) {
                    db.update("daily_notes", values, "date = ?", arrayOf(note.date))
                } else {
                    values.put("date", note.date)
                    db.insert("daily_notes", null, values)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun replaceAllData(statuses: List<Status>, todos: List<Todo>, notes: Map<String, String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = nowIso()
            db.execSQL("UPDATE todos SET deleted = 1, updated_at = ?", arrayOf(now))
            db.execSQL("UPDATE daily_notes SET deleted = 1, updated_at = ?", arrayOf(now))
            db.execSQL("UPDATE statuses SET deleted = 1, updated_at = ?", arrayOf(now))
            val oldToNew = mutableMapOf<Long, Long>()
            for (status in statuses) {
                val id = db.insertOrThrow("statuses", null, ContentValues().apply {
                    put("uid", newUid())
                    put("name", status.name)
                    put("color", status.color)
                    put("sort_order", status.sortOrder)
                    put("updated_at", now)
                    put("deleted", 0)
                })
                oldToNew[status.id] = id
            }
            for (todo in todos) {
                val mapped = todo.statusId?.let { oldToNew[it] }
                db.insertOrThrow("todos", null, ContentValues().apply {
                    put("uid", newUid())
                    put("date", todo.date)
                    put("title", todo.title)
                    put("status_id", mapped)
                    put("done", if (todo.done) 1 else 0)
                    put("sort_order", todo.sortOrder)
                    put("updated_at", now)
                    put("deleted", 0)
                })
            }
            for ((date, content) in notes) {
                if (content.isBlank()) continue
                val values = ContentValues().apply {
                    put("content", content)
                    put("updated_at", now)
                    put("deleted", 0)
                }
                val existing = db.rawQuery("SELECT date FROM daily_notes WHERE date = ?", arrayOf(date)).use { it.moveToFirst() }
                if (existing) {
                    db.update("daily_notes", values, "date = ?", arrayOf(date))
                } else {
                    values.put("date", date)
                    db.insert("daily_notes", null, values)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun counts(): Triple<Int, Int, Int> {
        val db = readableDatabase
        val todos = db.rawQuery("SELECT COUNT(*) FROM todos WHERE deleted = 0", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val notes = db.rawQuery("SELECT COUNT(*) FROM daily_notes WHERE deleted = 0 AND TRIM(content) <> ''", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val statuses = db.rawQuery("SELECT COUNT(*) FROM statuses WHERE deleted = 0", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        return Triple(todos, notes, statuses)
    }

    companion object {
        private val isoMillis = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC)

        fun newUid(): String = UUID.randomUUID().toString().replace("-", "")
        fun nowIso(): String = isoMillis.format(Instant.now())
    }
}
