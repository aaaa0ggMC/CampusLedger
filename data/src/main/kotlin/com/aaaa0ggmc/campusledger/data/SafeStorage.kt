package com.aaaa0ggmc.campusledger.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.aaaa0ggmc.campusledger.data.db.LedgerDatabase
import com.aaaa0ggmc.campusledger.data.db.MetaEntity
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 基于 Android Keystore (AES-256-GCM) 的安全存储，用于保存 HUST 登录态（CASTGC/JSESSIONID）。
 * 若设备环境不支持 Keystore，则 [isAvailable] 为 false，不落盘明文，强制退回一次性登录。
 */
class SafeStorage(private val db: LedgerDatabase) {
    val isAvailable: Boolean = runCatching { getOrCreateKey() != null }.getOrDefault(false)

    suspend fun putSecret(key: String, plainText: String): Boolean {
        if (!isAvailable) return false
        return runCatching {
            val secretKey = getOrCreateKey() ?: return false
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            db.meta().put(MetaEntity(PREFIX + key, encoded))
            true
        }.getOrDefault(false)
    }

    suspend fun getSecret(key: String): String? {
        if (!isAvailable) return null
        val raw = db.meta().get(PREFIX + key)?.value ?: return null
        return runCatching {
            val parts = raw.split(':', limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val secretKey = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    suspend fun clearSecret(key: String) {
        db.meta().put(MetaEntity(PREFIX + key, null))
    }

    private fun getOrCreateKey(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "campus_ledger_safe_storage_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX = "safe_secret_"
    }
}
