# System Requirements — Rizwill Apartelle Boarding House Management System

## Problem Statement

Day-to-day boarding house operations previously depended on handwritten notebooks, paper receipts, spreadsheets, and Messenger/Viber chats. That caused missed overdue balances, duplicate or unverified GCash/bank payment references, untracked maintenance approvals and spending, unscreened visitors, and no immutable audit history.

## Target Users & Access Model

- **Landlord:** Full administrative access across all modules, including staff account management, repair approval/rejection/cancellation, auto-approve ceiling configuration, sensitive financial/security overrides (bill edit/void/delete, payment edit/delete, blocklist lift, visitor edit/delete), and read-only Audit Trail inspection.
- **Caretaker:** Operational access for day-to-day tasks—room and tenant management, generating bills, recording payments/receipts, submitting/dispatching/completing repairs (subject to the Landlord auto-approve threshold and +20% overrun guard), logging visitors, and adding blocklist entries.
- **Account Model:** Internal staff accounts only. There is no public self-registration and no tenant portal. The initial Landlord account is bootstrapped on startup.

## Functional Requirements

1. **Authentication, Accounts & Audit Trail (`AUTH-01` – `AUTH-04`)**
   - Stateless JWT authentication with immediate revocation (`tokenVersion`) on logout, password change, or account disable.
   - Disabled-account check evaluates password correctness first (`401` on wrong password, `403` disabled notice on correct password).
   - 5 failed login attempts lock an active account for 10 minutes (`423`).
   - Password reset via single-use, 30-minute expiring tokens (strong password rules, 72-byte cap, no reuse).
   - Landlord creates/edits/disables/re-enables Caretakers and issues temporary passwords requiring change on next sign-in.
   - Immutable, transactionally atomic Audit Trail logging sensitive mutations with old/new JSON diffs.
2. **Rooms & Tenants (`ROOM-01`, `TEN-01`, `TEN-02`)**
   - Room management with normalized room-number uniqueness, capacity (`1–20`), monthly rate (`₱0.01–₱500,000.00`), and automatic `AVAILABLE` ↔ `OCCUPIED` transitions.
   - Tenant profiles with Philippine mobile validation (`09`/`+639`, fake-number blocking), paired emergency contact validation, atomic room assignment/transfer, and non-blocking move-out displaying unpaid balance warnings.
3. **Billing, Payments & Overdue Tracking (`BILL-01` – `BILL-04`)**
   - Single and bulk monthly billing with split rent, optional electric/water meter calculations, move-in/move-out month guards, void/unpaid-delete workflows, and formula-safe CSV exports.
   - Concurrency-safe (`PESSIMISTIC_WRITE`) and idempotent payment recording for Cash, GCash (9–13 digits), and Bank Transfer (6–30 alnum with ≥1 digit), blocking fake/duplicate reference numbers.
   - Sequential Official Receipts (`OR-YYYYMM-XXXX`), grouped Overdue Bills view, shift handover totals, and printable Tenant Statements of Account.
4. **Repairs & Approvals (`MAINT-01` – `MAINT-03`)**
   - Repair requests supporting dynamic auto-approval at or below `repair_auto_approve_limit` (default `₱500.00`), Landlord urgent-first approval queue, reject/resubmit history, technician dispatch, completion cost tracking, and a Caretaker +20% overrun cap.
5. **Visitors & Blocklist (`VIS-01` – `VIS-03`)**
   - Visitor check-in with returning autocomplete, instant blocklist screening (auto-saving `DENIED` on exact phone/name or fake phone; interactive warning modal on near-matches), time-out tracking, phone masking on lists, and permanent/expiring blocklists with Landlord-only ban lift.
6. **Dashboard (`DASH-01`)**
   - Daily overview displaying room KeyTags, occupancy summary, monthly expected vs. collected income, overdue bills, pending repair approvals, visitors inside, and denied check-ins today.

## Non-Functional Requirements

- **Timezone & Currency:** All dates/times operate in `Asia/Manila`; monetary values use Philippine Peso (`₱`) with `HALF_UP` 2-decimal precision.
- **Atomicity:** Multi-step mutations (payments + bill totals, tenant assignment + room occupancy, sensitive actions + audit logs) execute atomically inside database transactions.
- **Usability & Responsiveness:** Consistent ledger UI across desktop (`1440px`) and mobile (`390px`) viewports with `>= 44px` interactive targets and print-ready receipts/statements.
