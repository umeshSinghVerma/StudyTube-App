# StudyTube Android — Hybrid AI Setup

One-time setup for the Firebase AI Logic hybrid inference integration
that was added for the `#BuildHybridAI 2026` hackathon. After these
steps, the Chat tab inside the player screen will route through
on-device Gemini Nano (via AICore, on Android 15 QPR2+ devices) and
fall back to Firebase AI Logic cloud everywhere else.

The app will still build, launch, and let you capture frames + export
PDFs without doing any of this — the AI features gracefully no-op. You
only need to do this to get the Chat tab working.

---

## 1. Register the Android app on the Firebase console

The web + extension already live in Firebase project **`study-kit-8184c`**.
We need to register an Android app in that same project.

1. Open [https://console.firebase.google.com/project/study-kit-8184c/overview](https://console.firebase.google.com/project/study-kit-8184c/overview).
2. Click the **Add app** button → choose **Android**.
3. Enter package name: **`com.aistudio.notebook.bjpvxa`** (this is the
   `applicationId` in `app/build.gradle.kts` — don't change it; it's
   what matches Firebase's registration).
4. (Optional) Add a debug SHA-1 if you want Google Sign-In later.
   Get yours via:
   ```sh
   keytool -list -v \
       -keystore ~/.android/debug.keystore \
       -alias androiddebugkey \
       -storepass android -keypass android
   ```
5. Click **Register**.

## 2. Download `google-services.json`

On the same Firebase console screen:

1. Download the generated `google-services.json`.
2. Put it at **`StudyTube-App/app/google-services.json`**. (Not
   `src/main/`, not the root — the `app/` directory.)
3. It's gitignored — don't commit it.

Rebuild. The Google Services Gradle plugin will pick it up
automatically. Without this file, `StudyTubeApplication.initFirebase`
logs a warning and the Chat tab just displays its empty state.

## 3. Enable App Check — debug token

Debug builds use `DebugAppCheckProviderFactory`. The first time you
run the app on a device/emulator, logcat prints:

```
D/FirebaseAppCheck: Enter this debug secret into the Firebase Console
for your project: <UUID>
```

1. Copy that UUID.
2. Open the Firebase console → **App Check** → **Apps** → the Android
   app you just registered → **⋮** menu → **Manage debug tokens** →
   **Add debug token**.
3. Paste the UUID, give it a name like "Local dev" or "Emulator".
4. Click **Save**. The token activates immediately; no rebuild needed.

From then on, that install authenticates against App Check and
Firebase AI Logic will accept its requests.

## 4. Enable Firebase AI Logic in the project

1. Firebase console → **Build** → **AI Logic**.
2. Choose **Google AI** backend (the one powered by Gemini).
3. Accept the terms. No pricing concerns on the free tier for
   hackathon traffic levels.

## 5. (Optional) Release builds

Release builds use `PlayIntegrityAppCheckProviderFactory` instead of
the debug provider. For that to work:

1. Firebase console → App Check → **Apps** → your Android app →
   **Register** → enable **Play Integrity**.
2. Add your release-signing SHA-256 to Play Console → App Signing.
3. No code change needed — `StudyTubeApplication` picks the right
   provider based on `BuildConfig.DEBUG`.

For the hackathon submission you can skip this; debug tokens are fine.

---

## What ships out of the box

All added in this pass:

| Where | What |
|---|---|
| `app/build.gradle.kts` | `firebase-appcheck-playintegrity`, `firebase-appcheck-debug`, `firebase-auth` added |
| `gradle/libs.versions.toml` | matching library aliases |
| `app/src/main/AndroidManifest.xml` | `android:name=".firebase.StudyTubeApplication"` |
| `firebase/StudyTubeApplication.kt` | Firebase init + App Check provider install |
| `firebase/HybridAI.kt` | Hybrid AI wrapper: `hybridGenerate`, `hybridGenerateStream`, source badging |
| `ui/HybridChatScreen.kt` | Chat UI — streaming bubbles, `@noteN` mentions, on-device/cloud badge |
| `ui/NoteBookApp.kt` | New "Chat" tab in the player, between "Notes" and "Videos" |
| Rebrand | "NoteBook" → "StudyTube" everywhere a user can see (strings, dialogs, PDF cover, PDF footer) |

What DIDN'T change (on purpose):

- `applicationId` stays `com.aistudio.notebook.bjpvxa` — matches the
  Play Store listing and the Firebase registration you're about to
  create. Renaming would require re-registering and migrating installs.
- Internal class/file names (`NoteBookApp`, `NoteBookDatabase`, Room
  table names, SharedPrefs key `notebook_prefs`) — users never see
  these, and renaming the Room DB would require a destructive
  migration that wipes existing captures.
- Google Sign-In is NOT wired yet — the `firebase-auth` dep is ready,
  but the UI flow and Firestore-user link are post-hackathon work.

---

## Demo flow for judges

1. Launch StudyTube → share a YouTube video to it from any app.
2. Watch, capture a few frames with notes.
3. Tap the **Chat** tab under the video.
4. Type: `summarize this video and @note1` → model streams back a
   summary grounded in the actual note text you captured.
5. Watch logcat: `StudyTubeHybridAI` tag prints `source=ON_DEVICE`
   when Nano handles it, `source=CLOUD` when Firebase AI Logic does.
6. Tap **Export PDF** → the entire capture set exports with the new
   StudyTube wordmark (red "Tube" accent) on the cover.

---

## Troubleshooting

- **"Firebase init failed; AI features will be disabled"** in logcat →
  `google-services.json` is missing. See step 2.
- **"PERMISSION_DENIED" from App Check** → debug token not registered
  on Firebase console. See step 3.
- **"Model not found: gemini-2.5-flash"** → update
  `DEFAULT_CLOUD_MODEL` in `HybridAI.kt` to a model your Firebase AI
  Logic project has access to.
- **Chat tab only produces cloud responses, never on-device** → you're
  on a pre-Android-15-QPR2 device or an emulator without AICore. This
  is expected; hybrid inference transparently falls back to cloud.
