package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recent_playlists")
data class RecentPlaylist(
    @PrimaryKey val playlistId: String,
    val title: String,
    val videoCount: Int,
    val timestamp: Long = System.currentTimeMillis()
)
