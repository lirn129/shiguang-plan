package cc.limy.plan.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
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
        val notes = JSONArray()
        snapshot.notes.forEach {
            notes.put(JSONObject().apply {
                put("date", it.date); put("content", it.content)
                put("updatedAt", it.updatedAt); put("deleted", it.deleted)
            })
        }
        return JSONObject().put("statuses", statuses).put("todos", todos).put("notes", notes)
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
        val notes = mutableListOf<SyncNote>()
        data.optJSONArray("notes")?.let { array ->
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                notes += SyncNote(
                    item.optString("date"), item.optString("content"),
                    item.optString("updatedAt"), item.optBoolean("deleted"),
                )
            }
        }
        return Snapshot(statuses, todos, notes)
    }
}
