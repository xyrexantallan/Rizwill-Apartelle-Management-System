# Contributing to Rizwill Apartelle — Boarding House Management System

Repository: https://github.com/xyrexantallan/Rizwill-Apartelle-Management-System  
Trello Board: https://trello.com/b/7Hx5t615/rizwill-apartelle-boarding-house-management-system

## Branching Model

- **`main`**: Always holds stable, reviewed, and tested code (protected branch — do not push directly to `main`).
- **Feature branches**: `feature/<issue-or-card>-<short-name>` (e.g., `feature/auth-01-login`, `feature/vis-01-checkin-screening`, `feature/bill-01-monthly-billing`).
- **Bug-fix branches**: `fix/<issue-or-card>-<short-name>` (e.g., `fix/bill-03-ref-check`, `fix/nav-scroll-reset`).

## Commit Convention

Use [Conventional Commits](https://www.conventionalcommits.org/) linked to the corresponding Trello card / GitHub issue:

- `feat(<scope>): <short imperative summary>` — new feature or capability
- `fix(<scope>): <short imperative summary>` — bug fix
- `chore(<scope>): <short imperative summary>` — project setup, configuration, maintenance
- `test(<scope>): <short imperative summary>` — adding or expanding automated tests
- `docs(<scope>): <short imperative summary>` — documentation updates

## Pull Request & Review Workflow

1. Pull the latest `main` before starting work (`git checkout main && git pull origin main`).
2. Create your `feature/...` or `fix/...` branch and implement only the scoped card/issue changes.
3. Run verification checks before pushing:
   ```powershell
   cd backend; .\mvnw.cmd test
   cd frontend; npm run lint; npm run build
   ```
4. Open a Pull Request targeting `main`, reference the Trello card URL / GitHub issue, and assign at least one peer reviewer from the team.
5. Merge only after checks pass and peer review is approved.

## Security Rules

- **Never commit real secrets** (`.env`, database passwords, JWT production secrets, SMTP credentials, OAuth `credentials.json`, or `token.json`).
- Keep `.env.example` strictly limited to placeholder values.
