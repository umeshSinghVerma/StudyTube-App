package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlist_videos")
data class PlaylistVideo(
    @PrimaryKey val id: String, // Format: playlistId_videoId
    val playlistId: String,
    val videoId: String,
    val title: String,
    val originalUrl: String,
    val position: Int,
    val channelName: String? = null
)
