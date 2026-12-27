package com.wtube.app.account

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** What is kept of a sign-in. No password: only the session YouTube handed out. */
data class SavedSession(
    val cookies: String,
    val dataSyncId: String?,
    val name: String = "",
    val handle: String = "",
    val avatar: String = ""
)

/**
 * The session on disk, encrypted with a key that never leaves this device. [file] must be in the
 * folder Android leaves out of backups.
 */
class SessionStore(private val file: File) {

    @Synchronized
    fun load(): SavedSession? = runCatching {
        if (!file.exists()) return null
        val bytes = file.readBytes()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        val json = JSONObject(String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH)))
        SavedSession(
            json.getString("cookies"),
            json.optString("dataSyncId").ifEmpty { null },
            json.optString("name"),
            json.optString("handle"),
            json.optString("avatar")
        )
    }.getOrNull()

    @Synchronized
    fun save(session: SavedSession) {
        val json = JSONObject()
            .put("cookies", session.cookies)
            .put("dataSyncId", session.dataSyncId.orEmpty())
            .put("name", session.name)
            .put("handle", session.handle)
            .put("avatar", session.avatar)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val temporary = File(file.path + ".tmp")
        temporary.writeBytes(cipher.iv + cipher.doFinal(json.toString().toByteArray()))
        if (!temporary.renameTo(file)) file.writeBytes(temporary.readBytes())
        temporary.delete()
    }

    @Synchronized
    fun clear() {
        file.delete()
        File(file.path + ".tmp").delete()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "wtube.youtube-session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
