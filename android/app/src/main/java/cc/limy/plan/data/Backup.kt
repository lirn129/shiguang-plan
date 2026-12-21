package cc.limy.plan.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class BackupData(
    val statuses: List<Status>,
    val todos: List<Todo>,
    val noteCategories: List<NoteCategory>,
    val notes: List<Note>,
)

object Backup {
    fun export(
        statuses: List<Status>,
        todos: List<Todo>,
        noteCategories: List<NoteCategory>,
        notes: List<Note>,
    ): String {
        val statusArray = JSONArray()
        statuses.forEach { status ->
            statusArray.put(JSONObject().apply {
                put("id", status.id)
                put("name", status.name)
                put("color", status.color)
                put("sortOrder", status.sortOrder)
            })
        }
        val todoArray = JSONArray()
        todos.forEach { todo ->
            todoArray.put(JSONObject().apply {
                put("id", todo.id)
                put("date", todo.date)
                put("title", todo.title)
                put("statusId", todo.statusId ?: JSONObject.NULL)
                put("done", todo.done)
                put("sortOrder", todo.sortOrder)
            })
        }
        val categoryArray = JSONArray()
        noteCategories.forEach { category ->
            categoryArray.put(JSONObject().apply {
                put("id", category.id)
                put("name", category.name)
                put("parentId", category.parentId ?: JSONObject.NULL)
                put("sortOrder", category.sortOrder)
            })
        }
        val noteArray = JSONArray()
        notes.forEach { note ->
            noteArray.put(JSONObject().apply {
                put("id", note.id)
                put("title", note.title)
                put("content", note.content)
                put("categoryId", note.categoryId ?: JSONObject.NULL)
                put("tags", JSONArray(note.tags))
                put("pinned", note.pinned)
                put("favorite", note.favorite)
                put("createdAt", note.createdAt)
                put("updatedAt", note.updatedAt)
            })
        }

        return JSONObject().apply {
            put("format", "shiguang-plan")
            put("version", 2)
            put("app", "时光计划")
            put("exportedAt", Instant.now().toString())
            put("statuses", statusArray)
            put("todos", todoArray)
            put("noteCategories", categoryArray)
            put("notes", noteArray)
        }.toString(2)
    }

    fun parse(text: String): BackupData {
        val root = try {
            JSONObject(text)
        } catch (error: Exception) {
            throw IllegalArgumentException("不是有效的 JSON 文件")
        }
        if (root.optString("format") != "shiguang-plan") {
            throw IllegalArgumentException("不是「时光计划」的备份文件，或版本不兼容")
        }
        val version = root.optInt("version", 0)
        if (version != 1 && version != 2 && version != 3) {
            throw IllegalArgumentException("不是「时光计划」的备份文件，或版本不兼容")
        }
        val statusArray = root.optJSONArray("statuses") ?: throw IllegalArgumentException("备份缺少状态数据")
        val todoArray = root.optJSONArray("todos") ?: throw IllegalArgumentException("备份缺少待办数据")

        val statuses = mutableListOf<Status>()
        val ids = mutableSetOf<Long>()
        for (i in 0 until statusArray.length()) {
            val item = statusArray.optJSONObject(i) ?: continue
            val id = item.optLong("id", -1)
            val name = item.optString("name").trim()
            val color = item.optString("color")
            if (id <= 0 || !ids.add(id)) throw IllegalArgumentException("状态 ID 无效或重复")
            if (name.isBlank() || color.isBlank()) throw IllegalArgumentException("状态名称或颜色无效")
            statuses += Status(id, "", name, color, item.optInt("sortOrder"), "", false)
        }

        val todos = mutableListOf<Todo>()
        for (i in 0 until todoArray.length()) {
            val item = todoArray.optJSONObject(i) ?: continue
            val date = item.optString("date")
            if (!isDateKey(date)) throw IllegalArgumentException("待办日期无效：$date")
            val title = item.optString("title").trim()
            if (title.isBlank()) throw IllegalArgumentException("待办标题不能为空")
            todos += Todo(
                id = item.optLong("id", (i + 1).toLong()),
                uid = "",
                date = date,
                title = title,
                statusId = if (item.isNull("statusId")) null else item.optLong("statusId"),
                done = item.optBoolean("done"),
                sortOrder = item.optInt("sortOrder"),
                updatedAt = "",
                deleted = false,
            )
        }

        val fallbackStamp = root.optString("exportedAt").ifBlank { Instant.now().toString() }
        if (version == 2 || version == 3) {
            val categoryArray = root.optJSONArray("noteCategories")
                ?: throw IllegalArgumentException("备份缺少记事分类数据")
            val noteArray = root.optJSONArray("notes")
                ?: throw IllegalArgumentException("备份缺少记事数据")

            val rawCategories = mutableListOf<Pair<NoteCategory, Long?>>()
            val categoryIds = mutableSetOf<Long>()
            for (i in 0 until categoryArray.length()) {
                val item = categoryArray.optJSONObject(i) ?: continue
                val id = item.optLong("id", -1)
                val name = item.optString("name").trim()
                if (id <= 0 || !categoryIds.add(id)) throw IllegalArgumentException("记事分类 ID 无效或重复")
                if (name.isBlank()) throw IllegalArgumentException("记事分类名称无效")
                val rawParent = if (item.isNull("parentId")) null else item.optLong("parentId")
                rawCategories += NoteCategory(id, "", name, null, item.optInt("sortOrder"), "", false) to rawParent
            }
            val rawParentById = rawCategories.associate { it.first.id to it.second }
            fun sanitizedParent(id: Long): Long? {
                val direct = rawParentById[id]?.takeIf { categoryIds.contains(it) && it != id } ?: return null
                var current: Long? = direct
                val seen = mutableSetOf(id)
                while (current != null) {
                    if (!seen.add(current)) return null
                    current = rawParentById[current]?.takeIf { categoryIds.contains(it) }
                }
                return direct
            }
            val fixedCategories = rawCategories.map { (category, _) ->
                category.copy(parentId = sanitizedParent(category.id))
            }

            val notes = mutableListOf<Note>()
            val noteIds = mutableSetOf<Long>()
            for (i in 0 until noteArray.length()) {
                val item = noteArray.optJSONObject(i) ?: continue
                val id = item.optLong("id", -1)
                if (id <= 0 || !noteIds.add(id)) throw IllegalArgumentException("记事 ID 无效或重复")
                val title = item.optString("title")
                val content = item.optString("content")
                if (title.isBlank() && content.isBlank()) continue
                val rawCategory = if (item.isNull("categoryId")) null else item.optLong("categoryId")
                val categoryId = rawCategory?.takeIf { categoryIds.contains(it) }
                val tags = mutableListOf<String>()
                item.optJSONArray("tags")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val tag = arr.optString(j).trim().take(24)
                        if (tag.isNotEmpty() && !tags.contains(tag)) tags += tag
                    }
                }
                val updatedAt = item.optString("updatedAt").ifBlank { fallbackStamp }
                val createdAt = item.optString("createdAt").ifBlank { updatedAt }
                notes += Note(
                    id = id,
                    uid = "",
                    title = title,
                    content = content,
                    categoryId = categoryId,
                    tags = tags,
                    pinned = item.optBoolean("pinned"),
                    favorite = item.optBoolean("favorite"),
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    deleted = false,
                )
            }
            return BackupData(statuses, todos, fixedCategories, notes)
        }

        // version 1：旧版按日期记事，转换为独立记事
        val noteObject = root.optJSONObject("notes") ?: throw IllegalArgumentException("备份缺少记事数据")
        val notes = mutableListOf<Note>()
        var nextId = 0L
        noteObject.keys().forEach { date ->
            if (!isDateKey(date)) return@forEach
            val content = noteObject.optString(date)
            if (content.isBlank()) return@forEach
            nextId += 1
            notes += Note(
                id = nextId,
                uid = "",
                title = date,
                content = content,
                categoryId = null,
                tags = emptyList(),
                pinned = false,
                favorite = false,
                createdAt = fallbackStamp,
                updatedAt = fallbackStamp,
                deleted = false,
            )
        }
        return BackupData(statuses, todos, emptyList(), notes)
    }
}
