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
Complete locally.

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

## Phase 3 — Payments
Implemented and validated locally.

- Added Payment Service with its own PostgreSQL database and isolated service
  credentials.
- Added persisted `CREATED`, `PROCESSING`, `COMPLETED`, and `REJECTED` states,
  owner/key idempotency, payload-conflict rejection, and owner account checks.
- Ledger postings use a stable payment ID as their idempotency reference.
  Ambiguous ledger timeouts remain `PROCESSING` and can be resumed with the same
  key; the service returns `202` until the outcome is known.
- Ledger now serializes reversal attempts by locking the original journal and
  rejects a second reversal with HTTP 409.
- Added integration coverage for 100 concurrent transfers competing for the
  same funds, retrying a transfer after its ledger commit, concurrent duplicate
  reversals, and Payment Service recovery after a simulated lost ledger response.
- Updated the demo UI and CI workflow to route transfers through Payment Service.
- Automatic background recovery of stuck payments is not implemented yet.

## Phase 4 — Security
Complete locally; GitHub Actions validation is pending.

- Added Keycloak realm import with PKCE browser client, service clients, and
  local demo users.
- Added a Spring MVC API gateway with JWT issuer/audience validation, role
  authorization, service routing, and Redis rate limiting.
- Account, Payment, and Ledger validate JWTs independently. Account ownership
  now comes from the authenticated subject; browser-supplied owner headers were
  removed.
- Service-to-service calls use OAuth2 Client Credentials. Account ownership is
  checked before deposits and statements; payment account checks remain scoped
  to the authenticated owner.
- The UI now authenticates with PKCE and calls APIs only through the gateway.
- Bundled the official `keycloak-js` adapter locally and serves it through the
  gateway, so the browser does not depend on a third-party CDN.

## Validation
- `mvn -B -f services/ledger-service/pom.xml verify` passed in the official
  Maven container: all 5 PostgreSQL integration tests passed.
- `mvn -B -f services/payment-service/pom.xml verify` passed in the official
  Maven container: all 3 PostgreSQL integration tests passed.
- `mvn -B -f services/account-service/pom.xml verify` passed.
- The Phase 1 GitHub Actions run passed all Compose, health, and isolation steps.
- `docker compose config --quiet` passed, and PostgreSQL, Ledger, Account, and
  Payment containers reached healthy status locally.
- Phase 4 containers compiled and reached healthy status, including Keycloak,
  Redis, and the API gateway.
- Verified PKCE browser login, API 401 without a token, 403 for a role mismatch,
  404 for another user's statement, and 429 after exceeding a temporarily
  lowered per-user limit (restored the default limit of 120/minute afterward).
- Verified a token-authenticated deposit, payment transfer, statement lookup,
  and reconciliation with zero ledger drift through the gateway.
- A local API smoke flow created two accounts, deposited funds, completed a
  payment transfer, retried it with the same key, and confirmed one payment ID
  with the expected balances.
- A 100-request concurrent transfer run through Payment Service completed with
  10 transfers accepted, 90 refused, and no payment left in `PROCESSING`.
- Verified the three service users can connect only to their own databases and
  the demo UI origin passes Payment Service's CORS preflight.
- User confirmed the demo flow works locally.
- CI integration suites and the updated authenticated smoke flow are pending
  the next GitHub Actions run.

## Next
Push the Phase 4 changes and confirm GitHub Actions before starting Phase 5.
Automatic background recovery of payments left `PROCESSING` remains future work.
