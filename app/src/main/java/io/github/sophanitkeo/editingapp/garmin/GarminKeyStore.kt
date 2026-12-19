package io.github.sophanitkeo.editingapp.garmin

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the user's Garmin API key is kept. */
interface GarminKeyStore {
    fun hasKey(): Boolean

    /** The key, or null when none is saved or it can't be read any more. */
    fun read(): String?

    fun save(key: String)

    fun clear()
}

/**
 * Keeps the API key in [file], encrypted with AES-GCM under a key that lives in the Android Keystore and never leaves
 * it. The file sits in the app's no-backup folder, and backups are off anyway, so the key stays on this phone. If the
 * Keystore key is lost, the saved API key can't be read and counts as not saved.
 */
class AndroidGarminKeyStore(private val file: File) : GarminKeyStore {

    override fun hasKey(): Boolean = file.isFile

    override fun read(): String? {
        if (!file.isFile) return null
        return try {
            val buffer = ByteBuffer.wrap(file.readBytes())
            if (buffer.get().toInt() != VERSION) return null
            val iv = ByteArray(buffer.get().toInt() and 0xFF).also { buffer.get(it) }
            val encrypted = ByteArray(buffer.remaining()).also { buffer.get(it) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "The saved Garmin key can't be read any more", e)
            null
        } catch (e: IOException) {
            Log.w(TAG, "The saved Garmin key can't be read", e)
            null
        } catch (e: RuntimeException) {
            // A damaged file: too short for what it says it holds.
            Log.w(TAG, "The saved Garmin key is damaged", e)
            null
        }
    }

    override fun save(key: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(key.toByteArray(Charsets.UTF_8))
        val content = ByteBuffer.allocate(2 + iv.size + encrypted.size)
            .put(VERSION.toByte())
            .put(iv.size.toByte())
            .put(iv)
            .put(encrypted)
            .array()
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeBytes(content)
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IOException("Couldn't save the Garmin key")
        }
    }

    override fun clear() {
        file.delete()
        try {
            keyStore().deleteEntry(ALIAS)
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "Couldn't delete the Garmin key's Keystore entry", e)
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private fun secretKey(): SecretKey {
        (keyStore().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val TAG = "GarminKeyStore"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val ALIAS = "garmin_personal_api_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val VERSION = 1
    }
}
