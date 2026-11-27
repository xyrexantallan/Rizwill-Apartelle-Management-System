# Rizwill Apartelle — Boarding House Management System

## Summary

Rizwill Apartelle — Boarding House Management System is a full-stack web application that centralizes room, tenant, billing, payment, repair, visitor, and audit management. It replaces scattered notebooks, paper receipts, spreadsheets, and Messenger/Viber threads with a single source of truth.

## Problem

Boarding house owners currently track rooms, tenants, utility charges, and repairs across handwritten logbooks, spreadsheets, and chat threads. Manual computations, unverified GCash/bank payment references, untracked maintenance approvals, and paper visitor logs lead to billing disputes, collection gaps, and security blind spots. There is no reliable audit trail and no quick way to answer basic operational questions such as how much was collected this month or which bills are overdue.

## Target Users

- **Landlord:** Full access across all modules, including User Management, Audit Trail, Repair Approvals, auto-approve limit settings, and sensitive edits/voids/deletions.
- **Caretaker:** Operational access for rooms, tenants, billing, payments, repair submissions/completions (within the +20% cost-overrun guard), visitor check-ins, and adding blocklist entries.

_Note: There is no public self-registration and no tenant portal. The initial Landlord account is bootstrapped automatically on first startup._

## Features

- **Dashboard:** Room occupancy overview, monthly expected vs. collected income, pending repair approvals, overdue bills, and visitors currently inside.
- **Room Management:** Add, view, update, and toggle room status with normalized room-number uniqueness and automatic `AVAILABLE` / `OCCUPIED` tracking.
- **Tenant Management:** Register, update, assign/transfer rooms, and move out tenants (with non-blocking unpaid-balance warnings), validated PH mobile numbers, and paired emergency contacts.
- **Utility Meter Reading & Billing:** Generate single or bulk monthly bills with auto-computed electricity/water consumption, move-in/out month guards, and CSV exports.
- **Payments & Receipts:** Record Cash, GCash (9–13 digits), and Bank Transfer (6–30 alphanumeric) payments with live duplicate/format reference checks and printable Official Receipts (`OR-YYYYMM-XXXX`).
- **Overdue Bills & Statements:** Tenant-grouped overdue tracking sorted oldest-first with copyable reminders, plus printable Tenant Statements of Account.
- **Repairs & Approvals:** Log, auto-approve (configurable `₱500.00` ceiling) or submit for Landlord approval, dispatch repairers, and record completion costs.
- **Visitor Log & Blocklist:** Fast visitor check-in with autocomplete, automatic blocklist screening (`DENIED` on exact/fake match, confirmation warning on near-match), time-out tracking, and permanent/expiring bans.
- **Role-Based Access & Audit Trail:** Stateless JWT auth with lockout, single-use password reset links, password security rules, and an immutable read-only Audit Trail with field diffs.

## Tech Stack

- **Backend:** Java 17, Spring Boot 4.2.0, Spring Security, Stateless JWT (`jjwt 0.12.6`), Spring Data JPA / Hibernate, Jakarta Validation, Maven Wrapper
- **Database:** MySQL 8.0 / MariaDB (XAMPP) for runtime; H2 (MySQL compatibility mode) for automated tests
- **Frontend:** React 19, JavaScript (JSX), Vite 8, React Router 7, Lucide React, `oxlint`

## Team

| Name                  | Role      | Assigned Feature                                                        |
| :-------------------- | :-------- | :---------------------------------------------------------------------- |
| Xyrex Antallan        | Developer | Visitors & Blocklist _(shared: Auth, Dashboard, Rooms, Tenants, Audit)_ |
| Lance Christian Aropo | Developer | Repairs & Approvals _(shared: Auth, Dashboard, Rooms, Tenants, Audit)_  |
| Jose Alejandro Mata   | Developer | Billing & Payments _(shared: Auth, Dashboard, Rooms, Tenants, Audit)_   |

## Setup Steps

1. Start **MySQL 8.0** (or **XAMPP MariaDB**) on port `3306`. Verify database credentials and optional `.env` overrides in `backend/src/main/resources/application.properties` (`APP_SEED_DEMO_DATA=false` keeps a clean-slate database with only the Landlord account; set `APP_SEED_DEMO_DATA=true` to seed sample data).
2. Run the backend test suite (`cd backend` then `.\mvnw.cmd test` — runs all 49 tests against an isolated H2 database).
3. Start the Spring Boot backend (`cd backend` then `.\mvnw.cmd spring-boot:run`) so the API is live at `http://localhost:8080`.
4. In a new terminal, go to `frontend`, run `npm install`, then run `npm run dev` and open `http://localhost:5173`.

## Task Board

[Trello Board](https://trello.com/b/7Hx5t615/rizwill-apartelle-boarding-house-management-system)
