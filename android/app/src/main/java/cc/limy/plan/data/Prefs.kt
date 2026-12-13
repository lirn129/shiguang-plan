package cc.limy.plan.data

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("shiguang", Context.MODE_PRIVATE)

    var storageMode: StorageMode
        get() = if (sp.getString("storageMode", "local") == "remote") StorageMode.REMOTE else StorageMode.LOCAL
        set(value) { sp.edit().putString("storageMode", if (value == StorageMode.REMOTE) "remote" else "local").apply() }

    var server: String
        get() = sp.getString("server", DEFAULT_SERVER)?.trimEnd('/')?.ifBlank { DEFAULT_SERVER } ?: DEFAULT_SERVER
        set(value) { sp.edit().putString("server", value.trim().trimEnd('/')).apply() }

    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(sp.getString("themeMode", "SYSTEM") ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM)
        set(value) { sp.edit().putString("themeMode", value.name).apply() }

    var colorThemeId: String
        get() = sp.getString("colorTheme", "sunset") ?: "sunset"
        set(value) { sp.edit().putString("colorTheme", value).apply() }

    var lastSyncLabel: String
        get() = sp.getString("lastSync", "") ?: ""
        set(value) { sp.edit().putString("lastSync", value).apply() }

    val session: Session?
        get() {
            val token = sp.getString("token", "") ?: ""
            val server = sp.getString("sessionServer", "") ?: ""
            val username = sp.getString("username", "") ?: ""
            if (token.isBlank() || server.isBlank()) return null
            return Session(server, token, username, sp.getLong("revision", 0L))
        }

    fun saveSession(session: Session) {
        sp.edit()
            .putString("token", session.token)
            .putString("sessionServer", session.server)
            .putString("username", session.username)
            .putLong("revision", session.revision)
            .apply()
    }

    fun clearSession() {
        sp.edit().remove("token").remove("sessionServer").remove("username").remove("revision").apply()
    }

    val pinEnabled: Boolean
        get() = !sp.getString("pinHash", "").isNullOrBlank() && !sp.getString("pinSalt", "").isNullOrBlank()

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(pin, salt, PIN_ITERATIONS)
        sp.edit()
            .putString("pinSalt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pinHash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .putInt("pinIterations", PIN_ITERATIONS)
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val saltText = sp.getString("pinSalt", "") ?: return false
        val hashText = sp.getString("pinHash", "") ?: return false
        if (saltText.isBlank() || hashText.isBlank()) return false
        val salt = Base64.decode(saltText, Base64.NO_WRAP)
        val expected = Base64.decode(hashText, Base64.NO_WRAP)
        val iterations = sp.getInt("pinIterations", PIN_ITERATIONS)
        return MessageDigest.isEqual(expected, derive(pin, salt, iterations))
    }

    fun clearPin() {
        sp.edit().remove("pinHash").remove("pinSalt").remove("pinIterations").apply()
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    companion object {
        const val DEFAULT_SERVER = "https://sync.limy.cc"
        private const val PIN_ITERATIONS = 120_000
    }
}
