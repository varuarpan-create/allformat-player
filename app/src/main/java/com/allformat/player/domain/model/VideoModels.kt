package com.allformat.player.domain.model

import android.net.Uri
import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class VideoItem(
    val id: Long,
    val uri: Uri,
    val title: String,
    val displayName: String,
    val folderKey: String,
    val folderName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val dateAddedSec: Long,
    val width: Int,
    val height: Int,
    val mimeType: String
) : Parcelable

data class FolderItem(
    val key: String,
    val name: String,
    val videoCount: Int,
    val latestDateAddedSec: Long,
    val coverVideoId: Long,
    val coverUri: Uri
)

/** A single timed subtitle line parsed from an external .srt / .vtt file. */
data class TimedCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)
