package cc.limy.plan.data

import java.time.LocalDate

data class Status(
    val id: Long,
    val uid: String,
    val name: String,
    val color: String,
    val sortOrder: Int,
    val updatedAt: String,
    val deleted: Boolean,
)

data class Todo(
    val id: Long,
    val uid: String,
    val date: String,
    val title: String,
    val statusId: Long?,
    val done: Boolean,
    val sortOrder: Int,
    val updatedAt: String,
    val deleted: Boolean,
)

data class NoteCategory(
    val id: Long,
    val uid: String,
    val name: String,
    val parentId: Long?,
    val sortOrder: Int,
    val updatedAt: String,
    val deleted: Boolean,
)

data class Note(
    val id: Long,
    val uid: String,
    val title: String,
    val content: String,
    val categoryId: Long?,
    val tags: List<String>,
    val pinned: Boolean,
    val favorite: Boolean,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Boolean,
)

data class NoteInput(
    val title: String,
    val content: String,
    val categoryId: Long?,
    val tags: List<String>,
    val pinned: Boolean,
    val favorite: Boolean,
)

data class SyncStatus(
    val uid: String,
    val name: String,
    val color: String,
    val sortOrder: Int,
    val updatedAt: String,
    val deleted: Boolean,
)

data class SyncTodo(
    val uid: String,
    val date: String,
    val title: String,
    val statusUid: String?,
    val done: Boolean,
    val sortOrder: Int,
    val updatedAt: String,
    val deleted: Boolean,
)

data class SyncNoteCategory(
    val uid: String,
    val name: String,
    val parentUid: String?,
    val sortOrder: Int,
    val updatedAt: String,
    val deleted: Boolean,
)

data class SyncNote(
    val uid: String,
    val categoryUid: String?,
    val title: String,
    val content: String,
    val tags: List<String>,
    val pinned: Boolean,
    val favorite: Boolean,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Boolean,
)

data class SyncAttachment(
    val uid: String,
    val mime: String,
    val size: Long,
    val createdAt: String,
    val updatedAt: String,
    val deleted: Boolean,
)

data class Snapshot(
    val statuses: List<SyncStatus> = emptyList(),
    val todos: List<SyncTodo> = emptyList(),
    val noteCategories: List<SyncNoteCategory> = emptyList(),
    val notes: List<SyncNote> = emptyList(),
    val attachments: List<SyncAttachment> = emptyList(),
    val hasLegacyData: Boolean = false,
)

data class Session(
    val server: String,
    val token: String,
    val username: String,
    val revision: Long,
)

data class SyncResult(
    val snapshot: Snapshot,
    val revision: Long,
    val pushed: Boolean,
    val replace: Boolean,
    val localChanged: Boolean,
)

enum class StorageMode { LOCAL, REMOTE }
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class ColorTheme(
    val id: String,
    val label: String,
    val accent: Long,
    val accent2: Long,
    val accentTextLight: Long,
    val accentTextDark: Long,
    val accentDark: Long,
    val accent2Dark: Long,
)

val COLOR_THEMES = listOf(
    ColorTheme("sunset", "暖橙", 0xFFEA580C, 0xFFF59E0B, 0xFFC2410C, 0xFFFDBA74, 0xFFFB923C, 0xFFFBBF24),
    ColorTheme("violet", "紫罗兰", 0xFF5B5BD6, 0xFF8B5CF6, 0xFF4F46E5, 0xFFA5A5FF, 0xFF8B8BF5, 0xFFA78BFA),
    ColorTheme("ocean", "海蓝", 0xFF0369A1, 0xFF0EA5E9, 0xFF0369A1, 0xFF7DD3FC, 0xFF38BDF8, 0xFF22D3EE),
    ColorTheme("forest", "森野", 0xFF047857, 0xFF10B981, 0xFF047857, 0xFF6EE7B7, 0xFF34D399, 0xFF6EE7B7),
    ColorTheme("sakura", "樱粉", 0xFFBE185D, 0xFFEC4899, 0xFFBE185D, 0xFFF9A8D4, 0xFFF472B6, 0xFFF9A8D4),
    ColorTheme("graphite", "石墨", 0xFF334155, 0xFF64748B, 0xFF334155, 0xFFCBD5E1, 0xFF94A3B8, 0xFFCBD5E1),
)

val STATUS_COLORS = listOf(
    "#3b82f6", "#f59e0b", "#10b981", "#ef4444", "#8b5cf6",
    "#0ea5e9", "#f97316", "#ec4899",
)

val DEFAULT_STATUSES = listOf(
    "待办" to "#3b82f6",
    "进行中" to "#f59e0b",
    "已完成" to "#10b981",
    "重要" to "#ef4444",
    "灵感" to "#8b5cf6",
)

fun todayKey(): String = LocalDate.now().toString()

fun parseDateKey(key: String): LocalDate = LocalDate.parse(key)

fun isDateKey(value: String): Boolean = runCatching { LocalDate.parse(value) }.isSuccess
