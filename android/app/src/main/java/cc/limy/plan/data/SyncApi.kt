package cc.limy.plan.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : IOException(message)

class AuthExpiredException : IOException("登录已过期，请重新登录")

class SyncApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun normalize(server: String): String = server.trim().trimEnd('/')

    private fun execute(request: Request, authCall: Boolean = false): JSONObject {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = runCatching { if (text.isBlank()) JSONObject() else JSONObject(text) }.getOrElse { JSONObject() }
            if (response.code == 401 && !authCall) throw AuthExpiredException()
            if (!response.isSuccessful) {
                val message = json.optString("error").ifBlank { "请求失败（${response.code}）" }
                throw ApiException(response.code, message)
            }
            return json
        }
    }

    suspend fun register(server: String, username: String, password: String): Session = withContext(Dispatchers.IO) {
        val body = JSONObject().put("username", username).put("password", password).toString()
        val request = Request.Builder()
            .url(normalize(server) + "/api/register")
            .post(body.toRequestBody(jsonType))
            .build()
        val json = execute(request, authCall = true)
        Session(normalize(server), json.getString("token"), json.optString("username", username), 0)
    }

    suspend fun login(server: String, username: String, password: String): Session = withContext(Dispatchers.IO) {
        val body = JSONObject().put("username", username).put("password", password).toString()
        val request = Request.Builder()
            .url(normalize(server) + "/api/login")
            .post(body.toRequestBody(jsonType))
            .build()
        val json = execute(request, authCall = true)
        Session(normalize(server), json.getString("token"), json.optString("username", username), 0)
    }

    suspend fun getData(server: String, token: String): Pair<Long, Snapshot> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(normalize(server) + "/api/data")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        val json = execute(request)
        val data = json.optJSONObject("data") ?: JSONObject()
        Pair(json.optLong("revision", 0), parseSnapshot(data))
    }

    suspend fun putData(server: String, token: String, baseRevision: Long, snapshot: Snapshot): Long =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("base_revision", baseRevision)
                .put("data", snapshotToJson(snapshot))
            val request = Request.Builder()
                .url(normalize(server) + "/api/data")
                .header("Authorization", "Bearer $token")
                .put(payload.toString().toRequestBody(jsonType))
                .build()
            execute(request).optLong("revision", baseRevision + 1)
        }

    private fun snapshotToJson(snapshot: Snapshot): JSONObject {
        val statuses = JSONArray()
        snapshot.statuses.forEach {
            statuses.put(JSONObject().apply {
                put("uid", it.uid); put("name", it.name); put("color", it.color)
                put("sortOrder", it.sortOrder); put("updatedAt", it.updatedAt); put("deleted", it.deleted)
            })
        }
        val todos = JSONArray()
        snapshot.todos.forEach {
            todos.put(JSONObject().apply {
                put("uid", it.uid); put("date", it.date); put("title", it.title)
                put("statusUid", it.statusUid ?: JSONObject.NULL)
                put("done", it.done); put("sortOrder", it.sortOrder)
                put("updatedAt", it.updatedAt); put("deleted", it.deleted)
            })
        }
        val noteCategories = JSONArray()
        snapshot.noteCategories.forEach {
            noteCategories.put(JSONObject().apply {
                put("uid", it.uid); put("name", it.name)
                put("parentUid", it.parentUid ?: JSONObject.NULL)
                put("sortOrder", it.sortOrder); put("updatedAt", it.updatedAt); put("deleted", it.deleted)
            })
        }
        val notes = JSONArray()
        val htmlPattern = Regex("^\\s*<(p|div|h[1-6]|ul|ol|blockquote|pre|table|img)\\b", RegexOption.IGNORE_CASE)
        snapshot.notes.forEach {
            notes.put(JSONObject().apply {
                put("uid", it.uid); put("categoryUid", it.categoryUid ?: JSONObject.NULL)
                put("title", it.title); put("content", it.content)
                put("contentFormat", if (htmlPattern.containsMatchIn(it.content)) "html" else "markdown")
                put("tags", JSONArray(it.tags))
                put("pinned", it.pinned); put("favorite", it.favorite)
                put("createdAt", it.createdAt); put("updatedAt", it.updatedAt); put("deleted", it.deleted)
            })
        }
        val attachments = JSONArray()
        snapshot.attachments.forEach {
            attachments.put(JSONObject().apply {
                put("uid", it.uid); put("mime", it.mime); put("size", it.size)
                put("createdAt", it.createdAt); put("updatedAt", it.updatedAt); put("deleted", it.deleted)
            })
        }
        return JSONObject()
            .put("statuses", statuses)
            .put("todos", todos)
            .put("noteCategories", noteCategories)
            .put("notes", notes)
            .put("attachments", attachments)
    }

    private fun parseSnapshot(data: JSONObject): Snapshot {
        val statuses = mutableListOf<SyncStatus>()
        data.optJSONArray("statuses")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                statuses += SyncStatus(
                    item.optString("uid"), item.optString("name"), item.optString("color"),
                    item.optInt("sortOrder"), item.optString("updatedAt"), item.optBoolean("deleted"),
                )
            }
        }
        val todos = mutableListOf<SyncTodo>()
        data.optJSONArray("todos")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                todos += SyncTodo(
                    item.optString("uid"), item.optString("date"), item.optString("title"),
                    if (item.isNull("statusUid")) null else item.optString("statusUid"),
                    item.optBoolean("done"), item.optInt("sortOrder"),
                    item.optString("updatedAt"), item.optBoolean("deleted"),
                )
            }
        }
        val noteCategories = mutableListOf<SyncNoteCategory>()
        data.optJSONArray("noteCategories")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val uid = item.optString("uid")
                if (uid.isBlank()) continue
                noteCategories += SyncNoteCategory(
                    uid = uid,
                    name = item.optString("name"),
                    parentUid = if (item.isNull("parentUid")) null else item.optString("parentUid").ifBlank { null },
                    sortOrder = item.optInt("sortOrder"),
                    updatedAt = item.optString("updatedAt"),
                    deleted = item.optBoolean("deleted"),
                )
            }
        }
        val notes = mutableListOf<SyncNote>()
        var hasLegacyData = false
        data.optJSONArray("notes")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val uid = item.optString("uid")
                if (uid.isNotBlank()) {
                    val tags = mutableListOf<String>()
                    item.optJSONArray("tags")?.let { tagsArray ->
                        for (j in 0 until tagsArray.length()) {
                            val tag = tagsArray.optString(j).trim()
                            if (tag.isNotEmpty()) tags += tag
                        }
                    }
                    notes += SyncNote(
                        uid = uid,
                        categoryUid = if (item.isNull("categoryUid")) null else item.optString("categoryUid").ifBlank { null },
                        title = item.optString("title"),
                        content = item.optString("content"),
                        tags = tags,
                        pinned = item.optBoolean("pinned"),
                        favorite = item.optBoolean("favorite"),
                        createdAt = item.optString("createdAt").ifBlank { item.optString("updatedAt") },
                        updatedAt = item.optString("updatedAt"),
                        deleted = item.optBoolean("deleted"),
                    )
                } else if (item.has("date")) {
                    // 旧版按日期记事：转换为独立记事，使用稳定 uid 与本地迁移结果对齐
                    val date = item.optString("date")
                    if (date.isBlank()) continue
                    hasLegacyData = true
                    val stamp = item.optString("updatedAt")
                    notes += SyncNote(
                        uid = "legacy-$date",
                        categoryUid = null,
                        title = date,
                        content = item.optString("content"),
                        tags = emptyList(),
                        pinned = false,
                        favorite = false,
                        createdAt = stamp,
                        updatedAt = stamp,
                        deleted = item.optBoolean("deleted"),
                    )
                }
            }
        }
        val attachments = mutableListOf<SyncAttachment>()
        data.optJSONArray("attachments")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val uid = item.optString("uid")
                if (uid.isBlank()) continue
                attachments += SyncAttachment(
                    uid = uid,
                    mime = item.optString("mime"),
                    size = item.optLong("size"),
                    createdAt = item.optString("createdAt").ifBlank { item.optString("updatedAt") },
                    updatedAt = item.optString("updatedAt"),
                    deleted = item.optBoolean("deleted"),
                )
            }
        }
        return Snapshot(statuses, todos, noteCategories, notes, attachments, hasLegacyData)
    }

    suspend fun uploadAttachment(server: String, token: String, uid: String, data: ByteArray): Boolean =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${normalize(server)}/api/attachments/${java.net.URLEncoder.encode(uid, "UTF-8").replace("+", "%20")}")
                .header("Authorization", "Bearer $token")
                .put(data.toRequestBody("application/octet-stream".toMediaTypeOrNull()))
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401) throw AuthExpiredException()
                response.isSuccessful
            }
        }

    suspend fun downloadAttachment(server: String, token: String, uid: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${normalize(server)}/api/attachments/${java.net.URLEncoder.encode(uid, "UTF-8").replace("+", "%20")}")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 401 -> throw AuthExpiredException()
                    response.code == 404 -> null
                    response.isSuccessful -> response.body?.bytes()
                    else -> null
                }
            }
        }
}
