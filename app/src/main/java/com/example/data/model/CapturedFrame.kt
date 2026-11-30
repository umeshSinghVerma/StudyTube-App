package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One captured frame of a YouTube video.
 *
 * @property timestamp            Wall-clock capture time (ms since epoch).
 *                                Used for sorting by capture order on the
 *                                Home screen.
 * @property videoPositionSeconds Position within the video at the moment
 *                                of capture, in seconds (floored). This
 *                                is what gets rendered as "02:35" on the
 *                                PDF cover and pushed to Firestore as
 *                                `timestampSeconds`. Pulled from the
 *                                WebView via `player.getCurrentTime()`
 *                                at capture time; 0 when unknown.
 */
@Entity(tableName = "captured_frames")
data class CapturedFrame(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val videoId: String,
    val imagePath: String,
    val note: String,
    val timestamp: Long = System.currentTimeMillis(),
    val videoPositionSeconds: Int = 0,
)
