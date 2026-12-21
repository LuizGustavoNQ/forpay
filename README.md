# ForPay

Educational payments simulation. **No real money. No authentication: run on localhost only.**

## Run (Windows with Docker Desktop)
    copy .env.example .env
    docker compose up --build
Open http://localhost:8080. Health: http://localhost:8080/actuator/health

The Compose stack creates separate `forpay_ledger` and `forpay_account` databases
with separate service users. Account Service runs at `http://localhost:8081`;
Ledger Service and its demo UI run at `http://localhost:8080`.
The credentials in `.env.example` are for local development only; keep `.env` out
of version control and replace them if exposing any service beyond localhost.
The isolated database setup uses a fresh `forpay_pgdata_phase2` volume so the
PostgreSQL initialization script can create service users with the current
`.env` credentials. Existing `forpay_pgdata` and `forpay_pgdata_phase1` volumes
are left untouched.

The demo UI sends a development-only owner ID in `X-ForPay-Owner`; this is not
authentication. Browser sessions use the same local demo owner by default.
Account Service owns account metadata, while Ledger Service owns balances and
immutable entries. Legacy account names are imported into Account Service when it
starts and are retained as a migration backup in the Ledger database.

## Try it
1. Create two accounts.
2. Deposit 100.00 into the first (select it as destination).
3. Select it as source and the other as destination, then run 20 concurrent transfers of 10.00. Expected: 10 approved, 10 refused.
4. Reconcile. Expected: totalBalance 0 and driftedAccounts 0.

## Scope of this version
Two services: `account-service` owns account metadata and `ledger-service` owns
balances, deposits, transfers, reversals, statements, idempotency, and double
entry. The Ledger Service uses JDBC instead of JPA to keep locking explicit.

Not implemented: Payment Service, account blocking, transaction state machine,
Keycloak, gateway, Kafka, fraud, notifications, audit, broad automated coverage,
advanced observability, and cloud deployment. CI runs ledger integration tests
and service smoke checks.

The documents in `docs/` describe the target design, not this version.
