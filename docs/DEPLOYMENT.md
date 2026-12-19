# CryoHRM Production Deployment Guide

Architecture:
- **Frontend**: React + Vite static SPA on **Vercel** (`frontend/`)
- **Backend**: Java 21 + Spring Boot `3.5.16` Docker container (`backend/`) on Render / Railway / Fly.io / AWS / DigitalOcean
- **Database**: **MongoDB Atlas**
- **Device**: ZKTeco ProBio Plus (`QJT3252100022`, FW `ZAM180-NF40VB-Ver4.0.9`, wire `pushver=2.4.1`)

## 1. MongoDB Atlas Setup
1. **Rotate** any database password that was ever shared or pasted in logs/chat.
2. Under **Network Access**, allow your backend host's outbound IP (or temporarily `0.0.0.0/0` only if your PaaS uses dynamic IPs with a strong generated password).
3. Copy your `mongodb+srv://...` connection string.

## 2. Deploy Backend (Docker)
Build from `backend/` using [backend/Dockerfile](file:///c:/Users/ARJUN/Desktop/HRM/backend/Dockerfile).

Set these environment variables on your host:
- `MONGODB_URI` — MongoDB Atlas URI
- `JWT_SECRET` — Standard Base64 (min 32 decoded bytes, **no underscores**)
- `APP_TIMEZONE` — `Asia/Kolkata`
- `CORS_ALLOWED_ORIGINS` — Your exact Vercel URL (e.g., `https://cryohrm.vercel.app`)
- `ADMS_ALLOW_UNREGISTERED` — `false` (strictly!)
- `BOOTSTRAP_ADMIN_ENABLED` — `true` only for the very first boot, then immediately set to `false`

Verify health: `GET https://<YOUR_BACKEND_DOMAIN>/api/health` → `{"app":"CryoHRM","status":"UP","database":"UP"}`.

## 3. Deploy Frontend (Vercel)
1. Import this GitHub repository into **Vercel**.
2. Set **Root Directory** to `frontend`.
3. Framework preset: **Vite** (`Build Command`: `npm run build`, `Output Directory`: `dist`).
4. Set environment variable:
   - `VITE_API_BASE_URL` = `https://<YOUR_BACKEND_DOMAIN>/api`
5. Deploy — note your Vercel URL and add it to the backend's `CORS_ALLOWED_ORIGINS`.

## 4. Connect ZKTeco ProBio Plus (Production)
On the terminal (**Menu → Comm. → Cloud Server Setting**):
- **Enable Domain Name**: `ON`
- **Server Address**: `<YOUR_BACKEND_DOMAIN>` *(no `https://` prefix unless required by firmware)*
- **Server Port**: `443` (with **HTTPS = `ON`** behind your cloud host's TLS certificate!)
- **Enable Proxy Server**: `OFF`

> Do **NOT** point the ZKTeco terminal at Vercel — always point it directly at your Spring Boot backend domain (`/iclock/*`).

## 5. Production Security Checklist
- Rotate the MongoDB Atlas password and generate a fresh `JWT_SECRET`.
- Confirm `ADMS_ALLOW_UNREGISTERED=false` and `BOOTSTRAP_ADMIN_ENABLED=false`.
- Change the initial `HR_ADMIN` password after first login.
- Add `allowedIps` on the `devices` document if your office has a static public IP.
- Confirm real `ATTLOG` punch codes on `ZAM180-NF40VB-Ver4.0.9` in **Biometric & ADMS → Raw ADMS Logs** before relying on automated payroll.
