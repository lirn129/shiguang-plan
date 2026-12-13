package cc.limy.plan.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

data class BackupData(
    val statuses: List<Status>,
    val todos: List<Todo>,
    val notes: Map<String, String>,
)

object Backup {
    fun export(statuses: List<Status>, todos: List<Todo>, notes: Map<String, String>): String {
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
        val noteObject = JSONObject()
        notes.forEach { (date, content) -> noteObject.put(date, content) }

        return JSONObject().apply {
            put("format", "shiguang-plan")
            put("version", 1)
            put("app", "时光计划")
            put("exportedAt", Instant.now().toString())
            put("statuses", statusArray)
            put("todos", todoArray)
            put("notes", noteObject)
        }.toString(2)
    }

    fun parse(text: String): BackupData {
        val root = try {
            JSONObject(text)
        } catch (error: Exception) {
            throw IllegalArgumentException("不是有效的 JSON 文件")
        }
        if (root.optString("format") != "shiguang-plan" || root.optInt("version") != 1) {
            throw IllegalArgumentException("不是「时光计划」的备份文件，或版本不兼容")
        }
        val statusArray = root.optJSONArray("statuses") ?: throw IllegalArgumentException("备份缺少状态数据")
        val todoArray = root.optJSONArray("todos") ?: throw IllegalArgumentException("备份缺少待办数据")
        val noteObject = root.optJSONObject("notes") ?: throw IllegalArgumentException("备份缺少记事数据")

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

        val notes = linkedMapOf<String, String>()
        noteObject.keys().forEach { key ->
            if (!isDateKey(key)) throw IllegalArgumentException("记事日期无效：$key")
            val content = noteObject.optString(key)
            if (content.isNotBlank()) notes[key] = content
        }
        return BackupData(statuses, todos, notes)
    }
}
