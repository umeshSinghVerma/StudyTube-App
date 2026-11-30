package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.CapturedFrame
import com.example.data.model.RecentVideo
import com.example.data.model.RecentPlaylist
import com.example.data.model.PlaylistVideo
import com.example.data.model.FavoriteVideo
import com.example.data.model.FavoritePlaylist

// Bumped to 5 after adding `videoPositionSeconds` to CapturedFrame.
// `fallbackToDestructiveMigration()` below means existing local
// captures get wiped on upgrade — fine pre-release, user re-captures
// to populate real positions.
@Database(entities = [RecentVideo::class, CapturedFrame::class, RecentPlaylist::class, PlaylistVideo::class, FavoriteVideo::class, FavoritePlaylist::class], version = 5, exportSchema = false)
abstract class NoteBookDatabase : RoomDatabase() {
    abstract fun recentVideoDao(): RecentVideoDao
    abstract fun capturedFrameDao(): CapturedFrameDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun favoriteDao(): FavoriteDao

    companion object {
        @Volatile
        private var INSTANCE: NoteBookDatabase? = null

        fun getDatabase(context: Context): NoteBookDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    NoteBookDatabase::class.java,
                    "notebook_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
