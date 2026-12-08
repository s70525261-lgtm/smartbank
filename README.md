# SmartBank — AI-enabled Enterprise Banking Operations and Risk Intelligence Platform

A secure full-stack digital banking platform with JWT authentication, customer and officer management, risk-aware money transfers, KYC, OTP email verification and a digital ledger.

SmartBank is a full-stack digital banking demonstration built with Java 21, Spring Boot, Spring Security/JWT, JPA/Hibernate, MySQL, React and Vite.

## Included functionality

- Customer registration and JWT login
- Password hashing and password change
- Automatic customer number and savings account creation
- Customer dashboard and account balance
- Beneficiary add/block/activate with backend validation
- Device identification and trusted-device controls
- Risk assessment with LOW/MEDIUM/HIGH levels
- Completed, pending and blocked transfer flows
- Officer approval/rejection of pending/high-risk transfers
- Rejection reasons and audit-friendly risk history
- Digital ledger entries for completed financial changes
- Internal SmartBank beneficiary credit when the beneficiary account exists locally
- Officer dashboard, customer management, account controls and KYC management
- High-risk transaction monitoring
- Backend ownership checks for customer financial data
- Loading, success and error states in the React UI

## Run locally

### 1. Requirements

- Java 21 LTS
- MySQL 8.x (or compatible MySQL server)
- Node.js 20.19+ or Node.js 22+
- npm

### 2. Database

Create/use a MySQL server. The configured JDBC URL contains `createDatabaseIfNotExist=true`, so `smartbank_db` can be created automatically when the MySQL user has permission to create databases.

Default configuration in `src/main/resources/application.properties`:

- database: `smartbank_db`
- username: `root`
- password: empty
- backend: `http://localhost:8081`

If your MySQL root account has a password, update `spring.datasource.password` before starting the backend.

### 3. Backend

From the project root on Windows PowerShell:

```powershell
.\mvnw.cmd clean spring-boot:run
```

The first run creates/updates the JPA tables automatically.

A bank officer is created automatically only when `SMARTBANK_OFFICER_PASSWORD` is set (username `officer`, role `BANK_OFFICER`). Choose your own strong password; no default credential ships with the project.

### 4. Frontend

```powershell
cd frontend
npm install
npm run dev
```

Open the Vite URL shown in the terminal, normally:

```text
http://localhost:5173
```

The frontend calls the backend at `http://localhost:8081`.

## Recommended test sequence

1. Register a new customer from the SmartBank login screen.
2. Verify the email OTP, complete KYC personal details, upload a synthetic ID PDF under 50 KB and capture a live camera selfie, and submit for review.
3. Log in as an officer and approve the submission after checking both images and the review checklist. Refresh customer KYC status to open the dashboard.
4. Add a beneficiary using a valid IFSC such as `SBIN0000001`.
5. Log in as `officer` (with the password you set in `SMARTBANK_OFFICER_PASSWORD`) in another browser/profile when needed.
6. Use Officer > Accounts > Deposit to add demo funds to the customer's account.
7. Return to the customer and perform a normal transfer.
8. Create a medium/high-risk scenario with a new device/beneficiary and large amount to observe PENDING/BLOCKED behavior.
9. Use Officer > Transactions/Risk Alerts to approve or reject a pending/blocked transaction.
10. Check the customer transaction history and officer dashboard counters.
11. Test KYC verification/rejection and account freeze/unfreeze.

## Important security behavior

Customer IDs, account IDs, beneficiary IDs and transaction IDs supplied by the browser are not trusted by themselves. Customer-facing operations resolve the authenticated user from the JWT and verify ownership on the backend.

Financial operations are transactional. Completed transfers create ledger records and update balances atomically. Pending/blocked transfers do not deduct the customer's balance until an officer approves them.

## Notes

The UI uses a Neumorphism style: one soft surface color, raised cards and buttons, pressed-in form fields, a petrol-and-teal palette and a gold accent. A light/dark toggle (bottom-right) remembers your choice. The dashboard also shows a six-month money in/out chart built from completed transactions.

The theme is split across `frontend/src/styles/theme.css` (font, focus, mobile nav) and `frontend/src/styles/global.css` (shadows, surfaces and the dark-mode variables). Manrope is the typeface.

| Role | Color |
| --- | --- |
| Ink (sidebar, hero) | `#0d2b30` |
| Primary | `#0f766e` |
| Accent | `#d9a441` |
| Background | `#f3f7f6` |
| Text | `#10222a` |

## Configuration

Everything has a local-demo default. For anything else, copy `.env.example` (backend) and `frontend/.env.example` and set:

- `SMARTBANK_DB_URL`, `SMARTBANK_DB_USERNAME`, `SMARTBANK_DB_PASSWORD`
- `SMARTBANK_JWT_SECRET` (32+ characters), `SMARTBANK_JWT_EXPIRATION_MS`
- `SMARTBANK_OFFICER_PASSWORD` for the seeded officer account
- `VITE_API_URL` for the frontend

Extra notes and API samples are in `docs/`.

## Recent banking workflow updates

- Every SmartBank account now exposes the SmartBank IFSC code: `SBNK0000001`.
- Internal SmartBank transfers credit the recipient account and create an incoming ledger entry.
- Customer transaction history includes incoming transfers and marks them as `RECEIVED`.
- Held transfers can be released only with a transfer-specific email OTP or an opaque server-issued credential for a previously OTP-verified browser. Passwords cannot release holds. HIGH-risk transfers never auto-release.
- Customers can use **Forgot password** on the login screen; reset links are delivered to registered email, not displayed in the UI.


## Password reset email

Forgot Password now sends the reset link to the registered email address. The token is never returned in the HTTP response or displayed by the frontend.

For local Gmail testing, create a Google App Password and set these PowerShell environment variables before starting Spring Boot:

```powershell
$env:SMARTBANK_MAIL_USERNAME="yourbanktest@gmail.com"
$env:SMARTBANK_MAIL_PASSWORD="your-16-character-app-password"
$env:SMARTBANK_FRONTEND_URL="http://localhost:5173"
```

For deployment, set the same variables in the hosting platform's environment/secrets settings. Never commit the SMTP password to Git.

## Creating another bank officer

A logged-in `BANK_OFFICER` can create another officer through:

```http
POST http://localhost:8081/api/officer/officers
Authorization: Bearer <current-officer-jwt>
Content-Type: application/json

{
  "username": "officer2",
  "email": "officer2@example.com",
  "password": "Officer@456"
}
```

The new user is automatically created with `BANK_OFFICER` + `ACTIVE`. A normal customer cannot call this endpoint.


## Registration Email Verification
New customer registration now requires Gmail ownership verification. The application accepts only Gmail-format addresses, checks duplicate username/email, sends a 6-digit OTP by email, expires the OTP after 5 minutes, and allows at most 5 incorrect attempts. The customer and savings account are created only after successful OTP verification.

Configure `SMARTBANK_MAIL_USERNAME` and `SMARTBANK_MAIL_PASSWORD` with a Gmail App Password. The Spring Boot Admin Server dependency is not required for SmartBank and has been removed so it does not interfere with the mail sender.


## Deploying (Vercel + separate backend)

Vercel hosts the **frontend** (`frontend/`). The Spring Boot API needs a long-running JVM and MySQL, which Vercel does not provide, so deploy it on a container host (Render, Railway, Fly.io, ...) using the included `Dockerfile`, with a managed MySQL.

1. **Backend**: deploy this folder's `Dockerfile`. Set `SMARTBANK_DB_URL` (e.g. `jdbc:mysql://host:3306/db`), `SMARTBANK_DB_USERNAME`, `SMARTBANK_DB_PASSWORD`, `SMARTBANK_JWT_SECRET`, `SMARTBANK_OFFICER_PASSWORD`, `SMARTBANK_MAIL_USERNAME`, `SMARTBANK_MAIL_PASSWORD`, `SMARTBANK_FRONTEND_URL` (your Vercel URL) and `SMARTBANK_ALLOWED_ORIGINS` (your Vercel URL).
2. **Frontend**: import the repo in Vercel, set **Root Directory = `frontend`**, and add `VITE_API_URL` = the backend's public HTTPS URL. Redeploy after changing it (Vite bakes it in at build time).

## Transfer safeguards

- Risk thresholds: LOW below 40, MEDIUM 40–69, HIGH 70 and above. HIGH always blocks; other transfers are held whenever the assessment requires verification. Possible scam wording (urgent, KYC update, refund, lottery, job fee) triggers a warning and verification even at a LOW score; combined with a new beneficiary it increases the score further.
- MEDIUM risk, verification-required LOW risk, and transfers of INR 10,000 or more to a beneficiary added within 24 hours are held for two hours, then automatically released if account status, balance, beneficiary status and daily limit checks pass. HIGH risk expires after 24 hours without automatic release. Customers can explicitly verify or cancel before expiry.
- Daily limit: INR 100,000 per source account per Indian calendar day by default. Only actual transfer debits count; the limit is checked again under an account write lock at completion, including officer releases.
- Configure `SMARTBANK_DAILY_TRANSFER_LIMIT` and the `SMARTBANK_HOLD_*` and `SMARTBANK_OTP_*` variables in .env.example on the backend. Notification emails and OTP use the existing configured mail relay/SMTP; email failures prevent OTP issuance but never reverse a completed debit. Notifications are saved with the transfer, then email delivery retries up to five times.
- Transactions includes CSV/PDF exports of the current filtered view. SmartBot explains held transfers using allowlisted stored reason codes locally; no balances or account data are passed to Gemini. Legacy holds without reason codes get a generic explanation.
- Transfer audit records are separate from risk reasons; officer-only GET /api/transactions/reference/{reference}/audit shows actor, action, timestamp and request IP (as seen by the server). Existing holds retain their original risk text.
- This demo records external transfers internally; it does not integrate an actual banking settlement network. Email OTP is step-up verification, not phishing-resistant authentication.

### Timed hold operations

The scheduler runs every minute; a transaction row lock serializes releases, cancels and expiry across instances. Account locks serialize debits. Legacy held transfers are converted to manual expiry using creation time, never automatically debited. An explicit support override requires an audited reason. The email cancel link is generated from a random per-hold nonce and server secret; only its hash is compared, and the raw token is never stored or displayed in the notification feed. Configure a strong JWT secret, HTTPS and the correct frontend URL. Existing client-granted device trust is not recognized for hold releases; OTP verification issues a fresh opaque browser credential. The browser stores it locally, and untrusting the device revokes it. Additive schema changes use Hibernate update for this demo; migrate to Flyway before a production banking rollout.


### Identity verification (KYC)
- Email registration creates a customer with `PENDING_KYC` and no savings account. Submit identity details, an unlocked 1–2-page PDF smaller than 50,000 bytes, and a camera-captured JPEG selfie via `POST /api/kyc/submit`; `GET /api/kyc/status` returns the current status and rejection reason.
- Officers review `GET /api/admin/kyc/queue`, view the two files at `/api/admin/kyc/submissions/{submissionId}/files/{ID|SELFIE}`, and approve/reject via the existing endpoints with the submission ID and checklist or rejection reason.
- Only approval creates a savings account (or reuses a legacy account). Row locking prevents duplicate accounts and stale decisions. Unverified legacy customers retain their balances but cannot use banking operations until approved.
- ID PDFs are validated by content and flattened with PDFBox; selfies are decoded and bounded to 5 MiB and 16 megapixels. Both are re-encoded as JPEG without original metadata, randomly named and encrypted using AES-GCM inside a private database table. File views, submissions and decisions record actor, action, time and IP. Images are never sent to SmartBot. The browser requires live camera capture (no file picker); this is not biometric liveness or anti-spoofing verification.
- Set a stable `SMARTBANK_KYC_STORAGE_KEY` (32+ characters) before storing documents; when omitted, the existing JWT secret is used as a fallback. Do not rotate the storage key without migrating ciphertext.
- This is a demonstration, not automated identity or liveness verification. Use synthetic/redacted sample documents only. Production deployment would require formal retention/deletion, identity/liveness controls and security/compliance review.

### Responsive visual assets

SmartBank uses eight original generated illustrations (banking, identity, safety, transfers, savings, activity, empty states and SmartBot) throughout the sign-in, customer and officer screens, dashboard quick actions, section cards, sidebar support, KYC, and notification/empty states. Resolution-independent SVG icons provide consistent cues for navigation, forms and action buttons. The local WebP assets in `frontend/public/art/` have 360px and 720px responsive variants, reserved intrinsic aspect ratios, and decorative alternative text. No external image service or tracking request is used. The banking forms and controls remain separate from the artwork.

Run the visual viewport smoke check with the Vite development server running, using Python Playwright and Chromium: `python frontend/tests/illustration_smoke.py`.


## Enterprise implementation candidate

The enterprise workspace provides institution metadata, membership-scoped staff APIs, email MFA for new privileged roles, versioned policies, separate checker approval, synthetic customer migration, simulated transfers and provider events, internal investigation notes, document retrieval, audit and feedback. Visit /platform for the public overview or use the Enterprise workspace link from the legacy officer portal. Platform and bank administrators require private provisioned credentials; there are no public demo passwords.

All three example organizations are simulated. Existing customer/account/KYC/ledger data stays in the default legacy bank. No real funds settle and no government identity provider is connected. The workspace is not a complete multi-tenant migration of the legacy bank. Read [known limitations](docs/known-limitations.md), [architecture](docs/architecture.md), [requirements traceability](docs/requirements-traceability.md), [customer discovery](docs/customer-discovery.md), [deployment guide](docs/deployment-guide.md), [testing evidence](docs/testing-report.md) and [FDE case study](docs/client-case-study.md) before presenting the project.
