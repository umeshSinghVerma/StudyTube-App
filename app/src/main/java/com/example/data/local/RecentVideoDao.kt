package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.RecentVideo
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentVideoDao {
    @Query("SELECT * FROM recent_videos ORDER BY timestamp DESC")
    fun getAllRecentVideos(): Flow<List<RecentVideo>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecentVideo(video: RecentVideo)

    @Query("SELECT * FROM recent_videos WHERE videoId = :videoId LIMIT 1")
    suspend fun getRecentVideoById(videoId: String): RecentVideo?

    @Query("UPDATE recent_videos SET title = :title WHERE videoId = :videoId")
    suspend fun updateRecentVideoTitle(videoId: String, title: String)

    @Query("UPDATE recent_videos SET channelName = :channelName WHERE videoId = :videoId")
    suspend fun updateRecentVideoChannelName(videoId: String, channelName: String)

    @Query("DELETE FROM recent_videos WHERE videoId = :videoId")
    suspend fun deleteRecentVideo(videoId: String)

    @Query("DELETE FROM recent_videos")
    suspend fun clearHistory()
}
