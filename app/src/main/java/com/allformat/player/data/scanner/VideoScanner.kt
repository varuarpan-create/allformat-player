package com.allformat.player.data.scanner

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.allformat.player.domain.model.FolderItem
import com.allformat.player.domain.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Smart file scanner: queries MediaStore for every video on the device
 * (internal + SD card) and organises them by folder (bucket).
 */
class VideoScanner(private val context: Context) {

    private val projection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.TITLE,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.DATE_ADDED,
        MediaStore.Video.Media.WIDTH,
        MediaStore.Video.Media.HEIGHT,
        MediaStore.Video.Media.MIME_TYPE,
        MediaStore.Video.Media.BUCKET_ID,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME
    )

    private fun videoCollectionUris(): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.getExternalVolumeNames(context)
                .map { MediaStore.Video.Media.getContentUri(it) }
        } else {
            listOf(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        }
    }

    suspend fun getVideos(folderKey: String? = null): List<VideoItem> =
        withContext(Dispatchers.IO) {
            val result = ArrayList<VideoItem>()
            for (collection in videoCollectionUris()) {
                // First path segment is the volume name, e.g. "external_primary" / "external_sd".
                val volume = collection.pathSegments?.firstOrNull() ?: "external"
                val selection: String?
                val selectionArgs: Array<String>?
                if (folderKey != null && folderKey.startsWith("$volume:")) {
                    selection = "${MediaStore.Video.Media.BUCKET_ID} = ?"
                    selectionArgs = arrayOf(folderKey.substringAfter(':'))
                } else if (folderKey != null) {
                    continue
                } else {
                    selection = null
                    selectionArgs = null
                }

                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.Video.Media.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                    val wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                    val hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                    val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_ID)
                    val bucketNameCol =
                        cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val bucketId = cursor.getLong(bucketIdCol)
                        val uri = ContentUris.withAppendedId(collection, id)
                        result.add(
                            VideoItem(
                                id = id,
                                uri = uri,
                                title = cursor.getString(titleCol)
                                    ?: cursor.getString(nameCol) ?: "video_$id",
                                displayName = cursor.getString(nameCol) ?: "video_$id",
                                folderKey = "$volume:$bucketId",
                                folderName = cursor.getString(bucketNameCol) ?: "Unknown",
                                sizeBytes = cursor.getLong(sizeCol),
                                durationMs = cursor.getLong(durCol),
                                dateAddedSec = cursor.getLong(dateCol),
                                width = cursor.getInt(wCol),
                                height = cursor.getInt(hCol),
                                mimeType = cursor.getString(mimeCol) ?: "video/*"
                            )
                        )
                    }
                }
            }
            result
        }

    suspend fun getFolders(): List<FolderItem> = withContext(Dispatchers.IO) {
        getVideos()
            .groupBy { it.folderKey }
            .map { (key, videos) ->
                val newest = videos.maxByOrNull { it.dateAddedSec } ?: videos.first()
                FolderItem(
                    key = key,
                    name = videos.first().folderName,
                    videoCount = videos.size,
                    latestDateAddedSec = newest.dateAddedSec,
                    coverVideoId = newest.id,
                    coverUri = newest.uri
                )
            }
            .sortedByDescending { it.latestDateAddedSec }
    }
}
