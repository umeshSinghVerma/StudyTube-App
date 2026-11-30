package com.example.firebase

import android.app.Application
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Application entry for StudyTube.
 *
 * Responsibilities:
 *   1. Initialize [FirebaseApp] eagerly from google-services.json.
 *   2. Install the correct App Check provider:
 *        - Debug builds  → DebugAppCheckProviderFactory
 *        - Release builds → PlayIntegrityAppCheckProviderFactory
 *   3. Nothing else. Room DB, Hybrid AI, and view-models are still lazy
 *      so app startup stays fast.
 *
 * App Check must be installed BEFORE any Firebase service (including
 * Firebase AI Logic) is used — otherwise the first request races with
 * the provider and gets rejected. That's why this lives in the
 * Application class instead of MainActivity.onCreate.
 *
 * DEBUG TOKEN FLOW (for hackathon judges / developers):
 *   On first debug launch, the Firebase SDK generates a UUID debug
 *   token and logs it to logcat as:
 *       D/FirebaseAppCheck: Enter this debug secret into the Firebase
 *       Console for your project: <UUID>
 *   Copy that UUID → Firebase Console → App Check → Apps → this app →
 *   Add debug token. From then on this install is authenticated.
 *   The web + extension use a DIFFERENT pinned debug token registered
 *   separately; they don't share the Android one.
 */
class StudyTubeApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        initFirebase()
    }

    private fun initFirebase() {
        try {
            // Initialize from google-services.json. Safe to call even
            // when the file is missing — [initializeApp] will log and
            // return null; we short-circuit App Check in that case so
            // the app still runs (just without AI).
            val app = FirebaseApp.initializeApp(this)
            if (app == null) {
                Log.w(
                    TAG,
                    "FirebaseApp.initializeApp returned null — google-services.json is " +
                        "probably missing. Drop it at app/google-services.json and rebuild."
                )
                return
            }

            val appCheck = FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                // Debug builds: pin a stable UUID as the App Check
                // debug token BEFORE installing the provider factory.
                // See [pinDebugAppCheckToken] for the full rationale,
                // but TL;DR: without this, every fresh install / clear-
                // data / new device = brand new UUID that nobody has
                // registered in Firebase Console → App Check rejects
                // every AI Logic call. With this, one UUID is baked
                // into the debug APK and we register it once forever.
                pinDebugAppCheckToken(app)
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.i(
                    TAG,
                    "App Check: installed DebugAppCheckProviderFactory " +
                        "(pinned token=$DEBUG_APP_CHECK_TOKEN)",
                )
            } else {
                // Release builds: Play Integrity attests to Firebase
                // that this APK is a legitimate install off the Play
                // Store. No user action required.
                appCheck.installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
                )
                Log.i(TAG, "App Check: installed PlayIntegrityAppCheckProviderFactory")
            }

            Log.i(TAG, "Firebase initialized — project: ${app.options.projectId}")
        } catch (t: Throwable) {
            // Never crash the app over Firebase init — the non-AI side
            // (video capture, notes, PDF export) stays fully functional.
            Log.e(TAG, "Firebase init failed; AI features will be disabled", t)
        }
    }

    /**
     * Force the Firebase App Check Debug provider to use our pinned
     * [DEBUG_APP_CHECK_TOKEN] instead of generating a new random UUID
     * on first launch.
     *
     * Firebase's debug provider stores its secret in a SharedPreferences
     * file whose name is `com.google.firebase.appcheck.debug.store.<persistenceKey>`
     * where `persistenceKey` is `firebaseApp.getPersistenceKey()` —
     * NOT the literal string "[DEFAULT]". For the default app this
     * is a base64-url-safe hash of `name + apiKey`, so it looks
     * something like "jHxWP4WRVCCJvUxGVrZ4RsF9mDc" and is stable
     * across installs of the same app.
     *
     * The storage key inside that file is
     * `com.google.firebase.appcheck.debug.DEBUG_SECRET` (verified
     * against firebase-appcheck-debug 19.2.0 sources).
     *
     * Writing our pinned UUID to that location BEFORE the factory
     * initializes makes the factory pick it up instead of generating
     * a fresh one. Net effect: every debug install of this APK, on
     * any device, uses the same token. Register it once in Firebase
     * Console → App Check → Manage debug tokens and you're done
     * forever (for debug builds).
     *
     * Safe operation — this only runs in [BuildConfig.DEBUG] builds.
     * Release APKs use [PlayIntegrityAppCheckProviderFactory] and
     * never touch this SharedPreferences file.
     */
    private fun pinDebugAppCheckToken(firebaseApp: FirebaseApp) {
        try {
            // Ask Firebase for the SAME persistenceKey the SDK will
            // use internally — this is the only way to guarantee we
            // write to the right SharedPreferences file.
            val persistenceKey = firebaseApp.persistenceKey
            val prefsName = "com.google.firebase.appcheck.debug.store.$persistenceKey"
            val key = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
            val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
            val before = prefs.getString(key, null)
            if (before == DEBUG_APP_CHECK_TOKEN) {
                Log.d(
                    TAG,
                    "App Check debug token already pinned (persistenceKey=$persistenceKey)",
                )
                return
            }
            // IMPORTANT: use `commit()` (sync) not `apply()` (async).
            // DebugAppCheckProviderFactory reads this file lazily when
            // minting its first token. If we return before the write
            // actually flushes to disk, the factory sees the old (or
            // null) value, generates a brand new UUID, and all our
            // pinning effort is wasted.
            val committed = prefs.edit().putString(key, DEBUG_APP_CHECK_TOKEN).commit()
            val after = prefs.getString(key, null)
            Log.i(
                TAG,
                "App Check: pinned debug token — persistenceKey=$persistenceKey " +
                    "before=${before ?: "none"} after=${after ?: "none"} " +
                    "commitSuccess=$committed prefsFile=$prefsName.xml",
            )
            if (after != DEBUG_APP_CHECK_TOKEN) {
                Log.w(
                    TAG,
                    "App Check: pin failed — stored value doesn't match target. " +
                        "The SDK may use a different SharedPreferences layout on " +
                        "firebase-appcheck-debug >= 20.x.",
                )
            }
        } catch (t: Throwable) {
            // If the SharedPreferences layout changed in a future SDK
            // version we don't want to crash — the factory will just
            // fall back to generating a UUID, which gets logged by the
            // SDK itself and can be registered manually.
            Log.w(TAG, "Could not pin App Check debug token — SDK may have changed", t)
        }
    }

    companion object {
        private const val TAG = "StudyTubeApp"

        /**
         * Stable App Check debug token for every debug build of this
         * app on every device. Register ONCE in:
         *   Firebase Console → Project `study-kit-8184c` → App Check
         *     → Apps → StudyTube Android → ⋮ → Manage debug tokens
         *     → Add debug token → paste this exact UUID
         *
         * Only used in debug builds (see [BuildConfig.DEBUG] gate in
         * [initFirebase]). Release builds attest via Play Integrity.
         *
         * Safe to commit to source control — debug tokens only grant
         * access when the server-side enforcement is deliberately
         * relaxed for your specific debug-token list.
         */
        const val DEBUG_APP_CHECK_TOKEN = "1b120156-df72-4308-af6b-704318e33304"
    }
}
