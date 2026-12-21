# ForPay

Educational payments simulation. **No real money. No authentication: run on localhost only.**

## Run (Windows with Docker Desktop)
    docker compose up --build
Open http://localhost:8080. Health: http://localhost:8080/actuator/health

## Try it
1. Create two accounts.
2. Deposit 100.00 into the first (select it as destination).
3. Select it as source and the other as destination, then run 20 concurrent transfers of 10.00. Expected: 10 approved, 10 refused.
4. Reconcile. Expected: totalBalance 0 and driftedAccounts 0.

## Scope of this version
One service (`ledger-service`) with accounts, deposits, transfers, reversals, statement, idempotency and double entry.
It uses JDBC instead of JPA to keep locking explicit.

Not implemented: separate microservices, payments endpoint, account blocking, state machine, Keycloak, gateway, Kafka, fraud, notifications, audit, observability, automated tests, CI/CD, cloud.

The documents in `docs/` describe the target design, not this version.
