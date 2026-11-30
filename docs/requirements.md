# System Requirements — Rizwill Apartelle Boarding House Management System

## Problem Statement

Day-to-day boarding house operations previously depended on handwritten notebooks, paper receipts, spreadsheets, and Messenger/Viber chats. That caused missed overdue balances, duplicate or unverified GCash/bank payment references, untracked maintenance approvals and spending, unscreened visitors, and no immutable audit history.

## Target Users & Access Model

- **Landlord:** Full administrative access across all modules, including staff account management, centralized system settings, room creation and rate/capacity edits, repair approval/rejection/cancellation, sensitive financial/security overrides (bill edit/void/delete, payment edit/delete, blocklist edit/lift, visitor edit/delete), and read-only Audit Trail inspection.
- **Caretaker:** Operational access for day-to-day tasks—room operational status toggles (`AVAILABLE` ↔ `UNAVAILABLE`), tenant management, generating bills, recording payments/receipts, submitting/dispatching/completing repairs (with ownership restrictions on edits/resubmissions, Landlord auto-approve ceiling, and configurable overrun cap), individual visitor check-in/out, and adding blocklist entries.
- **Account Model:** Internal staff accounts only. There is no public self-registration and no tenant portal. The initial Landlord account is bootstrapped on startup (configured via environment variables; forced password change defaults to enabled in production).

## Functional Requirements

1. **Authentication, Accounts & Audit Trail (`AUTH-01` – `AUTH-05`)**
   - Stateless JWT authentication with immediate revocation (`tokenVersion`) on logout, password change, email change, or account disable.
   - Server-side `mustChangePassword` enforcement (`403 PASSWORD_CHANGE_REQUIRED` across protected routes until a temporary/bootstrapped password is changed).
   - Disabled-account check evaluates password correctness first (`401` on wrong password, `403` disabled notice on correct password), with constant-time dummy BCrypt verification and uniform `401` errors on unknown emails.
   - 5 failed login attempts lock an active account for 10 minutes (`423`), backed by endpoint rate limiting (`429 RATE_LIMIT_EXCEEDED`) across login and password-reset endpoints.
   - Password reset via single-use, 30-minute expiring tokens (`POST /api/auth/validate-reset-token`, strong password rules, 72-byte cap, no reuse, SMTP email delivery with zero raw token exposure in API responses or logs).
   - Updating sign-in email requires confirming `currentPassword`, revokes prior tokens, and refreshes the active JWT session.
   - Landlord creates/edits/disables/re-enables Caretakers and issues temporary passwords requiring change on next sign-in.
   - Immutable, transactionally atomic Audit Trail logging sensitive domain mutations alongside security events (`LOGIN_FAILED`, `ACCOUNT_LOCKED`, `PASSWORD_CHANGE`, `PASSWORD_RESET_REQUEST`, `PASSWORD_RESET_COMPLETE`, `SETTING_UPDATE`, and all `VISITOR_EDIT` flag changes) with old/new JSON diffs.
2. **Rooms & Tenants (`ROOM-01`, `TEN-01`, `TEN-02`)**
   - Landlord-managed room creation and master-data editing (`POST` / `PUT /api/rooms`) with normalized room-number uniqueness, capacity (`1–20`), monthly rate (`₱0.01–₱500,000.00`), aligned form layouts, and automatic `AVAILABLE` ↔ `OCCUPIED` transitions; Caretakers can view rooms and toggle `AVAILABLE` ↔ `UNAVAILABLE`.
   - Tenant profiles with Philippine mobile validation (`09`/`+639`, fake-number blocking), paired emergency contact validation, pessimistic/optimistic concurrency-locked room assignment/transfer/move-out, and non-blocking move-out displaying unpaid balance warnings.
3. **Billing, Payments, Overdue Tracking & Settings (`BILL-01` – `BILL-06`)**
   - Centralized Landlord **Settings** (`/settings`) for configurable 4-decimal electricity and water rates (`₱/kWh`, `₱/m³`), default monthly billing due day, repair auto-approve ceiling (`repair_auto_approve_limit`), and Caretaker cost overrun tolerance (`%`).
   - Single and bulk monthly billing (`Generate Monthly Bills`) supporting fixed amounts or **Meter Readings** calculation (carrying forward the previous non-voided reading for the tenant's current room, with explicit decimal bounds), split rent, move-in/move-out month guards, void/unpaid-delete workflows, and formula-hardened CSV exports (capped at 10,000 rows).
   - Concurrency-safe (`PESSIMISTIC_WRITE`, `@Version`), idempotent (`billId`/`actorId`/payload-scoped `Idempotency-Key`), and receipt-sequence-safe (`REQUIRES_NEW` bootstrap) payment recording for Cash and non-Cash PH channels.
   - Flexible `9–35` character alphanumeric payment reference validation supporting auto-stripped whitespace across GCash-to-GCash, InstaPay Trace Numbers, PESONet Trace Numbers, and Receiving Bank Reference Numbers, blocking fake/duplicate references.
   - Sequential Official Receipts (`OR-YYYYMM-XXXX`), grouped Overdue Bills view, shift handover totals, and printable Tenant Statements of Account.
4. **Repairs & Approvals (`MAINT-01` – `MAINT-04`)**
   - Repair requests supporting dynamic auto-approval at or below `repair_auto_approve_limit` (default `₱500.00`), Landlord urgent-first approval queue, reject/resubmit history (resubmissions of rejected repairs always require Landlord approval), Caretaker edit/resubmit ownership enforcement (`reportedBy`), technician dispatch, completion cost tracking, configurable Caretaker overrun tolerance, and concurrency-locked transitions.
5. **Visitors & Blocklist (`VIS-01` – `VIS-04`)**
   - Individual visitor check-in (one visitor per log entry, physical ID visual verification checkbox without storing ID numbers, optional contact number, no Companions field), returning autocomplete with keyboard navigation, instant blocklist screening (auto-saving `DENIED` on exact phone/name or fake phone; interactive warning modal on near-matches), time-out tracking, and phone masking on lists.
   - Permanent/expiring blocklists with Landlord-only edit and ban lift controls, read-only list retrieval, and brief scannable form helper text across all inputs.
6. **Dashboard (`DASH-01`)**
   - Daily overview displaying room KeyTags, occupancy summary, monthly expected vs. collected income, overdue bills, pending repair approvals, visitors inside, and denied check-ins today.

## Non-Functional Requirements

- **Timezone & Currency:** All dates/times operate in `Asia/Manila`; monetary values use Philippine Peso (`₱`) with `HALF_UP` 2-decimal precision (`4`-decimal precision for unit utility rates).
- **Security & Configuration Hygiene:** Environment-separated configuration (`application.properties` requires env vars, enforces JWT secret strength at startup, disables localhost CORS wildcarding, and sets `ddl-auto=validate`; local development uses `application-dev.properties`).
- **Atomicity & Performance:** Multi-step mutations and audit logs execute transactionally with `@Version` / `PESSIMISTIC_WRITE` locks; paginated queries use `@EntityGraph` fetch plans and bounded CSV/suggestion lookups.
- **Usability, Resilience & Responsiveness:** Consistent ledger UI across desktop (`1280px+`) and mobile (`390px`) viewports without numeric input spinner steppers, route-level `React.lazy` code splitting behind an `ErrorBoundary`, transient-network session recovery, accessible native `<dialog>` busy locking, `>= 44px` interactive targets, and print-ready receipts/statements.
