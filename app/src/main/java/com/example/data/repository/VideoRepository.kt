package com.example.data.repository

import com.example.data.local.CapturedFrameDao
import com.example.data.local.RecentVideoDao
import com.example.data.local.PlaylistDao
import com.example.data.model.CapturedFrame
import com.example.data.model.RecentVideo
import com.example.data.model.RecentPlaylist
import com.example.data.model.PlaylistVideo
import kotlinx.coroutines.flow.Flow
import com.example.data.local.FavoriteDao
import com.example.data.model.FavoriteVideo
import com.example.data.model.FavoritePlaylist

class VideoRepository(
    private val recentVideoDao: RecentVideoDao,
    private val capturedFrameDao: CapturedFrameDao,
    private val playlistDao: PlaylistDao,
    private val favoriteDao: FavoriteDao
) {
    val allRecentVideos: Flow<List<RecentVideo>> = recentVideoDao.getAllRecentVideos()
    val allRecentPlaylists: Flow<List<RecentPlaylist>> = playlistDao.getAllRecentPlaylists()
    val allPlaylistVideos: Flow<List<PlaylistVideo>> = playlistDao.getAllPlaylistVideos()
    val allFrames: Flow<List<CapturedFrame>> = capturedFrameDao.getAllFrames()

    val allFavoriteVideos: Flow<List<FavoriteVideo>> = favoriteDao.getAllFavoriteVideos()
    val allFavoritePlaylists: Flow<List<FavoritePlaylist>> = favoriteDao.getAllFavoritePlaylists()

    fun isVideoFavoriteFlow(videoId: String): Flow<Boolean> = favoriteDao.isVideoFavoriteFlow(videoId)
    suspend fun isVideoFavorite(videoId: String): Boolean = favoriteDao.isVideoFavorite(videoId)
    suspend fun insertFavoriteVideo(video: FavoriteVideo) = favoriteDao.insertFavoriteVideo(video)
    suspend fun deleteFavoriteVideo(videoId: String) = favoriteDao.deleteFavoriteVideo(videoId)

    fun isPlaylistFavoriteFlow(playlistId: String): Flow<Boolean> = favoriteDao.isPlaylistFavoriteFlow(playlistId)
    suspend fun isPlaylistFavorite(playlistId: String): Boolean = favoriteDao.isPlaylistFavorite(playlistId)
    suspend fun insertFavoritePlaylist(playlist: FavoritePlaylist) = favoriteDao.insertFavoritePlaylist(playlist)
    suspend fun deleteFavoritePlaylist(playlistId: String) = favoriteDao.deleteFavoritePlaylist(playlistId)
    suspend fun getFavoritePlaylistById(playlistId: String): FavoritePlaylist? = favoriteDao.getFavoritePlaylistById(playlistId)
    suspend fun clearFavoriteVideos() = favoriteDao.clearFavoriteVideos()

    suspend fun insertPlaylist(playlist: RecentPlaylist) {
        playlistDao.insertPlaylist(playlist)
    }

    suspend fun insertPlaylistVideos(videos: List<PlaylistVideo>) {
        playlistDao.insertPlaylistVideos(videos)
    }

    fun getVideosForPlaylist(playlistId: String): Flow<List<PlaylistVideo>> {
        return playlistDao.getVideosForPlaylist(playlistId)
    }

    suspend fun getPlaylistVideoByVideoId(videoId: String): PlaylistVideo? {
        return playlistDao.getPlaylistVideoByVideoId(videoId)
    }

    suspend fun getPlaylistVideoByVideoAndPlaylistId(videoId: String, playlistId: String): PlaylistVideo? {
        return playlistDao.getPlaylistVideoByVideoAndPlaylistId(videoId, playlistId)
    }

    suspend fun deletePlaylist(playlistId: String) {
        playlistDao.deletePlaylistVideos(playlistId)
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun clearPlaylists() {
        playlistDao.clearPlaylists()
    }

    suspend fun insertRecentVideo(video: RecentVideo) {
        recentVideoDao.insertRecentVideo(video)
    }

    suspend fun getRecentVideoById(videoId: String): RecentVideo? {
        return recentVideoDao.getRecentVideoById(videoId)
    }

    suspend fun getFavoriteVideoById(videoId: String): FavoriteVideo? {
        return favoriteDao.getFavoriteVideoById(videoId)
    }

    suspend fun updateRecentVideoTitle(videoId: String, title: String) {
        recentVideoDao.updateRecentVideoTitle(videoId, title)
    }

    suspend fun updateRecentVideoChannelName(videoId: String, channelName: String) {
        recentVideoDao.updateRecentVideoChannelName(videoId, channelName)
    }

    suspend fun updatePlaylistVideoTitle(videoId: String, title: String) {
        playlistDao.updatePlaylistVideoTitle(videoId, title)
    }

    suspend fun updatePlaylistVideoChannelName(videoId: String, channelName: String) {
        playlistDao.updatePlaylistVideoChannelName(videoId, channelName)
    }

    suspend fun updateFavoriteVideoTitle(videoId: String, title: String) {
        favoriteDao.updateFavoriteVideoTitle(videoId, title)
    }

    suspend fun updateFavoriteVideoChannelName(videoId: String, channelName: String) {
        favoriteDao.updateFavoriteVideoChannelName(videoId, channelName)
    }

    suspend fun deleteRecentVideo(videoId: String) {
        recentVideoDao.deleteRecentVideo(videoId)
    }

    suspend fun clearVideoHistory() {
        recentVideoDao.clearHistory()
    }

    fun getFramesForVideo(videoId: String): Flow<List<CapturedFrame>> {
        return capturedFrameDao.getFramesForVideo(videoId)
    }

    suspend fun insertFrame(frame: CapturedFrame) {
        capturedFrameDao.insertFrame(frame)
    }

    suspend fun updateFrame(frame: CapturedFrame) {
        capturedFrameDao.updateFrame(frame)
    }

    suspend fun deleteFrame(id: Int) {
        capturedFrameDao.deleteFrame(id)
    }

    suspend fun deleteFramesForVideo(videoId: String) {
        capturedFrameDao.deleteFramesForVideo(videoId)
    }
}
