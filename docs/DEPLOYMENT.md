# CryoHRM — Single-Server Deployment Guide (Option 1)

Everything runs inside **ONE Docker container** using the root [Dockerfile](file:///c:/Users/ARJUN/Desktop/HRM/Dockerfile):
- **React + Vite Frontend** (compiled into `static/` — same-origin `/api`, zero CORS!)
- **Java 21 + Spring Boot `3.5.16` Backend** (`/api/**` REST API + `/iclock/**` ZKTeco ADMS receiver)
- **Database**: **MongoDB Atlas**

## 1. Push to GitHub
```powershell
git add .
git commit -m "Add single combined Dockerfile for frontend + backend"
git push
```

## 2. Deploy the Single Container (Railway / Fly.io / DigitalOcean / Render / AWS / VPS)
Point your Docker host at the **repository root** (`Dockerfile`, NOT `backend/Dockerfile`).

Set these environment variables:
| Key | Value |
|---|---|
| `MONGODB_URI` | Your **rotated** MongoDB Atlas `mongodb+srv://...` URI |
| `JWT_SECRET` | Fresh 48-byte standard Base64 string (**no underscores**) |
| `APP_TIMEZONE` | `Asia/Kolkata` |
| `ADMS_ALLOW_UNREGISTERED` | `false` |
| `DEFAULT_EMPLOYEE_PASSWORD` | Strong temp password (or `1234567890`) |
| `BOOTSTRAP_ADMIN_ENABLED` | `true` on very first boot, then immediately set to `false` |
| `BOOTSTRAP_ADMIN_USERNAME` | `hradmin` |
| `BOOTSTRAP_ADMIN_EMAIL` | `hr@cryoscientific.com` |
| `BOOTSTRAP_ADMIN_PASSWORD` | Strong admin password (min 12 chars) |

*(Note: `PORT` is read automatically via `server.port=${PORT:8080}`, and `CORS_ALLOWED_ORIGINS` is no longer needed for the bundled frontend because everything is served from the same origin!)*

## 3. Build & Run Locally With Docker (Optional)
```powershell
docker build -t cryohrm .
docker run -p 8080:8080 `
  -e MONGODB_URI="mongodb+srv://..." `
  -e JWT_SECRET="<BASE64_SECRET>" `
  -e APP_TIMEZONE="Asia/Kolkata" `
  cryohrm
```
Open **`http://localhost:8080`** — both UI and API run from one single server!

## 4. Point ZKTeco ProBio Plus to Production
On the terminal (**Menu → Comm. → Cloud Server Setting**):
- **Enable Domain Name**: `ON`
- **Server Address**: `<YOUR_DOMAIN>` *(no `https://`)*
- **Server Port**: `443`
- **HTTPS**: `ON`
- **Proxy Server**: `OFF`
