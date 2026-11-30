package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "favorite_videos")
data class FavoriteVideo(
    @PrimaryKey val videoId: String,
    val originalUrl: String,
    val title: String,
    val timestamp: Long = System.currentTimeMillis(),
    val channelName: String? = null
)
