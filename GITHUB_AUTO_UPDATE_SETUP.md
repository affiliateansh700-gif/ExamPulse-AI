# ExamPulse AI — 1-Click Auto-Update Setup (GitHub Actions)

Once set up (one time, ~3 minutes), every time you click **Push to GitHub** in AI Studio:

1. GitHub Actions automatically bumps `versionCode` / `versionName` (on the CI runner only).
2. Builds the APK using the same signing key (`debug.keystore.base64`) as AI Studio so Android updates your installed app in place.
3. Publishes the APK to **GitHub Releases** with a direct HTTPS download URL.
4. Computes the exact file size + SHA-256 checksum and updates Firestore **`app_config/latest_release`** in database **`ai-studio-android-exampuls-9a2117ba-602f-4527-8a67-a3c69678a8fc`** (project **`gen-lang-client-0059492322`**).
5. On your phone, simply tap **Update** in ExamPulse AI — zero USB, zero manual APK export, zero Google Drive upload.

---

## One-Time Setup Steps

### 1. Push this project to a **public** GitHub repository
- Click **Push to GitHub** in AI Studio.
- Keep the GitHub repository **public** so phones can download APK files directly from GitHub Releases without needing a GitHub login token.
  *(If you keep the repo private, use the GitHub Release APK link or Drive link instead.)*

### 2. Create a Firebase Service Account key (so GitHub can update Firestore)
1. Open [Firebase Console](https://console.firebase.google.com/) → project **`gen-lang-client-0059492322`**.
2. Go to **Project Settings** → **Service accounts** → **Generate new private key**.
3. Download the JSON file (keep it private — never commit it to GitHub).

### 3. Add it as a GitHub Secret
1. Open your GitHub repository → **Settings** → **Secrets and variables** → **Actions**.
2. Click **New repository secret**:
   - **Name:** `FIREBASE_SERVICE_ACCOUNT_JSON`
   - **Secret:** paste the entire contents of the downloaded JSON file.
3. *(Optional)* If you ever remove `debug.keystore.base64` from the repo, add its base64 text as a secret named `DEBUG_KEYSTORE_BASE64`.

### 4. Done!
From now on, after making changes in AI Studio:
1. Click **Push to GitHub** (1 click).
2. Wait ~2–4 minutes for the **Build & Publish Auto-Update APK** workflow to finish in the **Actions** tab.
3. Open ExamPulse AI on your phone → tap **Update** → **Download & Install**.
