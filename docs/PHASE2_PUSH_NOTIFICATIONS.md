# CryoHRM — Phase 2: Push Notifications Setup Guide (Firebase FCM)

All Phase 2 code is already built and safely acts as a no-op until Firebase credentials are added.

## Enabled Push Notification Triggers
1. **New Leave Request**
   - Employee submits leave → notifies their **Department Team Leader** AND all **Admins (`HR_ADMIN`)**.
   - Team Leader submits leave → notifies all **Admins (`HR_ADMIN`)** only.
   - Tapping opens `/admin/leaves`.
2. **Leave Decision (Approved / Rejected)**
   - Notifies the requester with status, dates, and optional review note.
   - Tapping opens `/employee/leaves` (or `/admin/my-leaves` for Team Leads).
3. **9:45 AM IST Attendance Reminder (Mon–Sat, skips Sundays & Dec 25)**
   - Automatically checks active employees with no login punch yet and not on approved leave / OD.
   - Sends a reminder to check in on the biometric terminal or apply for leave.
   - Tapping opens `/employee/leaves` (or `/admin/my-leaves` for Team Leads).

---

## Step 1 — Create a Free Firebase Project (2 minutes)
1. Go to https://console.firebase.google.com/ and click **Add project** (e.g., `CryoHRM`).
2. Disable Google Analytics if not needed → **Create project**.
3. Click the **Android icon** to register an Android app:
   - **Android package name:** `com.cryoscientific.cryohrm` *(must match exactly!)*
   - **App nickname:** `CryoHRM`
4. Click **Register app** → **Download `google-services.json`**.
5. Copy `google-services.json` into:
   ```text
   c:\Users\ARJUN\Desktop\HRM\frontend\android\app\google-services.json
   ```
   *(This file is gitignored — keep it local on your build PC.)*
   `frontend/android/app/build.gradle` already detects `google-services.json` automatically!

---

## Step 2 — Add Firebase Admin Key to Render (2 minutes)
1. In Firebase Console → **Project Settings** (gear icon) → **Service accounts**.
2. Click **Generate new private key** → download the JSON file (keep it **outside** Git!).
3. Convert it to a single-line Base64 string in PowerShell:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("C:\path\to\your-firebase-adminsdk.json")) | Set-Clipboard
   ```
4. In **Render Dashboard** → `hrm-1e2n` → **Environment**, add:
   - **Key:** `FIREBASE_SERVICE_ACCOUNT_BASE64`
   - **Value:** *(paste clipboard)*
   - *(Optional)* `LOGIN_REMINDER_ENABLED` = `true` (already defaults to `true`)
5. Save and let Render redeploy.
   Look for this log line on Render startup:
   ```text
   [PUSH] Firebase Cloud Messaging initialized successfully.
   ```

---

## Step 3 — Rebuild the Android APK
1. Sync Capacitor plugins:
   ```powershell
   cd frontend
   npm run build:android
   ```
2. In Android Studio: **File → Sync Project with Gradle Files** → **Build → Generate App Bundles or APKs → Generate APKs** (or signed release APK).
3. Install on your phone, open **CryoHRM**, allow **Notifications** when prompted, and log in!

---

## Step 4 — Verify End-to-End
As `HR_ADMIN`, you can check status and send a test push using your JWT:
- `GET https://hrm-1e2n.onrender.com/api/notifications/status`
  → returns `{ "firebaseConfigured": true, "registeredDevices": 1 }`
- `POST https://hrm-1e2n.onrender.com/api/notifications/test`
  → sends a live test notification straight to your Android device!

---

## Security Notes
- `google-services.json` and `*firebase-adminsdk*.json` are listed in `.gitignore`.
- Never commit Firebase private keys to GitHub.
- Logging out automatically unregisters the device token so shared phones never receive the previous user's alerts.
