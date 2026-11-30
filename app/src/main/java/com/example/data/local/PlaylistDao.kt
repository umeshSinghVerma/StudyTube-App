package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.PlaylistVideo
import com.example.data.model.RecentPlaylist
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM recent_playlists ORDER BY timestamp DESC")
    fun getAllRecentPlaylists(): Flow<List<RecentPlaylist>>

    @Query("SELECT * FROM playlist_videos ORDER BY position ASC")
    fun getAllPlaylistVideos(): Flow<List<PlaylistVideo>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: RecentPlaylist)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistVideos(videos: List<PlaylistVideo>)

    @Query("UPDATE playlist_videos SET title = :title WHERE videoId = :videoId")
    suspend fun updatePlaylistVideoTitle(videoId: String, title: String)

    @Query("UPDATE playlist_videos SET channelName = :channelName WHERE videoId = :videoId")
    suspend fun updatePlaylistVideoChannelName(videoId: String, channelName: String)

    @Query("SELECT * FROM playlist_videos WHERE playlistId = :playlistId ORDER BY position ASC")
    fun getVideosForPlaylist(playlistId: String): Flow<List<PlaylistVideo>>

    @Query("SELECT * FROM playlist_videos WHERE videoId = :videoId LIMIT 1")
    suspend fun getPlaylistVideoByVideoId(videoId: String): PlaylistVideo?

    @Query("SELECT * FROM playlist_videos WHERE videoId = :videoId AND playlistId = :playlistId LIMIT 1")
    suspend fun getPlaylistVideoByVideoAndPlaylistId(videoId: String, playlistId: String): PlaylistVideo?

    @Query("DELETE FROM recent_playlists WHERE playlistId = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId")
    suspend fun deletePlaylistVideos(playlistId: String)

    @Query("DELETE FROM recent_playlists")
    suspend fun clearPlaylists()
}
