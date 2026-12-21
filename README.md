# ForPay

Educational payments simulation. **No real money. No authentication: run on localhost only.**

## Run (Windows with Docker Desktop)
    copy .env.example .env
    docker compose up --build
Open http://localhost:8080. Health: http://localhost:8080/actuator/health

The Compose stack creates separate `forpay_ledger` and `forpay_account` databases
with separate service users. Only the ledger service is implemented in this phase.
The credentials in `.env.example` are for local development only; keep `.env` out
of version control and replace them if exposing any service beyond localhost.
The isolated database setup uses a new `forpay_pgdata_phase1` volume; any existing
`forpay_pgdata` volume is left untouched.

## Try it
1. Create two accounts.
2. Deposit 100.00 into the first (select it as destination).
3. Select it as source and the other as destination, then run 20 concurrent transfers of 10.00. Expected: 10 approved, 10 refused.
4. Reconcile. Expected: totalBalance 0 and driftedAccounts 0.

## Scope of this version
One service (`ledger-service`) with accounts, deposits, transfers, reversals, statement, idempotency and double entry.
It uses JDBC instead of JPA to keep locking explicit.

Not implemented: separate account and payment services, payments endpoint,
account blocking, transaction state machine, Keycloak, gateway, Kafka, fraud,
notifications, audit, advanced observability, automated test suites, and cloud
deployment. Basic CI smoke validation is included for the foundation phase.

The documents in `docs/` describe the target design, not this version.
