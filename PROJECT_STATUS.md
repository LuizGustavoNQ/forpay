# ForPay project status

## Phase 0 — Planning
Complete. Requirements, MVP scope, target architecture, financial domain,
consistency, idempotency, security, risks, roadmap, and acceptance criteria are
documented in `docs/architecture/`.

## Phase 1 — Foundation
Implementation in progress; acceptance is not yet verified.

- Existing single Spring Boot ledger service and PostgreSQL migration retained.
- Compose now provisions isolated `forpay_ledger` and `forpay_account` databases
  with distinct service credentials.
- Added container health checks and a GitHub Actions smoke workflow.
- Credentials in `.env.example` are local-only defaults.

## Validation pending
- Docker Compose build and startup, including `/actuator/health`.
- Database isolation (ledger user must not connect to the account database).
- GitHub Actions run after these changes are pushed.

Docker Desktop processes are running and the active context is `desktop-linux`,
but engine requests did not respond during validation. Compose file parsing did
pass. No image build, health check, database isolation check, or application test
is reported as passed.

## Next
Start Docker Desktop, validate the Phase 1 acceptance checks, then proceed to
Phase 2 (core banking) only after Phase 1 is verified.
