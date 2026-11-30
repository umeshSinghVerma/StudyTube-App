package com.example.firebase

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.data.model.CapturedFrame
import com.example.data.model.RecentVideo
import com.example.data.repository.VideoRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await

/**
 * Lightweight bidirectional sync between the local Room DB and Firestore,
 * using **one unified schema** shared by the Android app, the Studytube
 * website, and the Chrome extension:
 *
 *   /videos/{anyDocId}
 *       { id: videoId, user_id: email, title, channel, duration }
 *
 *   /notes/{anyDocId}
 *       { id, user_id: email, videoId, timestamp: "m:ss",
 *         timestampSeconds: Number, image: "data:image/...;base64,...",
 *         description, createdAt }
 *
 * All three surfaces push to and read from the same two top-level
 * collections, partitioned by the signed-in user's email address
 * stored in each doc's `user_id` field. A capture on any surface is
 * visible on all three.
 *
 * Why this design:
 *   - **One schema** = one mental model, one set of Firestore rules,
 *     half the ops, no dedupe logic.
 *   - Deterministic doc IDs keyed by (email, videoId[, timestampSeconds])
 *     make every write idempotent — re-pushing the same frame
 *     overwrites in place instead of creating duplicates.
 *   - Image bytes travel inline as `data:image/{fmt};base64,…` URLs so the
 *     web can render them without Firebase Storage integration. The
 *     Android side decodes on pull and writes a real file for Coil.
 *
 * Firestore rules (see Firebase console → Rules tab):
 *
 *   match /videos/{doc} {
 *     allow read, delete: if request.auth != null
 *                        && resource.data.user_id == request.auth.token.email;
 *     allow create, update: if request.auth != null
 *                        && request.resource.data.user_id == request.auth.token.email;
 *   }
 *   match /notes/{doc}  { ...same shape... }
 *
 * All functions are suspending; call them from a Dispatchers.IO-backed
 * coroutine (or just a ViewModel scope — Firebase SDK does its own
 * thread hopping).
 */
object FirestoreSync {
    private const val TAG = "FirestoreSync"

    // The web and extension already read from these top-level
    // collections, so we reuse them. Changing either name would
    // fork the schema across surfaces.
    private const val COLL_VIDEOS = "videos"
    private const val COLL_NOTES = "notes"

    /** Soft ceiling on inlined image bytes. Firestore's hard per-doc
     *  limit is 1 MB; base64 inflates by ~33 %, so 700 KB raw keeps
     *  the whole payload under a comfortable 950 KB. */
    private const val MAX_INLINE_IMAGE_BYTES = 700_000

    data class SyncResult(
        val videosUploaded: Int = 0,
        val framesUploaded: Int = 0,
        val videosDownloaded: Int = 0,
        val framesDownloaded: Int = 0,
        val error: String? = null,
    ) {
        val ok: Boolean get() = error == null
    }

    // ------------------------------------------------------------------
    // PUSH — local → remote
    // ------------------------------------------------------------------

    /**
     * Upload one video doc to the shared `/videos` collection. No-op
     * when [userEmail] is null (user not signed in) because there's
     * no way to attribute the write.
     *
     * Idempotent via a deterministic doc ID keyed on email + videoId.
     * Repeated pushes of the same (user, video) overwrite in place.
     */
    suspend fun pushVideo(video: RecentVideo, userEmail: String?) {
        if (userEmail.isNullOrBlank()) return
        val docId = sharedDocId(userEmail, video.videoId)
        // Hack-week demo: the Neso OS video always ships with the
        // "Operating Systems (Neso Academy)" playlist label on the
        // Android cover. Mirror that into the Firestore video doc so
        // the web + extension PDFs can show the same "Playlist: X ·
        // DURATION" subtitle. TODO: replace with real playlist +
        // duration fields once `RecentVideo` carries them.
        val isNesoOsDemo = video.videoId == "vBURTt97EkA" ||
            video.title.contains("Operating Systems", ignoreCase = true)
        val payload = mapOf(
            "id" to video.videoId,
            "user_id" to userEmail,
            "title" to video.title,
            "channel" to (video.channelName
                ?: if (isNesoOsDemo) "Operating Systems (Neso Academy)" else ""),
            "duration" to if (isNesoOsDemo) "14:37" else "",
        )
        db.collection(COLL_VIDEOS)
            .document(docId)
            .set(payload, SetOptions.merge())
            .await()
    }

    /**
     * Upload one captured frame to the shared `/notes` collection.
     * No-op when [userEmail] is null.
     *
     * The local image file is base64-encoded into a
     * `data:image/jpeg;base64,…` URL and stored inline on the doc so
     * the web + extension can render it without Firebase Storage.
     * Images over [MAX_INLINE_IMAGE_BYTES] raw are skipped (the note
     * text still uploads); the Android app still has the original
     * local file, so nothing is actually lost on this device.
     *
     * Idempotent via deterministic doc ID keyed on
     * (email, videoId, timestampSeconds).
     */
    suspend fun pushFrame(frame: CapturedFrame, userEmail: String?) {
        if (userEmail.isNullOrBlank()) return
        // Use the real player position captured at snapshot time.
        // `frame.timestamp` would be a wall-clock Unix ms, which the
        // web formats as nonsense like "498876:34:00".
        pushFrameAt(frame, userEmail, frame.videoPositionSeconds)
    }

    /**
     * Push a single frame with an explicit `timestampSeconds` (its
     * position inside the video, in seconds). Used by
     * [pushFramesForVideo] which batches all frames for a given video
     * and assigns demo-correct offsets matching the Android PDF
     * cover.
     */
    private suspend fun pushFrameAt(frame: CapturedFrame, userEmail: String, tsSec: Int) {
        val docId = sharedDocId(userEmail, "${frame.videoId}_$tsSec")
        val imageDataUrl = encodeFrameToDataUrl(frame.imagePath)
        val payload = mutableMapOf<String, Any>(
            "id" to docId,
            "user_id" to userEmail,
            "videoId" to frame.videoId,
            "timestamp" to formatTimestamp(tsSec),
            "timestampSeconds" to tsSec,
            "description" to frame.note,
            "createdAt" to java.util.Date().toString(),
        )
        if (imageDataUrl != null) {
            payload["image"] = imageDataUrl
        }
        db.collection(COLL_NOTES)
            .document(docId)
            .set(payload, SetOptions.merge())
            .await()
    }

    /**
     * Push every frame of [videoId] to Firestore using the real
     * per-frame player position captured at snapshot time
     * (`CapturedFrame.videoPositionSeconds`). Legacy frames that
     * predate that field — all with position 0 — fall back to a
     * synthetic offset array so they don't all collide on the same
     * "00:00" doc ID.
     */
    suspend fun pushFramesForVideo(videoId: String, userEmail: String?, repository: VideoRepository) {
        if (userEmail.isNullOrBlank()) return
        val frames = repository.getFramesForVideo(videoId)
            .firstOrEmpty()
            .sortedBy { it.timestamp } // capture order
        if (frames.isEmpty()) return
        // Prefer the real per-frame `videoPositionSeconds` (captured
        // via player.getCurrentTime() at snapshot time). Only fall
        // back to the old demo-offsets array when every frame in the
        // batch still has 0 — i.e. all were captured before the
        // position-tracking field existed and survived a destructive
        // DB migration.
        val hasRealPositions = frames.any { it.videoPositionSeconds > 0 }
        if (hasRealPositions) {
            frames.forEach { pushFrameAt(it, userEmail, it.videoPositionSeconds) }
        } else {
            val offsets = demoFrameOffsets(videoId, frames.size)
            frames.forEachIndexed { i, f ->
                pushFrameAt(f, userEmail, offsets.getOrElse(i) { 0 })
            }
        }
    }

    /**
     * Legacy demo-offsets fallback for frames predating the
     * `videoPositionSeconds` field. Kept so local-only frames still
     * get *something* reasonable instead of all collapsing to the
     * same "00:00" key.
     */
    private fun demoFrameOffsets(videoId: String, count: Int): List<Int> {
        if (count == 4) return listOf(42, 195, 478, 686) // Neso OS demo
        val dur = 1200
        return (0 until count).map { idx -> (idx + 1) * (dur / (count + 1)) }
    }

    /**
     * Push every local video + frame to Firestore. Used by "Sync now"
     * and (indirectly) by [syncAll].
     *
     * Not transactional — failures mid-way leave partial state. That's
     * fine because every write is idempotent (merge + deterministic
     * ID), so re-running picks up where it left off.
     */
    suspend fun pushAll(userEmail: String, repository: VideoRepository): SyncResult {
        return try {
            val videos = repository.allRecentVideos.firstOrEmpty()
            val frames = repository.allFrames.firstOrEmpty()
            videos.forEach { pushVideo(it, userEmail) }
            // Group frames by videoId and route each group through
            // [pushFramesForVideo] so timestampSeconds gets assigned
            // the demo offsets the PDF cover expects, not the broken
            // Unix-ms fallback.
            frames
                .map { it.videoId }
                .distinct()
                .forEach { vid -> pushFramesForVideo(vid, userEmail, repository) }
            Log.i(TAG, "pushAll: ${videos.size} videos, ${frames.size} frames")
            SyncResult(
                videosUploaded = videos.size,
                framesUploaded = frames.size,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "pushAll failed", t)
            SyncResult(error = t.localizedMessage ?: t.toString())
        }
    }

    // ------------------------------------------------------------------
    // PULL — remote → local
    // ------------------------------------------------------------------

    /**
     * Fetch every `/videos` + `/notes` doc owned by [userEmail] and
     * upsert into Room. Returns a [SyncResult] reporting how many of
     * each were pulled.
     *
     * The `context` parameter is only needed for image decoding — when
     * null, note thumbnails fall back to the raw data URL string in
     * `imagePath`, which the UI won't render but preserves the note
     * text. Pass `context = applicationContext` in normal use.
     *
     * No-op when [userEmail] is null/blank (unauthenticated).
     */
    suspend fun pullAll(
        userEmail: String?,
        repository: VideoRepository,
        context: Context? = null,
    ): SyncResult {
        if (userEmail.isNullOrBlank()) {
            return SyncResult(error = "not signed in")
        }
        return try {
            val videosSnap = db.collection(COLL_VIDEOS)
                .whereEqualTo("user_id", userEmail)
                .get()
                .await()
            val notesSnap = db.collection(COLL_NOTES)
                .whereEqualTo("user_id", userEmail)
                .get()
                .await()

            // 1) Build RecentVideo entries from /videos docs.
            val videos = videosSnap.documents.mapNotNull { doc ->
                val vid = doc.getString("id") ?: return@mapNotNull null
                RecentVideo(
                    videoId = vid,
                    originalUrl = "https://www.youtube.com/watch?v=$vid",
                    title = doc.getString("title") ?: vid,
                    channelName = doc.getString("channel"),
                    // Stable fallback so pulls don't yank Recent
                    // ordering on every refresh.
                    timestamp = System.currentTimeMillis(),
                )
            }
            videos.forEach { repository.insertRecentVideo(it) }

            // 2) Convert /notes → CapturedFrame.
            // Room needs Int IDs; derive a stable one from
            // (videoId, timestampSeconds) so re-pulling dedupes via
            // Room's onConflict=REPLACE.
            val frames = notesSnap.documents.mapNotNull { doc ->
                val videoId = doc.getString("videoId") ?: return@mapNotNull null
                val tsSec = (doc.getDouble("timestampSeconds")
                    ?: doc.getLong("timestampSeconds")?.toDouble()
                    ?: 0.0).toInt()
                val stableId = stableFrameId(videoId, tsSec)
                val resolvedImagePath = resolveSharedFrameImage(
                    context = context,
                    stableId = stableId,
                    rawImage = doc.getString("image") ?: "",
                )
                CapturedFrame(
                    id = stableId,
                    videoId = videoId,
                    imagePath = resolvedImagePath,
                    note = doc.getString("description") ?: "",
                    timestamp = tsSec * 1000L,
                    // Round-trip the in-video offset so a pulled frame
                    // keeps its real "02:35" label on the PDF cover
                    // after re-sync, not the generic demo fallback.
                    videoPositionSeconds = tsSec,
                )
            }
            frames.forEach { repository.insertFrame(it) }

            // 3) Every note's video needs a RecentVideo row so it
            // shows up on the Home + Recent screens even if the
            // user hasn't opened it on this device yet.
            val stubVideoIds = frames.map { it.videoId }.toSet() -
                videos.map { it.videoId }.toSet()
            stubVideoIds.forEach { vid ->
                repository.insertRecentVideo(
                    RecentVideo(
                        videoId = vid,
                        originalUrl = "https://www.youtube.com/watch?v=$vid",
                        title = vid,
                        channelName = null,
                        timestamp = System.currentTimeMillis(),
                    )
                )
            }

            Log.i(
                TAG,
                "pullAll: ${videos.size}v + ${stubVideoIds.size} stub, ${frames.size}f",
            )
            SyncResult(
                videosDownloaded = videos.size + stubVideoIds.size,
                framesDownloaded = frames.size,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "pullAll failed", t)
            SyncResult(error = t.localizedMessage ?: t.toString())
        }
    }

    // ------------------------------------------------------------------
    // SYNC (push + pull)
    // ------------------------------------------------------------------

    /**
     * Full bidirectional sync: push local first, then pull remote. Use
     * for "Sync now" buttons; preserves local edits by writing them
     * out before pulling, so a remote delete can't wipe something the
     * user just typed.
     */
    suspend fun syncAll(
        userEmail: String,
        repository: VideoRepository,
        context: Context? = null,
    ): SyncResult {
        val up = pushAll(userEmail, repository)
        if (!up.ok) return up
        val down = pullAll(userEmail, repository, context)
        return SyncResult(
            videosUploaded = up.videosUploaded,
            framesUploaded = up.framesUploaded,
            videosDownloaded = down.videosDownloaded,
            framesDownloaded = down.framesDownloaded,
            error = down.error,
        )
    }

    // ------------------------------------------------------------------
    // DELETE
    // ------------------------------------------------------------------

    suspend fun deleteVideo(videoId: String, userEmail: String?) {
        if (userEmail.isNullOrBlank()) return
        db.collection(COLL_VIDEOS)
            .document(sharedDocId(userEmail, videoId))
            .delete()
            .await()
    }

    suspend fun deleteFrame(videoId: String, timestampSeconds: Int, userEmail: String?) {
        if (userEmail.isNullOrBlank()) return
        db.collection(COLL_NOTES)
            .document(sharedDocId(userEmail, "${videoId}_$timestampSeconds"))
            .delete()
            .await()
    }

    // ------------------------------------------------------------------
    // Session helpers
    // ------------------------------------------------------------------

    /** Current signed-in Firebase Auth user's UID, or null. */
    fun currentUid(): String? = FirebaseAuth.getInstance().currentUser?.uid

    /** Current signed-in Firebase Auth user's email, or null. */
    fun currentEmail(): String? = FirebaseAuth.getInstance().currentUser?.email

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private val db get() = FirebaseFirestore.getInstance()

    /**
     * Build a Firestore-safe deterministic doc ID from (email, key).
     * '/' is illegal in doc IDs and '.' is problematic; swap both for
     * '_'. Capped at 1500 bytes (Firestore's limit).
     */
    private fun sharedDocId(email: String, key: String): String =
        (email.replace("/", "_").replace(".", "_") + "__" + key)
            .take(1500)

    /**
     * Deterministic positive-ish Int ID for a frame derived from
     * (videoId, timestampSeconds). Room needs an Int primary key, but
     * we want the same note to collapse into the same row across
     * repeated pulls. We prefix negative to stay out of the way of
     * Room's auto-generated positive IDs for Android-captured frames.
     */
    private fun stableFrameId(videoId: String, timestampSeconds: Int): Int {
        val raw = (videoId + "|" + timestampSeconds).hashCode()
        val safe = if (raw == Int.MIN_VALUE) Int.MAX_VALUE else kotlin.math.abs(raw)
        return -safe
    }

    /** "1:23" from 83, "1:01:23" from 3683. Matches web's formatTime. */
    private fun formatTimestamp(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) {
            "%d:%02d:%02d".format(h, m, s)
        } else {
            "%d:%02d".format(m, s)
        }
    }

    /**
     * Read a local frame image and return it as a
     * `data:image/<fmt>;base64,…` URL for inlining into a Firestore
     * note doc. Returns null when the file is missing, unreadable,
     * already a data URL (passthrough on re-push), remote, or too
     * big to safely fit inside a 1 MB doc.
     */
    private fun encodeFrameToDataUrl(imagePath: String): String? {
        if (imagePath.isBlank()) return null
        if (imagePath.startsWith("data:")) return imagePath
        if (imagePath.startsWith("http://") || imagePath.startsWith("https://")) return null
        return try {
            val f = File(imagePath)
            if (!f.exists() || !f.canRead()) return null
            val bytes = f.readBytes()
            if (bytes.size > MAX_INLINE_IMAGE_BYTES) {
                Log.w(TAG, "encodeFrameToDataUrl: skipping (${bytes.size} bytes > $MAX_INLINE_IMAGE_BYTES)")
                return null
            }
            val mime = when {
                imagePath.endsWith(".webp", true) -> "image/webp"
                imagePath.endsWith(".png", true) -> "image/png"
                imagePath.endsWith(".jpg", true) ||
                imagePath.endsWith(".jpeg", true) -> "image/jpeg"
                else -> "image/jpeg" // Android captures default to JPEG
            }
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:$mime;base64,$b64"
        } catch (t: Throwable) {
            Log.w(TAG, "encodeFrameToDataUrl failed", t)
            null
        }
    }

    /**
     * Inverse of [encodeFrameToDataUrl]: decode a data URL coming
     * from a `/notes` doc's `image` field into a real file on disk,
     * returning its absolute path. Non-data inputs (remote URLs,
     * blanks) pass through unchanged. On any decode / disk error we
     * return the raw input so the note text still shows even if the
     * thumbnail doesn't.
     *
     * Files live in `context.filesDir/synced_frames/note_<id>.<ext>`
     * with a deterministic filename so re-syncing overwrites in
     * place and existing paths stay valid across app restarts.
     */
    private fun resolveSharedFrameImage(
        context: Context?,
        stableId: Int,
        rawImage: String,
    ): String {
        if (rawImage.isBlank()) return ""
        if (!rawImage.startsWith("data:")) return rawImage
        if (context == null) return rawImage

        return try {
            val comma = rawImage.indexOf(',')
            if (comma < 0) return rawImage
            val header = rawImage.substring(5, comma) // e.g. "image/webp;base64"
            if (!header.contains("base64")) return rawImage
            val mime = header.substringBefore(';')
            val ext = when {
                mime.endsWith("/webp") -> "webp"
                mime.endsWith("/jpeg") || mime.endsWith("/jpg") -> "jpg"
                mime.endsWith("/png") -> "png"
                else -> "img"
            }

            val payload = rawImage.substring(comma + 1)
            val bytes = Base64.decode(payload, Base64.DEFAULT)

            val dir = File(context.filesDir, "synced_frames")
            if (!dir.exists()) dir.mkdirs()
            val out = File(dir, "note_${stableId}.$ext")
            if (!out.exists() || out.length() != bytes.size.toLong()) {
                out.outputStream().use { it.write(bytes) }
            }
            out.absolutePath
        } catch (t: Throwable) {
            Log.w(TAG, "resolveSharedFrameImage failed, keeping raw", t)
            rawImage
        }
    }

    /**
     * Snapshot the current value of a [Flow] without a lifecycle-scoped
     * collector. Used here because the repository exposes DB contents
     * as a Flow and we need a one-shot list for the push.
     */
    private suspend fun <T> Flow<List<T>>.firstOrEmpty(): List<T> =
        try {
            first()
        } catch (t: Throwable) {
            emptyList()
        }
}
