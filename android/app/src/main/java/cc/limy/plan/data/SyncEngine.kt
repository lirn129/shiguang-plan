package cc.limy.plan.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object SyncEngine {
    private fun pickNewer(local: SyncStatus, remote: SyncStatus): SyncStatus =
        if (remote.updatedAt >= local.updatedAt) remote else local

    private fun pickNewer(local: SyncTodo, remote: SyncTodo): SyncTodo =
        if (remote.updatedAt >= local.updatedAt) remote else local

    private fun pickNewer(local: SyncNote, remote: SyncNote): SyncNote =
        if (remote.updatedAt >= local.updatedAt) remote else local

    private fun pickNewer(local: SyncNoteCategory, remote: SyncNoteCategory): SyncNoteCategory =
        if (remote.updatedAt >= local.updatedAt) remote else local

    private fun pickNewer(local: SyncAttachment, remote: SyncAttachment): SyncAttachment =
        if (remote.updatedAt >= local.updatedAt) remote else local

    fun merge(local: Snapshot, remote: Snapshot): Snapshot {
        val statuses = remote.statuses.associateBy { it.uid }.toMutableMap()
        local.statuses.forEach { statuses[it.uid] = statuses[it.uid]?.let { other -> pickNewer(it, other) } ?: it }

        val todos = remote.todos.associateBy { it.uid }.toMutableMap()
        local.todos.forEach { todos[it.uid] = todos[it.uid]?.let { other -> pickNewer(it, other) } ?: it }

        val categories = remote.noteCategories.associateBy { it.uid }.toMutableMap()
        local.noteCategories.forEach { categories[it.uid] = categories[it.uid]?.let { other -> pickNewer(it, other) } ?: it }

        val notes = remote.notes.associateBy { it.uid }.toMutableMap()
        local.notes.forEach { notes[it.uid] = notes[it.uid]?.let { other -> pickNewer(it, other) } ?: it }

        val attachments = remote.attachments.associateBy { it.uid }.toMutableMap()
        local.attachments.forEach { attachments[it.uid] = attachments[it.uid]?.let { other -> pickNewer(it, other) } ?: it }

        return Snapshot(
            statuses = statuses.values.sortedWith(compareBy({ it.sortOrder }, { it.uid })),
            todos = todos.values.sortedWith(compareBy({ it.date }, { it.uid })),
            noteCategories = categories.values.sortedWith(compareBy({ it.sortOrder }, { it.uid })),
            notes = notes.values.sortedWith(compareBy({ it.uid })),
            attachments = attachments.values.sortedWith(compareBy({ it.uid })),
        )
    }

    fun equal(a: Snapshot, b: Snapshot): Boolean =
        a.statuses.toSet() == b.statuses.toSet() &&
            a.todos.toSet() == b.todos.toSet() &&
            a.noteCategories.toSet() == b.noteCategories.toSet() &&
            a.notes.toSet() == b.notes.toSet() &&
            a.attachments.toSet() == b.attachments.toSet()

    fun isPristine(local: Snapshot): Boolean {
        if (local.todos.isNotEmpty() || local.notes.isNotEmpty() || local.noteCategories.isNotEmpty() || local.attachments.isNotEmpty()) return false
        if (local.statuses.size != DEFAULT_STATUSES.size) return false
        val names = DEFAULT_STATUSES.map { it.first }.toSet()
        return local.statuses.all { it.updatedAt.isBlank() && it.name in names }
    }

    suspend fun sync(api: SyncApi, server: String, token: String, local: Snapshot): SyncResult =
        withContext(Dispatchers.IO) {
            var base = local
            var replace = false
            repeat(3) { attempt ->
                val (revision, remote) = api.getData(server, token)
                if (attempt == 0 && remote.statuses.isNotEmpty() && isPristine(local)) {
                    base = remote
                    replace = true
                }
                val merged = merge(base, remote)
                val localChanged = replace || !equal(merged, local)
                if (equal(merged, remote) && !remote.hasLegacyData) {
                    return@withContext SyncResult(merged, revision, pushed = false, replace = replace, localChanged = localChanged)
                }
                try {
                    val newRevision = api.putData(server, token, revision, merged)
                    return@withContext SyncResult(merged, newRevision, pushed = true, replace = replace, localChanged = localChanged)
                } catch (error: ApiException) {
                    if (error.code != 409) throw error
                    base = merged
                }
            }
            throw ApiException(409, "同步冲突次数过多，请稍后再试")
        }
}
