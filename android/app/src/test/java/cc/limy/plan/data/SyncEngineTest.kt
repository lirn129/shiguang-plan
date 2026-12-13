package cc.limy.plan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncEngineTest {
    private fun status(uid: String, updatedAt: String, deleted: Boolean = false) =
        SyncStatus(uid, "状态$uid", "#3b82f6", 0, updatedAt, deleted)

    private fun todo(uid: String, updatedAt: String, title: String, deleted: Boolean = false) =
        SyncTodo(uid, "2026-12-13", title, null, false, 0, updatedAt, deleted)

    private fun note(date: String, content: String, updatedAt: String, deleted: Boolean = false) =
        SyncNote(date, content, updatedAt, deleted)

    @Test
    fun `merge prefers newer updatedAt on each side`() {
        val local = Snapshot(
            statuses = listOf(status("s1", "2026-12-13T08:00:00.000Z")),
            todos = listOf(todo("t1", "2026-12-13T08:00:00.000Z", "旧标题")),
            notes = listOf(note("2026-12-13", "本地记事", "2026-12-13T08:00:00.000Z")),
        )
        val remote = Snapshot(
            statuses = listOf(status("s1", "2026-12-13T09:00:00.000Z")),
            todos = listOf(todo("t1", "2026-12-13T07:00:00.000Z", "服务器标题")),
            notes = listOf(note("2026-12-13", "服务器记事", "2026-12-13T09:00:00.000Z")),
        )

        val merged = SyncEngine.merge(local, remote)

        assertEquals("2026-12-13T09:00:00.000Z", merged.statuses.single().updatedAt)
        assertEquals("旧标题", merged.todos.single().title)
        assertEquals("服务器记事", merged.notes.single().content)
    }

    @Test
    fun `merge keeps tombstones and unions items`() {
        val local = Snapshot(
            statuses = listOf(status("s1", "2026-12-13T08:00:00.000Z", deleted = true)),
            todos = listOf(todo("t1", "2026-12-13T08:00:00.000Z", "本地")),
            notes = emptyList(),
        )
        val remote = Snapshot(
            statuses = listOf(status("s2", "2026-12-13T09:00:00.000Z")),
            todos = listOf(todo("t2", "2026-12-13T09:00:00.000Z", "服务器")),
            notes = listOf(note("2026-12-13", "服务器记事", "2026-12-13T09:00:00.000Z")),
        )

        val merged = SyncEngine.merge(local, remote)

        assertEquals(2, merged.statuses.size)
        assertTrue(merged.statuses.first { it.uid == "s1" }.deleted)
        assertEquals(2, merged.todos.size)
        assertEquals(1, merged.notes.size)
    }

    @Test
    fun `pristine detection allows only default untouched statuses`() {
        val pristine = Snapshot(statuses = DEFAULT_STATUSES.mapIndexed { index, (name, color) ->
            SyncStatus("uid$index", name, color, index, "", false)
        })
        assertTrue(SyncEngine.isPristine(pristine))
        assertFalse(SyncEngine.isPristine(pristine.copy(todos = listOf(todo("t1", "", "新待办")))))
        assertFalse(SyncEngine.isPristine(pristine.copy(notes = listOf(note("2026-12-13", "记事", "")))))
        assertFalse(
            SyncEngine.isPristine(
                pristine.copy(statuses = pristine.statuses.mapIndexed { index, item ->
                    if (index == 0) item.copy(updatedAt = "2026-12-13T08:00:00.000Z") else item
                })
            )
        )
    }

    @Test
    fun `snapshot equality ignores order`() {
        val a = Snapshot(
            statuses = listOf(status("s1", ""), status("s2", "")),
            todos = listOf(todo("t1", "", "一"), todo("t2", "", "二")),
            notes = listOf(note("2026-12-13", "记事", "")),
        )
        val b = Snapshot(
            statuses = a.statuses.reversed(),
            todos = a.todos.reversed(),
            notes = a.notes,
        )
        assertTrue(SyncEngine.equal(a, b))
        assertFalse(SyncEngine.equal(a, b.copy(todos = b.todos.take(1))))
    }
}
