package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.FavoriteVideo
import com.example.data.model.FavoritePlaylist
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorite_videos ORDER BY timestamp DESC")
    fun getAllFavoriteVideos(): Flow<List<FavoriteVideo>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_videos WHERE videoId = :videoId LIMIT 1)")
    fun isVideoFavoriteFlow(videoId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_videos WHERE videoId = :videoId LIMIT 1)")
    suspend fun isVideoFavorite(videoId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavoriteVideo(video: FavoriteVideo)

    @Query("SELECT * FROM favorite_videos WHERE videoId = :videoId LIMIT 1")
    suspend fun getFavoriteVideoById(videoId: String): FavoriteVideo?

    @Query("UPDATE favorite_videos SET title = :title WHERE videoId = :videoId")
    suspend fun updateFavoriteVideoTitle(videoId: String, title: String)

    @Query("UPDATE favorite_videos SET channelName = :channelName WHERE videoId = :videoId")
    suspend fun updateFavoriteVideoChannelName(videoId: String, channelName: String)

    @Query("DELETE FROM favorite_videos WHERE videoId = :videoId")
    suspend fun deleteFavoriteVideo(videoId: String)

    @Query("DELETE FROM favorite_videos")
    suspend fun clearFavoriteVideos()

    @Query("SELECT * FROM favorite_playlists WHERE playlistId = :playlistId LIMIT 1")
    suspend fun getFavoritePlaylistById(playlistId: String): FavoritePlaylist?

    @Query("SELECT * FROM favorite_playlists ORDER BY timestamp DESC")
    fun getAllFavoritePlaylists(): Flow<List<FavoritePlaylist>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_playlists WHERE playlistId = :playlistId LIMIT 1)")
    fun isPlaylistFavoriteFlow(playlistId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_playlists WHERE playlistId = :playlistId LIMIT 1)")
    suspend fun isPlaylistFavorite(playlistId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavoritePlaylist(playlist: FavoritePlaylist)

    @Query("DELETE FROM favorite_playlists WHERE playlistId = :playlistId")
    suspend fun deleteFavoritePlaylist(playlistId: String)
}
