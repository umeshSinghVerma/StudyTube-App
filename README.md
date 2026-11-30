# StudyTube — Android

An offline-first study companion for YouTube learners. Share a video →
watch in a distraction-free player → capture frames with notes → chat
with a hybrid on-device/cloud AI assistant about the content → export
everything as a PDF study guide.

Part of the three-surface **StudyTube** project built for the
`#BuildHybridAI 2026` hackathon alongside a Next.js web app and a
Chrome extension. All three surfaces use the same Firebase backend
(project `study-kit-8184c`).

| Surface | Repo path |
|---|---|
| Web app | [`../Studytube/`](../Studytube/) |
| Chrome extension | [`../Studytube-Extension/`](../Studytube-Extension/) |
| **Android app** | **this directory** |

---

## Features

- 🎥 Receive shared YouTube links from any app
- 🖤 Distraction-free dark-themed player
- 📸 Capture any frame with a single tap
- 📝 Add timestamped study notes against each capture
- 💬 Hybrid-AI chat tab — on-device Gemini Nano on Android 15 QPR2+ with
  AICore, Firebase AI Logic cloud fallback everywhere else
- 📄 Export captures + notes as a formatted PDF study guide
- ☁️ Optional sync to Firestore (same account as the web + extension)

## Requirements

- Android Studio Ladybug or newer
- JDK 17
- Android SDK 36 (compileSdk) / min API 24 (Android 7.0+)
- A Firebase project ([console.firebase.google.com](https://console.firebase.google.com))

## Quick start

```bash
git clone <this-repo>
cd StudyTube-App

# 1. Secrets — fill in real values
cp .env.example .env
# edit .env, see sections below for how to get each key

# 2. Firebase — download YOUR project's google-services.json
#    (see "Firebase setup" below) and place at:
#    app/google-services.json

# 3. Build
./gradlew assembleDebug
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Firebase setup

Required for the Chat tab (Firebase AI Logic) and Firestore sync.
Without it, the app still builds and runs — the AI features just no-op.

### 1. Create / pick a Firebase project

If you're a **judge** or just want to run the hackathon build against
our project, skip to step 2 — the committed source already points at
project `study-kit-8184c`.

If you're **forking**, create a new project at
[console.firebase.google.com](https://console.firebase.google.com) and
then:

1. Firebase Console → **Add app** → **Android**
2. Package name: `com.aistudio.notebook.bjpvxa` (don't change — this is
   the `applicationId` in `app/build.gradle.kts`)
3. (Optional) Add your debug SHA-1 for Google Sign-In:
   ```sh
   keytool -list -v \
     -keystore ~/.android/debug.keystore \
     -alias androiddebugkey -storepass android -keypass android
   ```

### 2. Download `google-services.json`

- Firebase Console → Project settings → Your apps → Android → download
- Place at **`app/google-services.json`** (NOT `src/main/`, NOT project
  root — must be `app/`)
- It's **gitignored on purpose** — commits of `google-services.json`
  tie the repo to a specific Firebase project

### 3. Enable Firebase AI Logic

- Firebase Console → **Build** → **AI Logic**
- Choose **Google AI** backend
- Accept terms (free tier works for hackathon traffic)

### 4. Register the debug App Check token

Debug builds authenticate against Firebase via the App Check debug
provider using a **pinned token** baked into the APK (see
`StudyTubeApplication.kt`). Register it once:

- Firebase Console → **App Check** → **Apps** → your Android app →
  **⋮** → **Manage debug tokens** → **Add debug token**
- Name: `StudyTube Android dev`
- Token: `1b120156-df72-4308-af6b-704318e33304`

Why pinned: without this, every clean install / `clear data` / new
device generates a brand-new UUID that nobody has registered, and
every AI request gets rejected. Pinning to one token = one-time
registration forever.

> **Note on the pinned debug token above**: it's committed to source
> because debug tokens only grant access to Firebase projects that have
> explicitly allow-listed them — it is NOT a secret and cannot be used
> to attack any Firebase project the user hasn't opted into. Hackathon
> rules explicitly permit debug tokens for submission builds.

---

## Environment variables (`.env`)

The Secrets Gradle Plugin reads `.env` at build time and injects every
entry into `com.example.BuildConfig.<KEY>`. Values are compiled into
the APK, so this is only suitable for **public-by-design** identifiers
like API keys scoped to the application, not actual server secrets.

| Key | Required? | Where to get it |
|---|---|---|
| `YOUTUBE_API_KEY` | Yes (search + metadata) | Google Cloud Console → APIs & Services → enable YouTube Data API v3 → Credentials → Create API key → **restrict** to Android apps + your package + SHA-1 |
| `GEMINI_API_KEY` | No (legacy — Firebase AI Logic is preferred) | ai.google.dev — only needed for direct Gemini REST calls |
| `GOOGLE_SIGN_IN_CLIENT_ID` | Yes (for Google Sign-In) | Firebase Console → Authentication → Sign-in method → Google → Web SDK configuration |

**Always restrict API keys**. An unrestricted YouTube key extracted
from a published APK will drain your quota within hours.

---

## Release build / Play Store submission

### 1. Generate an upload keystore (one-time, forever)

**THIS KEY IS IRREPLACEABLE**. Lose it and you lose the ability to
update your Play Store listing — Google will not re-sign. Back it up
in a password manager (1Password, Bitwarden) immediately after
generating.

```sh
keytool -genkey -v \
  -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```

Store the resulting `my-upload-key.jks` OUTSIDE the repo. The
`.gitignore` blocks `*.jks` / `*.keystore` as a safety net — but
treating the keystore like a secret is on you.

### 2. Set signing env vars

The `signingConfigs.release` block in `app/build.gradle.kts` reads:

```kotlin
storeFile     = file(System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks")
storePassword = System.getenv("STORE_PASSWORD")
keyAlias      = "upload"
keyPassword   = System.getenv("KEY_PASSWORD")
```

Set them before building:

```sh
export KEYSTORE_PATH=/absolute/path/to/my-upload-key.jks
export STORE_PASSWORD='your-store-password'
export KEY_PASSWORD='your-key-password'
```

Or stash them in your shell config (`~/.zshrc`, `~/.bashrc`).

### 3. Build a release AAB for Play Store

```sh
./gradlew bundleRelease
```

Output: `app/build/outputs/bundle/release/app-release.aab`

Upload this .aab to the Play Console. Google Play's new App Signing
automatically re-signs it with the final production key before
distribution.

### 4. Register the release signing SHA for App Check Play Integrity

Release builds use `PlayIntegrityAppCheckProviderFactory` instead of
the debug provider:

1. Play Console → App signing → copy the **SHA-256** fingerprint
2. Firebase Console → App Check → Apps → your Android app →
   **Register** → **Play Integrity** → paste the SHA
3. Add the same SHA-1 to Firebase Console → Project settings → Your
   apps → Android → SHA-1 (so Google Sign-In also works in release)

### 5. Bump version for every Play Store upload

In `app/build.gradle.kts`:
```kotlin
defaultConfig {
  versionCode = 2   // must strictly increase, integer
  versionName = "1.1"  // user-visible, free-form
}
```

---

## Testing the AI features

1. Launch the app → share any YouTube video to it from another app
2. Watch, capture a few frames with notes attached
3. Tap the **Chat** tab under the video
4. Try: `summarize this video and @note1 @note2`
5. Watch logcat for the `StudyTubeHybridAI` tag:
   - `source=ON_DEVICE` → Gemini Nano via AICore (Android 15 QPR2+ with
     supported hardware)
   - `source=CLOUD` → Firebase AI Logic (everything else)
6. Export the capture set via the **Export PDF** button

---

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `StudyTubeApp: Firebase init failed; AI features disabled` | `app/google-services.json` is missing — see Firebase setup §2 |
| `PERMISSION_DENIED` from App Check on every AI call | Debug token not registered on Firebase Console — see §4 |
| `BUILD FAILED: Keystore file not found` | `KEYSTORE_PATH` env var unset or wrong path — see release §2 |
| `BuildConfig.YOUTUBE_API_KEY` is the literal string `YOUR_YOUTUBE_API_KEY` | You never created `.env` and the plugin fell back to `.env.example`. Copy `.env.example` → `.env` and fill in real values |
| Chat tab only ever shows `source=CLOUD` | Device is pre-Android-15-QPR2 or lacks AICore — expected, cloud fallback is correct behavior |
| `BUILD FAILED: Google Services plugin requires google-services.json` | Place the file at `app/google-services.json` — see Firebase setup §2 |

---

## Project structure

```
app/
├── src/main/java/com/example/
│   ├── MainActivity.kt                    — entry activity, handles YouTube share intents
│   ├── firebase/
│   │   ├── StudyTubeApplication.kt        — Firebase init + App Check provider
│   │   ├── HybridAI.kt                    — on-device ↔ cloud AI wrapper
│   │   └── FirestoreSync.kt               — note sync to Firestore
│   ├── data/                              — Room DB (captures, favourites, playlists, recents)
│   └── ui/
│       ├── NoteBookApp.kt                 — top-level nav scaffold
│       ├── HomeScreen.kt                  — landing / recents / search
│       ├── HybridChatScreen.kt            — the chat UI
│       └── viewmodel/VideoViewModel.kt    — video state + YouTube API calls
├── google-services.json                    [GITIGNORED — download yours]
└── build.gradle.kts                        — app module
.env                                        [GITIGNORED — real secrets]
.env.example                                — template, safe to commit
HYBRID_AI_SETUP.md                          — deeper dive on hybrid-AI setup
```

---

## License

Hackathon entry, all rights reserved during judging. Post-hackathon
licensing to be determined.
