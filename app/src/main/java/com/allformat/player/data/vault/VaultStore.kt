package com.allformat.player.data.vault

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.allformat.player.domain.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class VaultItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val addedAtMs: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val originalId: Long,
    val thumbFile: File?
)

data class StagedMove(val id: String, val encFile: File, val thumbFile: File?)

/**
 * Private Folder (Vault):
 *  -4-digit PIN lock (PBKDF2 hash stored in EncryptedSharedPreferences)
 *  - videos are AES-GCM encrypted into app-internal storage (filesDir/vault)
 *  - the original entry is removed from MediaStore so gallery apps can't see it
 */
class VaultStore(private val context: Context) {

    companion object {
        private const val MAX_ATTEMPTS = 5
        private const val LOCK_MS = 30_000L
        private const val PBKDF2_ITERATIONS = 120_000
    }

    private val vaultDir = File(context.filesDir, "vault").apply { mkdirs() }
    private val playCacheDir = File(context.cacheDir, "vaultplay").apply { mkdirs() }
    private val metaFile = File(vaultDir, "meta.json")

    private val securePrefs: SharedPreferences = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context, "xplayer_vault_auth", masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (t: Throwable) {
        // Rare Keystore failures on broken devices: fall back to plain storage.
        context.getSharedPreferences("xplayer_vault_auth_fallback", Context.MODE_PRIVATE)
    }

    // ---------------------------------------------------------------- PIN auth

    fun hasPin(): Boolean = securePrefs.contains("pin_hash")

    fun createPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        securePrefs.edit()
            .putString("pin_salt", salt.toHex())
            .putString("pin_hash", hashPin(pin, salt))
            .putInt("fail_count", 0)
            .putLong("lock_until", 0L)
            .apply()
    }

    /** Remaining lockout ms, 0 when not locked. */
    fun lockRemainingMs(): Long =
        (securePrefs.getLong("lock_until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    fun verifyPin(pin: String): Boolean {
        if (lockRemainingMs() > 0) return false
        val saltHex = securePrefs.getString("pin_salt", null) ?: return false
        val expected = securePrefs.getString("pin_hash", null) ?: return false
        val actual = hashPin(pin, saltHex.toHex())
        val ok = constantTimeEquals(expected, actual)
        val fails = securePrefs.getInt("fail_count", 0)
        if (ok) {
            securePrefs.edit().putInt("fail_count", 0).apply()
        } else {
            val newFails = fails + 1
            securePrefs.edit()
                .putInt("fail_count", newFails)
                .putLong(
                    "lock_until",
                    if (newFails >= MAX_ATTEMPTS) System.currentTimeMillis() + LOCK_MS else 0L
                )
                .apply()
        }
        return ok
    }

    fun attemptsLeft(): Int = (MAX_ATTEMPTS - securePrefs.getInt("fail_count", 0)).coerceAtLeast(0)

    private fun hashPin(pin: String, salt: ByteArray): String {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1") // API 24 compatible
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return factory.generateSecret(spec).encoded.toHex()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    // ------------------------------------------------------------ move / meta

    /** Step 1: encrypt-copy the video into the vault + capture a thumbnail. */
    suspend fun stageMove(video: VideoItem): StagedMove = withContext(Dispatchers.IO) {
        val id = "v${System.currentTimeMillis()}_${video.id}"
        val encFile = File(vaultDir, "$id.enc")
        try {
            val input = context.contentResolver.openInputStream(video.uri)
                ?: throw IllegalStateException("Cannot open ${video.uri}")
            input.use { ins ->
                FileOutputStream(encFile).use { out -> VaultCrypto.encryptStream(ins, out) }
            }
        } catch (t: Throwable) {
            encFile.delete()
            throw t
        }

        var thumbFile: File? = null
        try {
            val bmp = extractFrame(video.uri) ?: throw IllegalStateException()
            val f = File(vaultDir, "$id.jpg")
            FileOutputStream(f).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 85, out) }
            bmp.recycle()
            thumbFile = f
        } catch (_: Throwable) {
            thumbFile = null
        }

        StagedMove(id, encFile, thumbFile)
    }

    /** Step 2 (system delete approved): commit metadata so the item appears in the Vault. */
    suspend fun commitMove(staged: StagedMove, video: VideoItem) = withContext(Dispatchers.IO) {
        val all = readMeta()
        all.put(
            staged.id,
            JSONObject()
                .put("name", video.displayName)
                .put("size", staged.encFile.length())
                .put("addedAt", System.currentTimeMillis())
                .put("duration", video.durationMs)
                .put("width", video.width)
                .put("height", video.height)
                .put("originalId", video.id)
        )
        writeMeta(all)
    }

    /** Roll back when the user cancels the system delete dialog. */
    suspend fun rollbackMove(staged: StagedMove) = withContext(Dispatchers.IO) {
        staged.encFile.delete()
        staged.thumbFile?.delete()
    }

    suspend fun listItems(): List<VaultItem> = withContext(Dispatchers.IO) {
        val all = readMeta()
        all.keys().asSequence().map { key ->
            val o = all.getJSONObject(key)
            val enc = File(vaultDir, "$key.enc")
            if (!enc.exists()) return@map null
            VaultItem(
                id = key,
                name = o.optString("name", key),
                sizeBytes = o.optLong("size", enc.length()),
                addedAtMs = o.optLong("addedAt", 0L),
                durationMs = o.optLong("duration", 0L),
                width = o.optInt("width", 0),
                height = o.optInt("height", 0),
                originalId = o.optLong("originalId", -1L),
                thumbFile = File(vaultDir, "$key.jpg").takeIf { it.exists() }
            )
        }.filterNotNull().toList().sortedByDescending { it.addedAtMs }
    }

    suspend fun deleteItem(id: String) = withContext(Dispatchers.IO) {
        val all = readMeta()
        all.remove(id)
        writeMeta(all)
        File(vaultDir, "$id.enc").delete()
        File(vaultDir, "$id.jpg").delete()
        File(playCacheDir, "$id.mp4").delete()
    }

    /** Decrypts a vault item into the play cache and returns the playable file. */
    suspend fun openForPlayback(id: String): File? = withContext(Dispatchers.IO) {
        val enc = File(vaultDir, "$id.enc")
        if (!enc.exists()) return@withContext null
        val tmp = File(playCacheDir, "$id.mp4")
        if (!tmp.exists() || tmp.length() == 0L) {
            try {
                FileInputStream(enc).use { ins ->
                    FileOutputStream(tmp).use { out -> VaultCrypto.decryptStream(ins, out) }
                }
            } catch (t: Throwable) {
                tmp.delete()
                return@withContext null
            }
        }
        tmp
    }

    /** Restores an item back into the gallery (Movies/AllFormatPlayer) and removes it from the vault. */
    suspend fun restoreToGallery(id: String): Boolean = withContext(Dispatchers.IO) {
        val decrypted = openForPlayback(id) ?: return@withContext false
        val item = readMeta().optJSONObject(id) ?: return@withContext false
        val name = item.optString("name", "$id.mp4")
        try {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, name)
                put(
                    android.provider.MediaStore.Video.Media.MIME_TYPE,
                    if (name.endsWith(".mkv", true)) "video/x-matroska" else "video/mp4"
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        android.provider.MediaStore.Video.Media.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_MOVIES + "/AllFormatPlayer"
                    )
                }
            }
            val outUri = context.contentResolver.insert(
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return@withContext false
            context.contentResolver.openOutputStream(outUri)?.use { os ->
                FileInputStream(decrypted).use { it.copyTo(os) }
            } ?: return@withContext false
            deleteItem(id)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Deletes decrypted play-cache files older than a day (called on app start). */
    fun cleanupPlayCacheAsync() {
        Thread {
            try {
                val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
                playCacheDir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
            } catch (_: Throwable) {
            }
        }.start()
    }

    private fun extractFrame(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.getFrameAtTime(-1)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun readMeta(): JSONObject {
        if (!metaFile.exists()) return JSONObject()
        return try {
            JSONObject(metaFile.readText())
        } catch (_: Throwable) {
            JSONObject()
        }
    }

    private fun writeMeta(obj: JSONObject) {
        metaFile.writeText(obj.toString())
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it) }

    private fun String.toHex(): ByteArray =
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
