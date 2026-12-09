# Local Setup Guide — Rizwill Apartelle Boarding House Management System

Follow these steps to prepare a fresh clone or machine **before** starting MySQL, the backend server, and `npm run dev`.

---

## 1. Install Prerequisites

- **Java 17 JDK** (verify with `java -version` and ensure `JAVA_HOME` is configured). *Maven does not need to be installed globally because `backend/mvnw.cmd` is bundled.*
- **Node.js (LTS 20+ or 22+)** and `npm` (verify with `node -v` and `npm -v`).
- **MySQL 8.0** or **XAMPP (MariaDB/MySQL)** configured on port `3306`.

---

## 2. Create Your Local `.env` File

In the **project root** (next to `backend/` and `frontend/`), copy `.env.example` to `.env`:

```powershell
Copy-Item .env.example .env
```

Edit `.env` with your local configuration (never commit `.env`—it is excluded by `.gitignore`):

```properties
# Database (for XAMPP default, leave password blank; for standalone MySQL, enter your root password)
SPRING_DATASOURCE_URL=jdbc:mysql://localhost:3306/rizwill_apartelle?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Manila
SPRING_DATASOURCE_USERNAME=root
SPRING_DATASOURCE_PASSWORD=your_mysql_password_here
SPRING_JPA_DDL_AUTO=update

# Server & CORS
SERVER_PORT=8080
APP_FRONTEND_URL=http://localhost:5173
APP_CORS_ALLOW_LOCALHOST=true

# JWT Secret (must be >= 32 characters and not a placeholder word)
APP_JWT_SECRET=replace-with-32-plus-char-random-secret-key-2026-rizwill

# System Rules & Auth Rate Limiting
APP_REPAIR_AUTO_APPROVE_LIMIT=500.00
APP_AUTH_RATE_LIMIT_ENABLED=true
APP_AUTH_RATE_LIMIT_LOGIN_MAX=20
APP_AUTH_RATE_LIMIT_RESET_MAX=10
APP_AUTH_RATE_LIMIT_WINDOW_SECONDS=60

# Optional SMTP (only needed if testing real password-reset emails, e.g. Gmail App Password)
MAIL_HOST=
MAIL_PORT=587
MAIL_USERNAME=
MAIL_PASSWORD=
APP_MAIL_FROM=
```

> **Note:** Base `backend/src/main/resources/application.properties` defaults `SPRING_JPA_DDL_AUTO=validate` and `APP_CORS_ALLOW_LOCALHOST=false` for production safety. Setting `SPRING_JPA_DDL_AUTO=update` and `APP_CORS_ALLOW_LOCALHOST=true` in `.env` (or starting Spring Boot with `--spring-boot.run.profiles=dev`) enables automatic Hibernate schema creation on first startup.

---

## 3. Where & How to Get Each `.env` Field

### Core Configuration Fields

| Field | Where / How to Get It |
|---|---|
| `SPRING_DATASOURCE_URL` | Keep the default from `.env.example` (`jdbc:mysql://localhost:3306/rizwill_apartelle?...`). Only change `3306` if your MySQL/XAMPP runs on another port. |
| `SPRING_DATASOURCE_USERNAME` | Your local MySQL username—usually `root` (default for XAMPP and MySQL Installer). |
| `SPRING_DATASOURCE_PASSWORD` | **XAMPP:** leave blank (`SPRING_DATASOURCE_PASSWORD=`). **MySQL Installer / Workbench:** the root password set during installation. |
| `SPRING_JPA_DDL_AUTO` | Set `update` for local development (auto-creates/updates tables); use `validate` in production. |
| `SERVER_PORT` | Keep `8080` (the backend port Vite proxies `/api` requests to). |
| `APP_FRONTEND_URL` | `http://localhost:5173` on your laptop, or `http://<your-laptop-ipv4>:5173` (from `ipconfig`) when testing Forgot Password links on phones over Wi-Fi. |
| `APP_CORS_ALLOW_LOCALHOST` | Set `true` for local dev (`false` in production). |
| `APP_JWT_SECRET` | **Self-generated random secret (32+ bytes, no placeholder words).** Run one of the commands directly below and paste the output. |
| `APP_JWT_EXPIRATION_MS` | JWT lifetime in milliseconds (`43200000` = 12 hours). |
| `APP_REPAIR_AUTO_APPROVE_LIMIT` | Default repair auto-approve ceiling (`500.00` = ₱500.00). |
| `APP_AUTH_RATE_LIMIT_*` | Keep defaults (`true`, `20`, `10`, `60`) for brute-force / reset throttling. |

#### Generating `APP_JWT_SECRET`
Run either command in PowerShell, then copy the generated 64-character string into `APP_JWT_SECRET=` in `.env`:

```powershell
# Option 1: Using Node.js (simplest, already installed)
node -e "console.log(require('crypto').randomBytes(48).toString('base64'))"

# Option 2: Using PowerShell (.NET crypto)
$b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Fill($b); [Convert]::ToBase64String($b)
```

### Optional SMTP Mail Fields (Forgot Password Emails)

Every feature works with these blank. Fill them in only if you want `/forgot-password` to actually deliver reset emails:

| Field | Value to Put | Where / How to Get It |
|---|---|---|
| `MAIL_HOST` | `smtp.gmail.com` | Standard Gmail SMTP host (or `sandbox.smtp.mailtrap.io` for Mailtrap sandbox testing). |
| `MAIL_PORT` | `587` | Standard STARTTLS port (`587`). |
| `MAIL_USERNAME` | `youremail@gmail.com` | Full Gmail address used to send reset links. |
| `MAIL_PASSWORD` | 16-letter App Password (no spaces) | **Generated in Google Account** (instructions below)—do **not** use your regular Gmail login password. |
| `APP_MAIL_FROM` | `youremail@gmail.com` | Sender address shown on outgoing emails (defaults to `MAIL_USERNAME` if blank). |

#### Generating `MAIL_PASSWORD` (Google App Password)
1. Sign in to [Google Account Security](https://myaccount.google.com/security) and ensure **2-Step Verification** is **On**.
2. Search for **App passwords** (or open `https://myaccount.google.com/apppasswords`).
3. Enter a label (e.g., `Rizwill Apartelle`) and click **Create**.
4. Copy the 16-character code Google displays and paste it into `MAIL_PASSWORD=` **with all spaces removed** (e.g., `MAIL_PASSWORD=abcdefghijklmnop`).

*(Testing alternative: Create a free inbox at `mailtrap.io` → **Email Testing → Inboxes → SMTP Settings → Show Credentials** and copy the Host, Port, Username, and Password into `.env` so reset emails stay in a test inbox.)*

#### How Password Reset Works with SMTP
- **With `MAIL_HOST` set:** Submitting `/forgot-password` generates a single-use 256-bit token (valid for 30 minutes), stores only its SHA-256 hash in `password_reset_tokens`, records a `PASSWORD_RESET_REQUEST` audit log, and emails `${APP_FRONTEND_URL}/reset-password?token=...`. Opening the link validates the token (`POST /api/auth/validate-reset-token`), updates the password, clears any login lockout, and revokes prior JWT sessions.
- **With `MAIL_HOST` blank:** Email delivery is skipped cleanly without exposing raw reset tokens in API responses or logs; staff can still reset passwords anytime via Landlord **Users → Issue temporary password**.

---

## 4. Install Dependencies & Run Pre-Checks

Run these once before starting the live servers:

```powershell
# 1. Install frontend packages and run lint check
cd frontend
npm install
npm run lint

# 2. Download backend Maven dependencies and run H2 integration/unit tests (no MySQL needed)
cd ..\backend
.\mvnw.cmd clean test
```

Expected output:
- Frontend: `Found 0 warnings and 0 errors.`
- Backend: `Tests run: 47, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`)

---

## 5. Database Prep & Initial Landlord Account

- **No manual schema SQL is required for tables:**
  1. `createDatabaseIfNotExist=true` creates the `rizwill_apartelle` schema automatically.
  2. Hibernate creates/updates all 9 tables on first startup.
- **Add the initial Landlord user manually** in MySQL (the backend does not auto-seed users; `password_hash` must be a valid BCrypt hash):
  ```sql
  INSERT INTO users (full_name, email, password_hash, role, active, created_at)
  VALUES (
    'Rizwill Landlord',
    'landlord@rizwillapartelle.local',
    '$2b$10$yourGeneratedBcryptHashHere',
    'LANDLORD',
    1,
    UTC_TIMESTAMP(6)
  );
  ```
- Confirm ports **`3306`** (MySQL), **`8080`** (Spring Boot), and **`5173`** (Vite) are available.

---

## 6. Starting the Application

1. **Start MySQL** (via XAMPP Control Panel → *Start* next to MySQL, or Windows Services).
2. **Start Backend** (Terminal 1, from repo root):
   ```powershell
   cd backend; .\mvnw.cmd spring-boot:run
   ```
3. **Start Frontend** (Terminal 2, from repo root):
   ```powershell
   # Local browser on this machine only:
   cd frontend; npm run dev

   # Expose on your Wi-Fi / mobile hotspot so phones can connect:
   cd frontend; npm run dev -- --host
   ```
4. Open `http://localhost:5173` (or the **Network** IP printed by Vite when using `--host` on a mobile device) and sign in with the Landlord user you inserted into `users`.

---

## 7. Resetting Local Test Data (Optional)

To wipe all test records and start fresh locally:
1. Stop the backend server.
2. Start it once with `ddl-auto=create` so Hibernate drops and recreates the schema cleanly:
   ```powershell
   cd backend; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--spring.jpa.hibernate.ddl-auto=create"
   ```
3. Once startup completes, stop it immediately (`Ctrl+C`), re-insert your initial `LANDLORD` row in `users`, and restart normally (`.\mvnw.cmd spring-boot:run`) so future restarts preserve your data.
