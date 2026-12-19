package com.allformat.player.data.repository

import android.content.Context
import com.allformat.player.data.scanner.VideoScanner
import com.allformat.player.domain.model.FolderItem
import com.allformat.player.domain.model.VideoItem
import com.allformat.player.domain.repository.VideoRepository

class VideoRepositoryImpl(context: Context) : VideoRepository {

    private val scanner = VideoScanner(context)

    override suspend fun getAllVideos(): List<VideoItem> = scanner.getVideos()

    override suspend fun getFolders(): List<FolderItem> = scanner.getFolders()

    override suspend fun getVideosInFolder(folderKey: String): List<VideoItem> =
        scanner.getVideos(folderKey)
}
