# System Architecture — Rizwill Apartelle Boarding House Management System

## Technology Stack

- **Backend:** Java 17, Spring Boot 4.2.0, Spring Web MVC, Spring Security, Stateless JWT (`jjwt 0.12.6`), Spring Data JPA / Hibernate, Jakarta Validation, Spring Mail, Spring Boot Actuator, Maven Wrapper (`mvnw.cmd`)
- **Database:** MySQL 8.0 / MariaDB (runtime); H2 in MySQL compatibility mode (automated integration/unit tests)
- **Frontend:** React 19, JavaScript (JSX), Vite 8, React Router 7, Lucide React, `@fontsource/zilla-slab`, `@fontsource/hanken-grotesk`, `oxlint`

## High-Level Architecture

```text
React 19 Feature-Based SPA (Vite, Port 5173)
   │  HTTPS / REST JSON (Bearer JWT)
   ▼
Spring Boot 4.2.0 API (Port 8080)
   ├── Security/      Stateless JWT filter, tokenVersion check, Role RBAC
   ├── Controller/    REST endpoints + Jakarta @Valid request DTO validation
   ├── Service/       Transactional business rules & PESSIMISTIC_WRITE locks
   ├── Repository/    Spring Data JPA + Specifications
   └── Entity/ & Enum/ Relational schema mapped to 9 MySQL 8.0 tables
```

## Directory Layout

```text
├── .env.example
├── .gitignore
├── CONTRIBUTING.md
├── docs/
│   ├── architecture.md
│   ├── requirements.md
│   ├── setup-guide.md
│   └── team-roles.md
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/rizwill/rizwill_apartelle/
│       │   ├── Common/       # GlobalExceptionHandler, BusinessRuleException, normalizers, validators
│       │   ├── Controller/   # 12 REST controllers
│       │   ├── Dto/          # Request/response records
│       │   ├── Entity/       # 9 core JPA entities (users, password_reset_tokens, rooms, tenants, bills, payments, repair_requests, visitor_logs, blocklist_entries)
│       │   ├── Enum/         # Domain enums (Role, RoomStatus, RoomType, TenantStatus, BillStatus, PaymentMethod, RepairCategory, RepairPriority, RepairStatus, VisitorEntryStatus, BlocklistReasonCategory, BlocklistStatus)
│       │   ├── Repository/   # Spring Data JPA repositories
│       │   ├── Security/     # JWT & Spring Security config
│       │   └── Service/      # Transactional domain services
│       ├── main/resources/application.properties
│       └── test/             # Isolated H2 test profile + unit & integration test suites
└── frontend/
    ├── package.json
    ├── vite.config.js
    ├── public/
    │   └── favicon.svg
    └── src/
        ├── app/              # App.jsx root router & shell composition
        ├── features/         # Feature-scoped React modules (pages, components, utils, index barrel)
        │   ├── auth/         # LoginPage, ForgotPasswordPage, ResetPasswordPage
        │   ├── billing/      # BillingPage, OverdueBillsPage, PaymentsPage, ReceiptPage, TenantStatementPage + billing/payment modals & helpers
        │   ├── dashboard/    # DashboardPage
        │   ├── repairs/      # RepairRequestsPage, RepairApprovalsPage, RepairFormModal, RepairDetailModal, RepairWorkflowModals, repairHelpers
        │   ├── rooms/        # RoomsPage
        │   ├── tenants/      # TenantsPage
        │   ├── users/        # UsersPage, MyAccountPage
        │   └── visitors/     # VisitorLogPage, BlocklistPage, VisitorCheckInModal, VisitorDetailModal, visitorHelpers
        ├── shared/           # Cross-feature code shared across modules
        │   ├── api/          # Fetch wrapper with JWT header & ApiError parsing
        │   ├── components/   # Shared UI primitives & AppShell layout
        │   ├── context/      # AuthContext & useAuth hook
        │   ├── hooks/        # Shared React hooks (usePaginatedResource)
        │   └── utils/        # Asia/Manila dates, Peso formatting, input validators
        ├── styles/           # index.css entry, design tokens, base, component, module & print CSS
        └── main.jsx          # Vite / React DOM entry point
```

## Key Architectural Patterns

- **Stateless Session Revocation:** `User.tokenVersion` is embedded in each JWT and verified on authenticated requests, enabling immediate sign-out upon logout, password change, temporary password reset, or account disable.
- **Feature-Based React Architecture:** Each domain owns a folder under `src/features/<feature>/` containing focused route pages, modal/section subcomponents, and feature utilities re-exported through an `index.js` barrel. Cross-feature primitives, hooks, API helpers, and auth context live under `src/shared/`, and `src/app/App.jsx` imports route components cleanly with React Router guards (`RequireAuth`, `RequireLandlord`).
- **Core React Concepts Applied Cleanly:** Uses standard React Hooks (`useState`, `useEffect`, `useRef`, `useMemo`, `useCallback`, `usePaginatedResource`, `useAuth`), Context-based global auth state (`AuthContext`), declarative `react-router-dom` routing (`useParams`, `useSearchParams`, `useNavigate`, `NavLink`), and a centralized REST fetch client (`apiGet`/`apiPost`/`apiPut`/`apiPatch`/`apiDelete`).
- **Concurrency & Data Integrity:** Payment creation acquires a `PESSIMISTIC_WRITE` row lock on the target `Bill` and verifies remaining balance before generating receipts, and repair/tenant/room updates protect concurrent transitions cleanly.
