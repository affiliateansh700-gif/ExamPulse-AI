# ExamPulse AI — Windows Desktop Companion (`.exe`)

Desktop companion for **ExamPulse AI** connected to the **exact same Firebase project & named Firestore database** as your Android app.

- **Project ID:** `gen-lang-client-0059492322`
- **Named Firestore Database:** `ai-studio-android-exampuls-9a2117ba-602f-4527-8a67-a3c69678a8fc`
- **Author:** AnshSoni Developer

## Features Included
- Google Sign-In via your default system browser (PKCE loopback OAuth on `127.0.0.1`)
- Same multi-device session registry (`users/{uid}/sessions`) with remote logout support
- On-open cloud sync + manual **Sync Now** (zero idle background polling)
- Score Trend Graph gated behind the shared `showScoreGraph` toggle (hidden by default)
- PDF Analysis (`Analyze`), 2-column Reports library, Question marking (`CORRECT`/`WRONG`/`UNMARKED`), native crisp A4 PDF export & printing
- Review chapters tracker (`chapter_reviews`) and Ask AI chat (`chats`)
- App Update check reading `app_config/latest_release`

## 1. Build the `.exe`

### Option A — Build locally on Windows
1. Install Node.js 20 LTS from https://nodejs.org/
2. Double-click `desktop-windows\build-windows.bat` (or run `npm install && npm run dist:win` inside `desktop-windows/`).
3. Your installers will appear in `desktop-windows/dist/`:
   - `ExamPulse-AI-Setup.exe` (Windows installer)
   - `ExamPulse-AI-Portable.exe` (Single portable executable)

### Option B — Automatic Build on GitHub Actions
Push this repository to GitHub and trigger the **Build Windows EXE** workflow (`.github/workflows/build-windows-exe.yml`). It runs on `windows-latest` and uploads both `.exe` files as workflow artifacts and Release assets.

## 2. One-Time Firebase & Google OAuth Setup
1. Open **Firebase Console** → Project `gen-lang-client-0059492322` → **Project Settings** → add a **Web app** to get your `FIREBASE_WEB_API_KEY`.
2. Open **Google Cloud Console** → **APIs & Services → Credentials** → Create **OAuth Client ID** → Application type: **Desktop app**.
3. Paste both values inside the desktop app's **Connection Setup** screen (or copy `.env.example` to `.env`).
4. Optional: add your `GEMINI_API_KEY` in **Connection Setup** to run PDF Analyze & Ask AI directly on Windows.

## 3. Connect the Android "Download for Windows (.exe)" Button
Upload `ExamPulse-AI-Setup.exe` to GitHub Releases or Google Drive, then add these optional fields to your existing Firestore document `app_config/latest_release` (database `ai-studio-android-exampuls-9a2117ba-602f-4527-8a67-a3c69678a8fc`):

```json
{
  "latestVersionCode": 2,
  "latestVersionName": "1.1",
  "apkUrl": "https://your-direct-apk-link",
  "windowsExeUrl": "https://github.com/YOUR_USER/YOUR_REPO/releases/latest/download/ExamPulse-AI-Setup.exe",
  "windowsVersionName": "1.0.0",
  "windowsNotes": "Windows desktop companion with Google Sign-In & cloud sync"
}
```
