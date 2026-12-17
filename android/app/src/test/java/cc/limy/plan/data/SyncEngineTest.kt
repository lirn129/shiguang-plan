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

    private fun category(uid: String, name: String, updatedAt: String, deleted: Boolean = false) =
        SyncNoteCategory(uid, name, null, 0, updatedAt, deleted)

    private fun note(uid: String, title: String, content: String, updatedAt: String, deleted: Boolean = false) =
        SyncNote(uid, null, title, content, emptyList(), false, false, updatedAt, updatedAt, deleted)

    @Test
    fun `merge prefers newer updatedAt on each side`() {
        val local = Snapshot(
            statuses = listOf(status("s1", "2026-12-13T08:00:00.000Z")),
            todos = listOf(todo("t1", "2026-12-13T08:00:00.000Z", "旧标题")),
            notes = listOf(note("n1", "本地标题", "本地记事", "2026-12-13T08:00:00.000Z")),
        )
        val remote = Snapshot(
            statuses = listOf(status("s1", "2026-12-13T09:00:00.000Z")),
            todos = listOf(todo("t1", "2026-12-13T07:00:00.000Z", "服务器标题")),
            notes = listOf(note("n1", "服务器标题", "服务器记事", "2026-12-13T09:00:00.000Z")),
        )

        val merged = SyncEngine.merge(local, remote)

        assertEquals("2026-12-13T09:00:00.000Z", merged.statuses.single().updatedAt)
        assertEquals("旧标题", merged.todos.single().title)
        assertEquals("服务器记事", merged.notes.single().content)
    }

    @Test
    fun `merge keeps tombstones and unions categories and notes`() {
        val local = Snapshot(
            statuses = listOf(status("s1", "2026-12-13T08:00:00.000Z", deleted = true)),
            todos = listOf(todo("t1", "2026-12-13T08:00:00.000Z", "本地")),
            noteCategories = listOf(category("c1", "工作", "2026-12-13T08:00:00.000Z")),
            notes = listOf(note("n1", "本地记事", "内容", "2026-12-13T08:00:00.000Z")),
        )
        val remote = Snapshot(
            statuses = listOf(status("s2", "2026-12-13T09:00:00.000Z")),
            todos = listOf(todo("t2", "2026-12-13T09:00:00.000Z", "服务器")),
            noteCategories = listOf(category("c2", "生活", "2026-12-13T09:00:00.000Z")),
            notes = listOf(note("n2", "服务器记事", "内容2", "2026-12-13T09:00:00.000Z")),
        )

        val merged = SyncEngine.merge(local, remote)

        assertEquals(2, merged.statuses.size)
        assertTrue(merged.statuses.first { it.uid == "s1" }.deleted)
        assertEquals(2, merged.todos.size)
        assertEquals(2, merged.noteCategories.size)
        assertEquals(2, merged.notes.size)
    }

    @Test
    fun `pristine detection allows only default untouched statuses`() {
        val pristine = Snapshot(statuses = DEFAULT_STATUSES.mapIndexed { index, (name, color) ->
            SyncStatus("uid$index", name, color, index, "", false)
        })
        assertTrue(SyncEngine.isPristine(pristine))
        assertFalse(SyncEngine.isPristine(pristine.copy(todos = listOf(todo("t1", "", "新待办")))))
        assertFalse(SyncEngine.isPristine(pristine.copy(notes = listOf(note("n1", "标题", "记事", "")))))
        assertFalse(SyncEngine.isPristine(pristine.copy(noteCategories = listOf(category("c1", "工作", "")))))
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
            noteCategories = listOf(category("c1", "工作", ""), category("c2", "生活", "")),
            notes = listOf(note("n1", "一", "内容", ""), note("n2", "二", "内容", "")),
        )
        val b = Snapshot(
            statuses = a.statuses.reversed(),
            todos = a.todos.reversed(),
            noteCategories = a.noteCategories.reversed(),
            notes = a.notes.reversed(),
        )
        assertTrue(SyncEngine.equal(a, b))
        assertFalse(SyncEngine.equal(a, b.copy(notes = b.notes.take(1))))
        assertFalse(SyncEngine.equal(a, b.copy(noteCategories = b.noteCategories.take(1))))
    }
}
