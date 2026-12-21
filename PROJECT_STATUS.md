# ForPay project status

## Phase 0 — Planning
Complete. Requirements, MVP scope, target architecture, financial domain,
consistency, idempotency, security, risks, roadmap, and acceptance criteria are
documented in `docs/architecture/`.

## Phase 1 — Foundation
Complete. The GitHub Actions run for commit `d2e4c40` passed Compose validation,
container build/startup, `/actuator/health`, and the database isolation check.

- Existing single Spring Boot ledger service and PostgreSQL migration retained.
- Compose now provisions isolated `forpay_ledger` and `forpay_account` databases
  with distinct service credentials.
- Compose uses a fresh `forpay_pgdata_phase2` volume for this schema transition;
  previously initialized volumes are preserved.
- Added container health checks and a GitHub Actions smoke workflow.
- Credentials in `.env.example` are local-only defaults.

## Phase 2 — Core banking
In progress.

- Added Account Service with its own database, development owner scoping,
  idempotent account creation, retryable `PENDING` activation, and startup import
  for legacy account metadata.
- Ledger Service now owns ledger accounts, balances, statements, and postings.
- Kept the former account-name column as nullable `legacy_name` during migration
  so existing ledger data is not deleted.
- Added an internal Ledger API for account opening and balance lookup.
- Updated the demo UI and CI smoke workflow to create an account and deposit.
- Added PostgreSQL integration tests for idempotent deposits and the deferred
  double-entry constraint.

## Validation
- `mvn -B -DskipTests -f services/ledger-service/pom.xml verify` passed:
  Ledger Service and its integration tests compile and package.
- `mvn -B -f services/account-service/pom.xml verify` passed.
- The Phase 1 GitHub Actions run passed all Compose, health, and isolation steps.
- `docker compose config --quiet` passed.
- Docker Desktop's engine service is currently stopped and could not be started
  with the current Windows permissions. Running Testcontainers stalled while
  detecting Docker, so the PostgreSQL integration tests and multi-service
  Compose smoke checks have not run after these changes. The updated CI workflow
  will run them after the changes are pushed.

## Next
Compile both services, validate the Compose stack and integration tests, then
continue with the remaining Phase 2 account and ledger acceptance criteria.
