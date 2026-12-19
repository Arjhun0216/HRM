# CryoHRM — CryoScientific Systems Pvt. Ltd.

Production-grade Human Resource Management System integrated with **ZKTeco ProBio Plus** biometric attendance terminals (`ADMS / Push Protocol`).

## Structure
- `backend/` — Java 21, Spring Boot `3.5.16`, Spring Security (JWT + BCrypt), Spring Data MongoDB, Bean Validation
- `frontend/` — React 18, Vite, Tailwind CSS, React Router, Axios, Recharts, Lucide React
- `docs/DEPLOYMENT.md` — Production deployment guide (MongoDB Atlas + Docker backend + Vercel frontend + ProBio Plus)

## Verified Device Info
- Serial Number: `QJT3252100022`
- Firmware: `ZAM180-NF40VB-Ver4.0.9`
- Display Push Version: `Ver 3.0 6S-20240829`
- Wire Handshake: `GET /iclock/cdata?SN=...&options=all&language=69&pushver=2.4.1&DeviceType=att&PushOptionsFlag=1`
- Options Upload: `POST /iclock/cdata?SN=...&table=options` (automatically parsed into device metadata)
- No fingerprint or face biometric templates are ever stored in MongoDB.

## Local Development

### Backend
```powershell
cd backend
Copy-Item start-dev.ps1.example start-dev.ps1
# Edit start-dev.ps1 with your rotated MONGODB_URI and Base64 JWT_SECRET
.\start-dev.ps1
```

### Frontend
```powershell
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173`. Vite proxies `/api` to `http://localhost:8080`.

### Tests
```powershell
cd backend
.\mvnw.cmd test -Dtest=AdmsPayloadParserTest,AttendanceCalculatorTest
```
