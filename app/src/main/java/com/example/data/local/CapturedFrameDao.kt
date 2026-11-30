package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.CapturedFrame
import kotlinx.coroutines.flow.Flow

@Dao
interface CapturedFrameDao {
    @Query("SELECT * FROM captured_frames WHERE videoId = :videoId ORDER BY timestamp ASC")
    fun getFramesForVideo(videoId: String): Flow<List<CapturedFrame>>

    @Query("SELECT * FROM captured_frames ORDER BY timestamp DESC")
    fun getAllFrames(): Flow<List<CapturedFrame>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFrame(frame: CapturedFrame)

    @Update
    suspend fun updateFrame(frame: CapturedFrame)

    @Query("DELETE FROM captured_frames WHERE id = :id")
    suspend fun deleteFrame(id: Int)

    @Query("DELETE FROM captured_frames WHERE videoId = :videoId")
    suspend fun deleteFramesForVideo(videoId: String)
}
