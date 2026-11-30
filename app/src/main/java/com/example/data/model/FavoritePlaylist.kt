package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "favorite_playlists")
data class FavoritePlaylist(
    @PrimaryKey val playlistId: String,
    val title: String,
    val videoCount: Int,
    val timestamp: Long = System.currentTimeMillis()
)
