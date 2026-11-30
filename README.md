# 📱 StudyTube — Android

<div align="center">

**The Android surface of the StudyTube hybrid-AI study suite.**
Built for the [`#BuildHybridAI 2026`](https://devpost.com/) hackathon.

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?style=for-the-badge&logo=kotlin)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-4285F4?style=for-the-badge&logo=android)](https://developer.android.com/jetpack/compose)
[![Firebase](https://img.shields.io/badge/Firebase_AI_Logic-orange?style=for-the-badge&logo=firebase)](https://firebase.google.com/docs/ai-logic)
[![Gemini Nano](https://img.shields.io/badge/Gemini_Nano-on--device-4285F4?style=for-the-badge&logo=android)](https://developer.android.com/ai/aicore)
[![Min SDK](https://img.shields.io/badge/minSdk-24_(Android_7.0+)-3DDC84?style=for-the-badge&logo=android)](https://developer.android.com)

<em>Share a YouTube video from any app → watch, capture, chat with AI, export PDF.</em>

</div>

---

## 🧩 Three surfaces, one brain

StudyTube lives wherever you learn. All three surfaces share the same
Firebase backend (project `study-kit-8184c`) — sign in once, your notes
follow you across devices.

| Surface | What it does | Repo |
|---|---|---|
| 🌐 **Web app** | Full-screen study mode: side-by-side player + notes + AI chat + PDF export | [`Studytube`](../Studytube) |
| 🧩 **Chrome extension** | Quick capture button inside YouTube, floating note panel | [`Studytube-Extension`](../Studytube-Extension) |
| 📱 **Android app** (this repo) | Share a video from any app → watch + capture + hybrid AI chat → export PDF | `./StudyTube-App` |

---

## 🚀 Features

- 🎥 **Share-to-watch** — receive shared YouTube links from any Android
  app (YouTube, WhatsApp, Twitter, Chrome…)
- 🖤 **Distraction-free dark player** — just the video, no recommendations
  sidebar, no comments, no "up next" autoplay trap
- 📸 **Frame capture** — single tap grabs the current frame + timestamp
- 📝 **Timestamped notes** — write a note against each capture; they
  deep-link back to the exact second on tap
- 💬 **Hybrid-AI chat** — on-device Gemini Nano on Android 15 QPR2+ with
  AICore, Firebase AI Logic cloud fallback everywhere else
- 📄 **Formatted PDF export** — captures + notes compiled into a review
  worksheet with spaced-repetition checkboxes
- ☁️ **Firestore sync** — same account as the web + extension; your notes
  follow you
- 💾 **Offline-first** — Room DB keeps everything local; Firestore sync is
  a bonus, not a dependency

---

## 🧠 Hybrid AI architecture (the hackathon story)

Every AI request goes through [`firebase/HybridAI.kt`](app/src/main/java/com/example/firebase/HybridAI.kt),
which routes between:

```
     ┌─────────────────────────────────────┐
     │  User action: "summarize @note1"    │
     └───────────────┬─────────────────────┘
                     │
                     ▼
      ┌────────────────────────────┐
      │   HybridAI.generate()      │
      │   (firebase/HybridAI.kt)   │
      └────────┬───────────────────┘
               │
  ┌────────────┴────────────┐
  ▼                         ▼
┌───────────────────┐  ┌──────────────────────┐
│ AICore            │  │ Firebase AI Logic    │
│ Gemini Nano       │  │ Google AI backend    │
│ ON-DEVICE         │  │ CLOUD                │
│ (free, offline,   │  │ (Play Integrity–     │
│  private)         │  │  gated, free tier)   │
│ Android 15 QPR2+  │  │ Everywhere else      │
└─────────┬─────────┘  └──────────┬───────────┘
          │                        │
          ▼                        ▼
    source=ON_DEVICE          source=CLOUD
                     ╲      ╱
                      ╲    ╱
                       ▼  ▼
              ┌─────────────────┐
              │ Logcat tag:     │
              │ StudyTubeHybrid │
              │ source=…        │
              └─────────────────┘
```

**Why this matters**: on devices with AICore, your AI answers never
leave the phone. On everything else, the cloud fallback is seamless —
the user sees exactly the same chat UI, just a different source tag in
the logs.

---

## 📺 Demo

> 💡 **Recording placeholder** — drop your GIF/screenshot asset URLs
> below to replace the placeholders. Upload MP4s/GIFs by dragging them
> into any GitHub issue; use the resulting `user-attachments` URL.

### Share-to-StudyTube from any app

<table>
  <tr>
    <td align="center" width="50%">
      <img src="https://via.placeholder.com/400x800?text=Share+from+YouTube+to+StudyTube" width="100%"/>
      <br/><em>Share any YouTube link — StudyTube appears in the share sheet.</em>
    </td>
    <td align="center" width="50%">
      <img src="https://via.placeholder.com/400x800?text=Distraction-free+player" width="100%"/>
      <br/><em>Distraction-free dark player — no sidebar, no autoplay trap.</em>
    </td>
  </tr>
</table>

### Capture frames + add notes

<table>
  <tr>
    <td align="center" width="50%">
      <img src="https://via.placeholder.com/400x800?text=Frame+capture+button" width="100%"/>
      <br/><em>Tap to snapshot the current frame with auto-timestamp.</em>
    </td>
    <td align="center" width="50%">
      <img src="https://via.placeholder.com/400x800?text=Notes+list" width="100%"/>
      <br/><em>All your captures, sorted by timestamp, with inline notes.</em>
    </td>
  </tr>
</table>

### Hybrid-AI chat tab

<table>
  <tr>
    <td align="center" width="50%">
      <img src="https://via.placeholder.com/400x800?text=Chat+tab+-+on-device+Nano" width="100%"/>
      <br/><em>On Android 15 QPR2+ with AICore — on-device Nano, no internet needed.</em>
    </td>
    <td align="center" width="50%">
      <img src="https://via.placeholder.com/400x800?text=Chat+tab+-+cloud+fallback" width="100%"/>
      <br/><em>Everywhere else — seamless cloud fallback via Firebase AI Logic.</em>
    </td>
  </tr>
</table>

### PDF export

<table>
  <tr>
    <td align="center">
      <img src="https://via.placeholder.com/700x400?text=PDF+study+guide+export" width="100%"/>
      <br/><em>Cover + one page per capture + review sheet, all exported locally.</em>
    </td>
  </tr>
</table>

### 🎥 Full walkthrough video

> **TODO**: Drop a 60–90s screen recording here — link to Loom / YouTube
> / GitHub video attachment.

---

## ⚡ Quick start

```bash
git clone <this-repo>
cd StudyTube-App

# 1. Secrets — fill in real values
cp .env.example .env
# edit .env, see "Environment variables" below for what to put

# 2. Firebase — download YOUR project's google-services.json from
#    https://console.firebase.google.com and place at:
#    app/google-services.json
#    (judges running against our project can also use ours — ping us)

# 3. Build
./gradlew assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## 📋 Requirements

- Android Studio Ladybug (or newer)
- JDK 17
- Android SDK 36 (compileSdk) / min API 24 (Android 7.0+)
- A Firebase project — [console.firebase.google.com](https://console.firebase.google.com)

---

## ⚙️ Firebase setup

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
[`StudyTubeApplication.kt`](app/src/main/java/com/example/firebase/StudyTubeApplication.kt)).
Register it once:

- Firebase Console → **App Check** → **Apps** → your Android app →
  **⋮** → **Manage debug tokens** → **Add debug token**
- Name: `StudyTube Android dev`
- Token: `1b120156-df72-4308-af6b-704318e33304`

Why pinned: without this, every clean install / `clear data` / new
device generates a brand-new UUID that nobody has registered, and
every AI request gets rejected. Pinning to one token = one-time
registration forever.

> **Note on the pinned debug token above**: it's committed to source
> because debug tokens only grant access to Firebase projects that
> have explicitly allow-listed them — it is NOT a secret and cannot
> be used to attack any Firebase project the user hasn't opted into.
> Hackathon rules explicitly permit debug tokens for submission builds.

---

## 🧰 Tech stack

| Layer | Tech |
|---|---|
| Language | [Kotlin 2.0](https://kotlinlang.org) + coroutines |
| UI | [Jetpack Compose](https://developer.android.com/jetpack/compose) + Material 3 |
| AI (on-device) | [AICore](https://developer.android.com/ai/aicore) — Gemini Nano on Android 15 QPR2+ |
| AI (cloud) | [Firebase AI Logic](https://firebase.google.com/docs/ai-logic) with Google AI backend |
| Auth | Firebase Auth → Google Sign-In (play-services-auth) |
| Attestation | Firebase App Check — DebugProvider (debug) / PlayIntegrityProvider (release) |
| Local DB | [Room](https://developer.android.com/training/data-storage/room) (captures, favourites, playlists, recents) |
| Sync | Firestore (notes, captures) |
| PDF | [`pdfbox-android`](https://github.com/TomRoush/PdfBox-Android) |
| Networking | OkHttp + Retrofit + Moshi |
| Image loading | [Coil](https://coil-kt.github.io/coil/) |
| Build | AGP + Gradle Secrets Plugin (reads `.env` → `BuildConfig`) |

---

## ⚙️ Environment variables (`.env`)

The Secrets Gradle Plugin reads `.env` at build time and injects every
entry into `com.example.BuildConfig.<KEY>`. Values are compiled into the
APK, so this is only suitable for **public-by-design** identifiers
(like app-scoped API keys), not actual server secrets.

| Key | Required? | Where to get it |
|---|---|---|
| `YOUTUBE_API_KEY` | ✅ Yes (search + metadata) | Google Cloud Console → APIs & Services → enable YouTube Data API v3 → Credentials → Create API key → **restrict** to Android apps + your package + SHA-1 |
| `GEMINI_API_KEY` | ❌ No (legacy — Firebase AI Logic is preferred) | ai.google.dev — only needed for direct Gemini REST calls |
| `GOOGLE_SIGN_IN_CLIENT_ID` | ✅ Yes (for Google Sign-In) | Firebase Console → Authentication → Sign-in method → Google → Web SDK configuration |

**Always restrict API keys.** An unrestricted YouTube key extracted
from a published APK will drain your quota within hours.

---

## 🏪 Release build / Play Store submission

### 1. Generate an upload keystore (one-time, forever)

> 🚨 **THIS KEY IS IRREPLACEABLE.** Lose it and you lose the ability
> to update your Play Store listing — Google will not re-sign. Back
> it up in a password manager (1Password, Bitwarden) immediately
> after generating.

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
  versionCode = 2    // must strictly increase, integer
  versionName = "1.1"  // user-visible, free-form
}
```

---

## 🧪 Testing the AI features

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

## 🐛 Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `StudyTubeApp: Firebase init failed; AI features disabled` | `app/google-services.json` is missing — see Firebase setup §2 |
| `PERMISSION_DENIED` from App Check on every AI call | Debug token not registered on Firebase Console — see §4 |
| `BUILD FAILED: Keystore file not found` | `KEYSTORE_PATH` env var unset or wrong path — see release §2 |
| `BuildConfig.YOUTUBE_API_KEY` is the literal string `YOUR_YOUTUBE_API_KEY` | You never created `.env` and the plugin fell back to `.env.example`. Copy `.env.example` → `.env` and fill in real values |
| Chat tab only ever shows `source=CLOUD` | Device is pre-Android-15-QPR2 or lacks AICore — expected, cloud fallback is correct behavior |
| `BUILD FAILED: Google Services plugin requires google-services.json` | Place the file at `app/google-services.json` — see Firebase setup §2 |

---

## 📂 Project structure

```
app/
├── src/main/java/com/example/
│   ├── MainActivity.kt                 — entry activity, handles YouTube share intents
│   ├── firebase/
│   │   ├── StudyTubeApplication.kt     — Firebase init + App Check provider
│   │   ├── HybridAI.kt                 — on-device ↔ cloud AI wrapper (THE CORE FILE)
│   │   └── FirestoreSync.kt            — note sync to Firestore
│   ├── data/                           — Room DB (captures, favourites, playlists, recents)
│   └── ui/
│       ├── NoteBookApp.kt              — top-level nav scaffold
│       ├── HomeScreen.kt               — landing / recents / search
│       ├── HybridChatScreen.kt         — the chat UI
│       └── viewmodel/VideoViewModel.kt — video state + YouTube API calls
├── google-services.json                [GITIGNORED — download yours]
└── build.gradle.kts                    — app module
.env                                    [GITIGNORED — real secrets]
.env.example                            — template, safe to commit
HYBRID_AI_SETUP.md                      — deeper dive on hybrid-AI setup
```

---

## 🔒 Security notes

Everything in the committed repo is **safe to publish publicly**:

- 🔑 No Firebase keys in source — your `google-services.json` lives at
  `app/google-services.json` and is gitignored
- 🪪 The Google OAuth **client ID** in `.env.example` is a placeholder
  — the real one lives in your gitignored `.env`
- 🎫 The App Check debug token committed in `StudyTubeApplication.kt`
  only grants access when the server-side registration whitelists it
  — it is NOT a secret
- 🗝️ `.jks`, `.keystore`, `my-upload-key.jks`, `keystore.properties`,
  all service-account JSONs, `.env`, and `.env.*` are gitignored. See
  [`.gitignore`](.gitignore)
- 📱 Release builds use Play Integrity attestation, not debug tokens

---

## ⚡ Challenges We Ran Into

- 🧠 **AICore availability is hardware-gated** — only Android 15 QPR2+
  with supported chipsets. The wrapper has to probe availability at
  runtime and fall back silently
- 🔐 **App Check debug tokens regenerate on every install** — would
  break the chat flow for every teammate / every clean install. Fixed
  by pinning the token via SharedPreferences BEFORE the factory
  initializes
- 📸 **Frame capture while video is buffering** — needed careful
  coordination with ExoPlayer state to ensure the captured frame
  isn't a loading indicator
- 🔗 **Share-intent variety** — YouTube, WhatsApp, Twitter, Chrome all
  send the video link in different intent `extras`. Had to normalize
  across formats

## 🎉 Accomplishments We're Proud Of

- 🤖 True hybrid inference that works offline when AICore is available
  and degrades gracefully to cloud otherwise
- 📝 Three-surface Firebase backend — a note captured on Android shows
  up on the web and extension automatically
- 💾 Offline-first architecture — the app works without Firebase at
  all (Room DB only); sync is additive, not required
- 🎨 Full Material 3 design with proper dark mode and dynamic color

---

## 📚 Also see

- [`HYBRID_AI_SETUP.md`](HYBRID_AI_SETUP.md) — deeper dive on the hybrid-AI
  setup: hardware requirements, logcat tags, debug flow for judges

---

## 🎬 For hackathon judges

See the shared demo guide: **[`../Studytube/DEMO.md`](../Studytube/DEMO.md)**
— contains the pitch, 2-minute demo script, judging talking points, and
recording checklist.

---

## 📄 License

Hackathon entry — all rights reserved during judging. Post-hackathon
licensing to be determined.

---

<div align="center">

**Built with ❤️ for students who learn from YouTube.**

[🌐 Web app](../Studytube) ·
[🧩 Chrome extension](../Studytube-Extension) ·
[📱 Android repo](https://github.com/umeshSinghVerma/StudyTube-Testing-App)

</div>
