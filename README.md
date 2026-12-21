# ForPay

Educational payments simulation. **No real money. No authentication: run on localhost only.**

## Run (Windows with Docker Desktop)
    copy .env.example .env
    docker compose up --build
Open http://localhost:8080. Health: http://localhost:8080/actuator/health

The Compose stack creates separate `forpay_ledger`, `forpay_account`, and
`forpay_payment` databases with separate service users. Account Service runs at
`http://localhost:8081`, Payment Service at `http://localhost:8082`, and Ledger
Service with its demo UI at `http://localhost:8080`. Payment Service health:
`http://localhost:8082/actuator/health`.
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
3. Select it as source and the other as destination, then run 100 concurrent transfers of 10.00. Expected: 10 approved, 90 refused.
4. Reconcile. Expected: totalBalance 0 and driftedAccounts 0.

## Scope of this version
Three services: `account-service` owns account metadata, `payment-service`
persists transfer states and orchestrates retries, and `ledger-service` owns
balances, deposits, transfers, reversals, statements, idempotency, and double
entry. Payment requests are owner-scoped with the development-only
`X-ForPay-Owner` header. Ambiguous ledger responses remain `PROCESSING`; retrying
with the same key safely resumes the same ledger posting. The Ledger Service
uses JDBC instead of JPA to keep locking explicit.

Not implemented: account blocking, fraud-review states, automatic background
recovery of stuck payments, Keycloak, gateway, Kafka, fraud, notifications,
audit, broad automated coverage, advanced observability, and cloud deployment.
CI runs service integration tests and a payment smoke flow.

The documents in `docs/` describe the target design, not this version.
