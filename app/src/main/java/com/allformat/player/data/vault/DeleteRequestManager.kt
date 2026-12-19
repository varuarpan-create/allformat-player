package com.allformat.player.data.vault

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest

/**
 * Handles MediaStore deletions that require user consent.
 *  - API <= 29 : direct contentResolver.delete()
 *  - API >= 30 : MediaStore.createDeleteRequest() system dialog, result delivered
 *                through the ActivityResultLauncher registered by MainActivity.
 */
class DeleteRequestManager {

    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
    private var pending: ((Boolean) -> Unit)? = null

    fun register(l: ActivityResultLauncher<IntentSenderRequest>) {
        launcher = l
    }

    fun unregister() {
        launcher = null
        pending?.invoke(false)
        pending = null
    }

    fun onActivityResult(result: ActivityResult) {
        val cb = pending
        pending = null
        cb?.invoke(result.resultCode == Activity.RESULT_OK)
    }

    /**
     * Requests deletion of [uris]; [onResult] is invoked with true only when the
     * files were actually removed. Suspend-friendly via callback.
     */
    fun requestDelete(context: Context, uris: List<Uri>, onResult: (Boolean) -> Unit) {
        if (uris.isEmpty()) {
            onResult(true)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val l = launcher
            if (l == null) {
                onResult(false)
                return
            }
            try {
                val pendingIntent: PendingIntent = MediaStore.createDeleteRequest(
                    context.contentResolver, uris
                )
                pending = onResult
                l.launch(IntentSenderRequest.Builder(pendingIntent).build())
            } catch (t: Throwable) {
                pending = null
                onResult(false)
            }
        } else {
            var allOk = true
            for (uri in uris) {
                try {
                    context.contentResolver.delete(uri, null, null)
                } catch (_: SecurityException) {
                    allOk = false
                } catch (_: Throwable) {
                    allOk = false
                }
            }
            onResult(allOk)
        }
    }
}
