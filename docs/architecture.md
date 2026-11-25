# System Architecture — Rizwill Apartelle Boarding House Management System

## Technology Stack

- **Backend:** Java 17, Spring Boot 4.2.0, Spring Web MVC, Spring Security, Stateless JWT (`jjwt 0.12.6`), Spring Data JPA / Hibernate, Jakarta Validation, Spring Mail, Spring Boot Actuator, Maven Wrapper (`mvnw.cmd`)
- **Database:** MySQL 8.0 / MariaDB (runtime); H2 in MySQL compatibility mode (automated integration/unit tests)
- **Frontend:** React 19, JavaScript (JSX), Vite 8, React Router 7, Lucide React, `@fontsource/zilla-slab`, `@fontsource/hanken-grotesk`, `oxlint`

## High-Level Architecture

```text
React 19 SPA (Vite, Port 5173)
   │  HTTPS / REST JSON (Bearer JWT + Idempotency-Key)
   ▼
Spring Boot 4.2.0 API (Port 8080)
   ├── Security/      Stateless JWT filter, tokenVersion check, Role RBAC
   ├── Controller/    REST endpoints + Jakarta @Valid request DTO validation
   ├── Service/       Transactional business rules, PESSIMISTIC_WRITE locks, AuditService
   ├── Repository/    Spring Data JPA + Specifications
   └── Entity/        Relational schema mapped to MySQL 8.0
```

## Directory Layout

```text
├── .env.example
├── .gitignore
├── CONTRIBUTING.md
├── docs/
│   ├── architecture.md
│   ├── requirements.md
│   └── team-roles.md
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/rizwill/rizwill_apartelle/
│       │   ├── Common/       # GlobalExceptionHandler, BusinessRuleException, normalizers, validators, CsvUtils
│       │   ├── Controller/   # 14 REST controllers
│       │   ├── Dto/          # Request/response records
│       │   ├── Entity/       # JPA entities & enums
│       │   ├── Repository/   # Spring Data JPA repositories
│       │   ├── Security/     # JWT & Spring Security config
│       │   ├── Seed/         # LandlordBootstrap & opt-in DemoDataSeeder
│       │   └── Service/      # Transactional domain services
│       ├── main/resources/application.properties
│       └── test/             # Isolated H2 test profile + unit & integration test suites
└── frontend/
    ├── package.json
    ├── vite.config.js
    └── src/
        ├── api/              # Fetch wrapper with JWT header & ApiError parsing
        ├── components/       # Shared ledger UI primitives & AppShell layout
        ├── context/          # AuthContext & useAuth hook
        ├── pages/            # Feature pages & page-scoped helpers
        ├── styles/           # Design tokens, base, component, module & print CSS
        └── utils/            # Asia/Manila dates, Peso formatting, input validators
```

## Key Architectural Patterns

- **Stateless Session Revocation:** `User.tokenVersion` is embedded in each JWT and verified on authenticated requests, enabling immediate sign-out upon logout, password change, temporary password reset, or account disable.
- **Transactional Audit Trail:** `AuditService.record(...)` participates in the caller's active transaction (`Propagation.REQUIRED`) so domain mutations and `audit_logs` rows commit or roll back together.
- **Concurrency & Idempotency:** Payment creation acquires a `PESSIMISTIC_WRITE` row lock on the target `Bill`, verifies remaining balance, increments `receipt_sequences`, and honors `Idempotency-Key` headers to prevent double-charges.
