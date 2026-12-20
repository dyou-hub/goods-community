package community.goods.core.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import community.goods.core.domain.RememberedLogin
import org.json.JSONObject
import org.json.JSONArray
import org.json.JSONException

internal class SessionStore(context: Context) {
    private val preferences = context.getSharedPreferences("goods_auth", Context.MODE_PRIVATE)

    fun read(): String? = readEncrypted("encrypted_session")

    fun write(token: String) = writeEncrypted("encrypted_session", token)

    fun recentLogin(server: String): RememberedLogin? {
        val value = readEncrypted("recent_login") ?: return null
        return try {
            val json = JSONObject(value)
            if (json.getString("server") != server) null
            else {
                val username = json.getString("username")
                val names = json.optJSONArray("usernames")
                val history = if (names == null) listOf(username) else
                    List(names.length()) { names.getString(it) }
                RememberedLogin(username, json.getString("password"), history)
            }
        } catch (_: JSONException) {
            preferences.edit().remove("recent_login").apply()
            null
        }
    }

    fun rememberLogin(server: String, username: String, password: String) {
        try {
            val previous = recentLogin(server)?.usernames.orEmpty()
            val history = (listOf(username) + previous.filterNot { it.equals(username, ignoreCase = true) }).take(5)
            val value = JSONObject().put("server", server).put("username", username).put("password", password)
                .put("usernames", JSONArray(history))
            writeEncrypted("recent_login", value.toString())
        } catch (_: GeneralSecurityException) {
            preferences.edit().remove("recent_login").apply()
        }
    }

    private fun readEncrypted(slot: String): String? {
        val stored = preferences.getString(slot, null) ?: return null
        return try {
            val (iv, payload) = stored.split('.', limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, decode(iv)))
            cipher.doFinal(decode(payload)).decodeToString()
        } catch (_: GeneralSecurityException) {
            preferences.edit().remove(slot).apply()
            null
        } catch (_: IllegalArgumentException) {
            preferences.edit().remove(slot).apply()
            null
        } catch (_: IndexOutOfBoundsException) {
            preferences.edit().remove(slot).apply()
            null
        }
    }

    private fun writeEncrypted(slot: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = encode(cipher.iv)
        val payload = encode(cipher.doFinal(value.encodeToByteArray()))
        preferences.edit().putString(slot, "$iv.$payload").apply()
    }

    fun clear() {
        preferences.edit().remove("encrypted_session").apply()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey("goods_session_key", null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                "goods_session_key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun decode(value: String) = Base64.decode(value, Base64.NO_WRAP)
}
