# CryoHRM — Android App (Capacitor Phase 1) Build Guide

This guide covers building, installing, testing, and releasing the **CryoHRM** Android application (`com.cryoscientific.cryohrm`) using **Android Studio**.

> **Architecture:** Bundled React/Vite frontend (`frontend/dist`) → Capacitor 7 Android runtime (`https://localhost`) → existing Spring Boot API on Render (`https://hrm-1e2n.onrender.com/api`) → MongoDB Atlas.
>
> **Important:** The web deployment on Render (`Dockerfile`) is completely unchanged and continues using same-origin `/api`.

---

## 1. One-Time Render Backend Setting (Required for Android API Calls)

Because Capacitor serves the Android app from origin `https://localhost`, Render must allow that origin via CORS:

1. Open your **Render Dashboard** → `hrm-1e2n` service → **Environment**.
2. Set or update `CORS_ALLOWED_ORIGINS` to include `https://localhost`:
   ```text
   https://hrm-1e2n.onrender.com,https://localhost
   ```
   *(Keep any existing web origins separated by commas, e.g. `http://localhost:5173` if used locally.)*
3. Save and let Render redeploy.

No backend code changes or database migrations are needed.

---

## 2. One-Time PC Setup (Windows)

1. Install **Android Studio** (latest stable): https://developer.android.com/studio
2. Open Android Studio → complete the **Setup Wizard** (downloads Android SDK, Platform Tools, Build Tools, and Emulator).
3. Set environment variable (recommended for CLI builds):
   - `ANDROID_HOME` = `C:\Users\<YOUR_USER>\AppData\Local\Android\Sdk`
   - Add `%ANDROID_HOME%\platform-tools` to `Path`.
4. Confirm JDK 21 is already active (`java -version` → Temurin `21.0.11`).

---

## 3. Build & Sync the Android Project (Whenever React Code Changes)

From `c:\Users\ARJUN\Desktop\HRM\frontend`:

```powershell
# Builds React with production Render API URL and syncs into frontend/android
npm run build:android
```

This runs:
1. `VITE_API_BASE_URL=https://hrm-1e2n.onrender.com/api` production Vite build → `frontend/dist/`
2. `npx cap sync android` → copies `dist/` and plugin config into `frontend/android/`.

> **Web build check:** `npm run build` still builds the standard web app using `/api`.

---

## 4. Build a Debug APK for Phone Testing

### Via Android Studio (recommended)
1. Open Android Studio → **Open** → select `c:\Users\ARJUN\Desktop\HRM\frontend\android`.
2. Wait for **Gradle Sync** to finish (first sync downloads Gradle dependencies).
3. Menu: **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. When complete, click **locate** in the notification — APK output is at:
   ```text
   frontend/android/app/build/outputs/apk/debug/app-debug.apk
   ```
5. Transfer `app-debug.apk` to an Android phone and install (enable *Install unknown apps* if prompted).

### Via Command Line (after Android SDK is installed)
```powershell
cd frontend\android
.\gradlew.bat assembleDebug
```

---

## 5. Build a Signed Release APK (and Future Play Store AAB)

### Step A — Create a Permanent Upload Keystore (Once Only!)
Keep this file and its passwords **safely backed up** outside Git (`*.jks` / `*.keystore` are gitignored).

In Android Studio:
1. **Build → Generate Signed Bundle / APK...**
2. Choose **APK** (for direct install) or **Android App Bundle (AAB)** (for Google Play Store).
3. Click **Create new...** under Key store path (save outside the repo, e.g. `C:\Users\ARJUN\cryohrm-release.jks`).
4. Fill in Key alias (e.g. `cryohrm`), strong passwords, and Certificate details (Organization: `CryoScientific Systems Pvt. Ltd.`).
5. Choose build variant **`release`**, click **Create**.

Outputs:
- Signed APK: `frontend/android/app/build/outputs/apk/release/app-release.apk`
- Signed AAB (for Play Store): `frontend/android/app/build/outputs/bundle/release/app-release.aab`

---

## 6. Versioning for Future Updates

Before each new release APK/AAB, increment `versionCode` (integer) and `versionName` (string) in `frontend/android/app/build.gradle`:

```gradle
defaultConfig {
    applicationId "com.cryoscientific.cryohrm"
    versionCode 2        // increase by 1 for every Play Store upload / update
    versionName "1.0.1"  // human-readable version
}
```

> **Never change `applicationId` (`com.cryoscientific.cryohrm`)** after users install the app or after publishing to Google Play.

---

## 7. Phase 1 Testing Checklist

- [ ] Fresh APK installation launches independently (no external browser bar)
- [ ] CryoHRM icon and sky-blue splash screen appear cleanly
- [ ] Employee login works & persists after closing/reopening app (`localStorage`)
- [ ] Team Leader login & leave actions work
- [ ] Manager (`HR_ADMIN`) login & dashboard load
- [ ] Invalid credentials show clear error message
- [ ] Airplane mode / offline shows red offline banner & friendly error message
- [ ] Reconnecting network restores API calls
- [ ] Render cold start waits gracefully (60s timeout)
- [ ] Android hardware Back button navigates back through routes and exits cleanly from root screen
- [ ] Keyboard does not hide form inputs on Login / Apply Leave / Add Employee
- [ ] Existing web portal (`https://hrm-1e2n.onrender.com`) still works normally

---

## 8. Known Phase 1 Notes

- **PDF Print buttons (`window.print()`)**: Android WebView opens Android's system print/Save-as-PDF preview; CSV downloads work directly. Native PDF sharing can be added in a future phase if needed.
- **Session expiry**: Controlled by backend `JWT_EXPIRATION_MINUTES` (default `60` minutes).
- **Phase 2 ready**: Push notifications (`@capacitor/push-notifications` + Firebase FCM) can be added cleanly on top of this project without restructuring.
