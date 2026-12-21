package cc.limy.plan.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

class Db(context: Context) : SQLiteOpenHelper(context, "plan.db", null, 3) {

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
        createNoteTables(db)
        createAttachmentsTable(db)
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

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) {
            createAttachmentsTable(db)
        }
        if (oldVersion < 2) {
            createNoteTables(db)
            val now = nowIso()
            db.execSQL(
                """INSERT OR IGNORE INTO notes (uid, category_id, title, content, tags, pinned, favorite, created_at, updated_at, deleted)
                   SELECT 'legacy-' || date, NULL, date, content, '[]', 0, 0,
                     CASE WHEN updated_at IS NULL OR updated_at = '' THEN ? ELSE updated_at END,
                     CASE WHEN updated_at IS NULL OR updated_at = '' THEN ? ELSE updated_at END,
                     CASE WHEN deleted = 1 THEN 1 ELSE 0 END
                   FROM daily_notes
                   WHERE TRIM(content) <> '' OR deleted = 1""",
                arrayOf(now, now),
            )
        }
    }

    private fun createAttachmentsTable(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS attachments(
                uid TEXT PRIMARY KEY,
                mime TEXT NOT NULL DEFAULT '',
                size INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL DEFAULT '',
                updated_at TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0
            )"""
        )
    }

    private fun createNoteTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS note_categories(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uid TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                parent_id INTEGER,
                sort_order INTEGER NOT NULL DEFAULT 0,
                updated_at TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_note_categories_parent ON note_categories(parent_id)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS notes(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uid TEXT NOT NULL UNIQUE,
                category_id INTEGER,
                title TEXT NOT NULL DEFAULT '',
                content TEXT NOT NULL DEFAULT '',
                tags TEXT NOT NULL DEFAULT '[]',
                pinned INTEGER NOT NULL DEFAULT 0,
                favorite INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL DEFAULT '',
                updated_at TEXT NOT NULL DEFAULT '',
                deleted INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_notes_category ON notes(category_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_notes_updated ON notes(updated_at)")
    }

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

    fun loadNoteCategories(): List<NoteCategory> {
        val list = mutableListOf<NoteCategory>()
        readableDatabase.rawQuery(
            "SELECT id, uid, name, parent_id, sort_order, updated_at, deleted FROM note_categories WHERE deleted = 0 ORDER BY sort_order, id",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                list += NoteCategory(
                    c.getLong(0), c.getString(1), c.getString(2),
                    if (c.isNull(3)) null else c.getLong(3),
                    c.getInt(4), c.getString(5), c.getInt(6) != 0,
                )
            }
        }
        return list
    }

    fun loadNotes(): List<Note> {
        val list = mutableListOf<Note>()
        readableDatabase.rawQuery(
            "SELECT id, uid, title, content, category_id, tags, pinned, favorite, created_at, updated_at, deleted FROM notes WHERE deleted = 0 ORDER BY updated_at DESC, id DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                list += Note(
                    id = c.getLong(0),
                    uid = c.getString(1),
                    title = c.getString(2),
                    content = c.getString(3),
                    categoryId = if (c.isNull(4)) null else c.getLong(4),
                    tags = parseTags(c.getString(5)),
                    pinned = c.getInt(6) != 0,
                    favorite = c.getInt(7) != 0,
                    createdAt = c.getString(8),
                    updatedAt = c.getString(9),
                    deleted = c.getInt(10) != 0,
                )
            }
        }
        return list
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

    fun addNote(input: NoteInput): Note {
        val db = writableDatabase
        val uid = newUid()
        val now = nowIso()
        val id = db.insertOrThrow("notes", null, ContentValues().apply {
            put("uid", uid)
            put("category_id", input.categoryId)
            put("title", input.title)
            put("content", input.content)
            put("tags", tagsToJson(input.tags))
            put("pinned", if (input.pinned) 1 else 0)
            put("favorite", if (input.favorite) 1 else 0)
            put("created_at", now)
            put("updated_at", now)
            put("deleted", 0)
        })
        return Note(
            id = id,
            uid = uid,
            title = input.title,
            content = input.content,
            categoryId = input.categoryId,
            tags = input.tags,
            pinned = input.pinned,
            favorite = input.favorite,
            createdAt = now,
            updatedAt = now,
            deleted = false,
        )
    }

    fun saveNote(note: Note, updatedAt: String = nowIso()) {
        writableDatabase.update(
            "notes",
            ContentValues().apply {
                put("title", note.title)
                put("content", note.content)
                put("category_id", note.categoryId)
                put("tags", tagsToJson(note.tags))
                put("pinned", if (note.pinned) 1 else 0)
                put("favorite", if (note.favorite) 1 else 0)
                put("updated_at", updatedAt)
            },
            "id = ?",
            arrayOf(note.id.toString()),
        )
    }

    fun deleteNote(id: Long) {
        writableDatabase.execSQL(
            "UPDATE notes SET deleted = 1, updated_at = ? WHERE id = ?",
            arrayOf(nowIso(), id),
        )
    }

    fun addNoteCategory(name: String, parentId: Long?, sortOrder: Int): NoteCategory {
        val db = writableDatabase
        val uid = newUid()
        val now = nowIso()
        val id = db.insertOrThrow("note_categories", null, ContentValues().apply {
            put("uid", uid)
            put("name", name)
            put("parent_id", parentId)
            put("sort_order", sortOrder)
            put("updated_at", now)
            put("deleted", 0)
        })
        return NoteCategory(id, uid, name, parentId, sortOrder, now, false)
    }

    fun saveNoteCategory(category: NoteCategory) {
        writableDatabase.update(
            "note_categories",
            ContentValues().apply {
                put("name", category.name)
                put("parent_id", category.parentId)
                put("sort_order", category.sortOrder)
                put("updated_at", nowIso())
            },
            "id = ?",
            arrayOf(category.id.toString()),
        )
    }

    fun deleteNoteCategories(ids: List<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = nowIso()
            for (id in ids) {
                db.execSQL(
                    "UPDATE notes SET category_id = NULL, updated_at = ? WHERE category_id = ?",
                    arrayOf(now, id),
                )
                db.execSQL(
                    "UPDATE note_categories SET deleted = 1, updated_at = ? WHERE id = ?",
                    arrayOf(now, id),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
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

    fun loadAttachments(): List<SyncAttachment> {
        val list = mutableListOf<SyncAttachment>()
        readableDatabase.rawQuery(
            "SELECT uid, mime, size, created_at, updated_at, deleted FROM attachments WHERE deleted = 0 ORDER BY updated_at DESC, uid",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                list += SyncAttachment(
                    uid = c.getString(0), mime = c.getString(1), size = c.getLong(2),
                    createdAt = c.getString(3), updatedAt = c.getString(4), deleted = c.getInt(5) != 0,
                )
            }
        }
        return list
    }

    fun saveAttachment(attachment: SyncAttachment) {
        writableDatabase.execSQL(
            """INSERT INTO attachments (uid, mime, size, created_at, updated_at, deleted)
               VALUES (?, ?, ?, ?, ?, ?)
               ON CONFLICT(uid) DO UPDATE SET mime = excluded.mime, size = excluded.size,
                 created_at = excluded.created_at, updated_at = excluded.updated_at,
                 deleted = excluded.deleted""",
            arrayOf(
                attachment.uid, attachment.mime, attachment.size,
                attachment.createdAt, attachment.updatedAt,
                if (attachment.deleted) 1 else 0,
            ),
        )
    }

    fun exportSnapshot(): Snapshot {
        val db = readableDatabase
        val statuses = mutableListOf<SyncStatus>()
        val statusIdToUid = mutableMapOf<Long, String>()
        db.rawQuery("SELECT id, uid, name, color, sort_order, updated_at, deleted FROM statuses", null).use { c ->
            while (c.moveToNext()) {
                statusIdToUid[c.getLong(0)] = c.getString(1)
                statuses += SyncStatus(c.getString(1), c.getString(2), c.getString(3), c.getInt(4), c.getString(5), c.getInt(6) != 0)
            }
        }
        val todos = mutableListOf<SyncTodo>()
        db.rawQuery("SELECT uid, date, title, status_id, done, sort_order, updated_at, deleted FROM todos", null).use { c ->
            while (c.moveToNext()) {
                todos += SyncTodo(
                    c.getString(0), c.getString(1), c.getString(2),
                    if (c.isNull(3)) null else statusIdToUid[c.getLong(3)],
                    c.getInt(4) != 0, c.getInt(5), c.getString(6), c.getInt(7) != 0,
                )
            }
        }
        val noteCategories = mutableListOf<SyncNoteCategory>()
        val categoryIdToUid = mutableMapOf<Long, String>()
        db.rawQuery("SELECT id, uid, name, parent_id, sort_order, updated_at, deleted FROM note_categories", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val uid = c.getString(1)
                categoryIdToUid[id] = uid
                noteCategories += SyncNoteCategory(
                    uid = uid,
                    name = c.getString(2),
                    parentUid = null,
                    sortOrder = c.getInt(4),
                    updatedAt = c.getString(5),
                    deleted = c.getInt(6) != 0,
                )
            }
        }
        val parentByUid = mutableMapOf<String, Long?>()
        db.rawQuery("SELECT uid, parent_id FROM note_categories", null).use { c ->
            while (c.moveToNext()) {
                parentByUid[c.getString(0)] = if (c.isNull(1)) null else c.getLong(1)
            }
        }
        val categoriesWithParents = noteCategories.map { category ->
            val parentId = parentByUid[category.uid]
            category.copy(parentUid = parentId?.let { categoryIdToUid[it] })
        }
        val notes = mutableListOf<SyncNote>()
        db.rawQuery(
            "SELECT uid, category_id, title, content, tags, pinned, favorite, created_at, updated_at, deleted FROM notes",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                notes += SyncNote(
                    uid = c.getString(0),
                    categoryUid = if (c.isNull(1)) null else categoryIdToUid[c.getLong(1)],
                    title = c.getString(2),
                    content = c.getString(3),
                    tags = parseTags(c.getString(4)),
                    pinned = c.getInt(5) != 0,
                    favorite = c.getInt(6) != 0,
                    createdAt = c.getString(7),
                    updatedAt = c.getString(8),
                    deleted = c.getInt(9) != 0,
                )
            }
        }
        val attachments = mutableListOf<SyncAttachment>()
        db.rawQuery("SELECT uid, mime, size, created_at, updated_at, deleted FROM attachments", null).use { c ->
            while (c.moveToNext()) {
                attachments += SyncAttachment(
                    uid = c.getString(0), mime = c.getString(1), size = c.getLong(2),
                    createdAt = c.getString(3), updatedAt = c.getString(4), deleted = c.getInt(5) != 0,
                )
            }
        }
        return Snapshot(statuses, todos, categoriesWithParents, notes, attachments)
    }

    fun applySnapshot(snapshot: Snapshot, replace: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (replace) {
                db.delete("notes", null, null)
                db.delete("note_categories", null, null)
                db.delete("todos", null, null)
                db.delete("statuses", null, null)
                db.delete("attachments", null, null)
            }
            val statusUidToId = mutableMapOf<String, Long>()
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
                statusUidToId[status.uid] = id
            }
            for (todo in snapshot.todos) {
                val existingId = db.rawQuery("SELECT id FROM todos WHERE uid = ?", arrayOf(todo.uid)).use { c ->
                    if (c.moveToFirst()) c.getLong(0) else null
                }
                val statusId = todo.statusUid?.let { statusUidToId[it] }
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

            for (category in snapshot.noteCategories) {
                val existingId = db.rawQuery("SELECT id FROM note_categories WHERE uid = ?", arrayOf(category.uid)).use { c ->
                    if (c.moveToFirst()) c.getLong(0) else null
                }
                val values = ContentValues().apply {
                    put("name", category.name)
                    put("sort_order", category.sortOrder)
                    put("updated_at", category.updatedAt)
                    put("deleted", if (category.deleted) 1 else 0)
                }
                if (existingId != null) {
                    db.update("note_categories", values, "id = ?", arrayOf(existingId.toString()))
                } else {
                    values.put("uid", category.uid)
                    values.putNull("parent_id")
                    db.insertOrThrow("note_categories", null, values)
                }
            }
            val categoryUidToId = mutableMapOf<String, Long>()
            db.rawQuery("SELECT id, uid FROM note_categories", null).use { c ->
                while (c.moveToNext()) categoryUidToId[c.getString(1)] = c.getLong(0)
            }
            for (category in snapshot.noteCategories) {
                val parentId = category.parentUid?.let { categoryUidToId[it] }
                db.execSQL(
                    "UPDATE note_categories SET parent_id = ? WHERE uid = ?",
                    arrayOf(parentId, category.uid),
                )
            }

            for (note in snapshot.notes) {
                val existingId = db.rawQuery("SELECT id FROM notes WHERE uid = ?", arrayOf(note.uid)).use { c ->
                    if (c.moveToFirst()) c.getLong(0) else null
                }
                val categoryId = note.categoryUid?.let { categoryUidToId[it] }
                val values = ContentValues().apply {
                    put("category_id", categoryId)
                    put("title", note.title)
                    put("content", note.content)
                    put("tags", tagsToJson(note.tags))
                    put("pinned", if (note.pinned) 1 else 0)
                    put("favorite", if (note.favorite) 1 else 0)
                    put("created_at", note.createdAt.ifBlank { note.updatedAt })
                    put("updated_at", note.updatedAt)
                    put("deleted", if (note.deleted) 1 else 0)
                }
                if (existingId != null) {
                    db.update("notes", values, "id = ?", arrayOf(existingId.toString()))
                } else {
                    values.put("uid", note.uid)
                    db.insertOrThrow("notes", null, values)
                }
            }
            for (attachment in snapshot.attachments) {
                db.execSQL(
                    """INSERT INTO attachments (uid, mime, size, created_at, updated_at, deleted)
                       VALUES (?, ?, ?, ?, ?, ?)
                       ON CONFLICT(uid) DO UPDATE SET mime = excluded.mime, size = excluded.size,
                         created_at = excluded.created_at, updated_at = excluded.updated_at,
                         deleted = excluded.deleted""",
                    arrayOf(
                        attachment.uid, attachment.mime, attachment.size,
                        attachment.createdAt, attachment.updatedAt,
                        if (attachment.deleted) 1 else 0,
                    ),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun replaceAllData(
        statuses: List<Status>,
        todos: List<Todo>,
        noteCategories: List<NoteCategory>,
        notes: List<Note>,
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = nowIso()
            db.execSQL("UPDATE todos SET deleted = 1, updated_at = ?", arrayOf(now))
            db.execSQL("UPDATE notes SET deleted = 1, updated_at = ?", arrayOf(now))
            db.execSQL("UPDATE note_categories SET deleted = 1, updated_at = ?", arrayOf(now))
            db.execSQL("UPDATE statuses SET deleted = 1, updated_at = ?", arrayOf(now))
            val statusMap = mutableMapOf<Long, Long>()
            for (status in statuses) {
                val id = db.insertOrThrow("statuses", null, ContentValues().apply {
                    put("uid", newUid())
                    put("name", status.name)
                    put("color", status.color)
                    put("sort_order", status.sortOrder)
                    put("updated_at", now)
                    put("deleted", 0)
                })
                statusMap[status.id] = id
            }
            for (todo in todos) {
                val mapped = todo.statusId?.let { statusMap[it] }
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
            val categoryMap = mutableMapOf<Long, Long>()
            for (category in noteCategories) {
                val id = db.insertOrThrow("note_categories", null, ContentValues().apply {
                    put("uid", newUid())
                    put("name", category.name)
                    putNull("parent_id")
                    put("sort_order", category.sortOrder)
                    put("updated_at", now)
                    put("deleted", 0)
                })
                categoryMap[category.id] = id
            }
            for (category in noteCategories) {
                val localId = categoryMap[category.id] ?: continue
                val parentId = category.parentId?.let { categoryMap[it] }
                db.execSQL(
                    "UPDATE note_categories SET parent_id = ? WHERE id = ?",
                    arrayOf(parentId, localId),
                )
            }
            for (note in notes) {
                val mappedCategory = note.categoryId?.let { categoryMap[it] }
                db.insertOrThrow("notes", null, ContentValues().apply {
                    put("uid", newUid())
                    put("category_id", mappedCategory)
                    put("title", note.title)
                    put("content", note.content)
                    put("tags", tagsToJson(note.tags))
                    put("pinned", if (note.pinned) 1 else 0)
                    put("favorite", if (note.favorite) 1 else 0)
                    put("created_at", note.createdAt.ifBlank { now })
                    put("updated_at", now)
                    put("deleted", 0)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun counts(): Triple<Int, Int, Int> {
        val db = readableDatabase
        val todos = db.rawQuery("SELECT COUNT(*) FROM todos WHERE deleted = 0", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val notes = db.rawQuery("SELECT COUNT(*) FROM notes WHERE deleted = 0", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val statuses = db.rawQuery("SELECT COUNT(*) FROM statuses WHERE deleted = 0", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        return Triple(todos, notes, statuses)
    }

    private fun parseTags(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val tags = mutableListOf<String>()
            for (i in 0 until array.length()) {
                val tag = array.optString(i).trim()
                if (tag.isNotEmpty() && !tags.contains(tag)) tags += tag
            }
            tags
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun tagsToJson(tags: List<String>): String = JSONArray(tags).toString()

    companion object {
        private val isoMillis = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC)

        fun newUid(): String = UUID.randomUUID().toString().replace("-", "")
        fun nowIso(): String = isoMillis.format(Instant.now())
    }
}
