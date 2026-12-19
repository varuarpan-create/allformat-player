package com.allformat.player.data.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM file encryption backed by the Android Keystore.
 * A fresh random IV is written at the start of every encrypted file.
 */
object VaultCrypto {

    private const val KEY_ALIAS = "xplayer_vault_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12

    @Volatile
    private var cachedKey: SecretKey? = null

    private fun getOrCreateKey(): SecretKey {
        cachedKey?.let { return it }
        synchronized(this) {
            cachedKey?.let { return it }
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
            val key = existing?.secretKey ?: run {
                val generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
                )
                generator.init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
                generator.generateKey()
            }
            cachedKey = key
            return key
        }
    }

    /** Encrypts [input] into [output]; format = 12-byte IV || GCM ciphertext. */
    fun encryptStream(input: InputStream, output: OutputStream) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        output.write(cipher.iv)
        // CipherOutputStream does not call doFinal on close for GCM via finish();
        // we write through it and close explicitly so GCM tag is appended.
        val cos = CipherOutputStream(output, cipher)
        input.copyTo(cos, bufferSize = 64 * 1024)
        cos.close()
    }

    /** Decrypts an IV-prefixed stream from [input] into [output]. */
    fun decryptStream(input: InputStream, output: OutputStream) {
        val iv = ByteArray(IV_SIZE)
        var read = 0
        while (read < IV_SIZE) {
            val r = input.read(iv, read, IV_SIZE - read)
            if (r < 0) throw IllegalStateException("Corrupted vault file (missing IV)")
            read += r
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val cos = CipherOutputStream(output, cipher)
        input.copyTo(cos, bufferSize = 64 * 1024)
        cos.close()
    }
}
