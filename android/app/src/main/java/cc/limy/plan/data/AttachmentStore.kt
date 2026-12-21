package cc.limy.plan.data

import android.content.Context
import java.io.File

class AttachmentStore(context: Context) {
    private val dir = File(context.filesDir, "attachments").apply { mkdirs() }

    fun file(uid: String): File = File(dir, uid)

    fun exists(uid: String): Boolean = file(uid).isFile

    fun read(uid: String): ByteArray? = runCatching { file(uid).readBytes() }.getOrNull()

    fun save(uid: String, bytes: ByteArray): Boolean {
        if (!uid.matches(Regex("^[A-Za-z0-9_-]{1,80}\\.(png|jpg|jpeg|gif|webp|bmp)$", RegexOption.IGNORE_CASE))) return false
        return runCatching {
            dir.mkdirs()
            file(uid).writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

    fun delete(uid: String) {
        runCatching { file(uid).delete() }
    }
}
