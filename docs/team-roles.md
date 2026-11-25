# Team Roles & Ownership — Rizwill Apartelle

Repository: https://github.com/xyrexantallan/Rizwill-Apartelle-Management-System  
Trello Board: https://trello.com/b/7Hx5t615/rizwill-apartelle-boarding-house-management-system

## Team Roster & Feature Ownership

| Developer | Primary Feature Ownership | Shared Responsibilities |
|---|---|---|
| **Xyrex Antallan** | Visitors & Blocklist (`VIS-01`, `VIS-02`, `VIS-03`) | Project Setup (`SETUP-01`), Authentication (`AUTH-01` – `AUTH-04`), Dashboard & Shell (`DASH-01`), Rooms & Tenants |
| **Lance Christian Aropo** | Repairs & Approvals / Maintenance (`MAINT-01`, `MAINT-02`, `MAINT-03`) | Authentication, Dashboard, Rooms (`ROOM-01`), Tenants (`TEN-02`), Accounts & Audit Trail |
| **Jose Alejandro Mata (Andro Mata)** | Billing, Payments, Overdue Bills, Receipts & Statements (`BILL-01` – `BILL-04`) | Authentication (`AUTH-03`), Dashboard, Rooms, Tenants (`TEN-01`), Accounts & Audit Trail |

## Review Matrix

- Every Pull Request into `main` requires at least **one peer reviewer** before merge.
- Feature owners cross-review each other's modules (for example: Visitors PRs reviewed by Lance or Andro; Maintenance PRs reviewed by Xyrex or Andro; Billing/Payments PRs reviewed by Xyrex or Lance) alongside passing backend integration tests and frontend lint/build checks.
