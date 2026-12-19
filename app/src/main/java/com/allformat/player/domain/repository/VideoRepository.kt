package com.allformat.player.domain.repository

import com.allformat.player.domain.model.FolderItem
import com.allformat.player.domain.model.VideoItem

interface VideoRepository {
    suspend fun getAllVideos(): List<VideoItem>
    suspend fun getFolders(): List<FolderItem>
    suspend fun getVideosInFolder(folderKey: String): List<VideoItem>
}
