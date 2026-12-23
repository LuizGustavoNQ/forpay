# ForPay

Educational payments simulation. **No real money.** The local stack uses
Keycloak for login, an API gateway for authenticated API access, and Redis for
per-user rate limiting.

## Run (Windows with Docker Desktop)

```powershell
Copy-Item .env.example .env
docker compose up --build --wait
```

Open [http://localhost:8080](http://localhost:8080). Sign in with the local demo
user `demo` / `forpay-demo`. The second user is `other` / `forpay-other`.
Keycloak is available at [http://localhost:8083](http://localhost:8083); its
local admin credentials are in `.env`. Only the gateway and Keycloak are
published to the host; the application services communicate on the private
Compose network.

The UI uses OpenID Connect Authorization Code with PKCE. API access requires a
valid bearer token; the gateway and each service validate issuer and audience.
Account ownership is derived from the token subject, never from a caller-supplied
owner header. Internal service calls use OAuth2 Client Credentials. The gateway
limits each authenticated user to 120 API requests per 60 seconds; Redis
unavailability returns HTTP 503.

## Try it

1. Sign in as `demo` and create two accounts.
2. Deposit 100.00 into one account.
3. Select it as source and the other as destination, then run 100 concurrent
   transfers of 10.00. Expected: 10 approved, 90 refused.
4. Reconcile. The demo user has the OPERATOR role; expected total balance is 0
   and `driftedAccounts` is 0.

Account Service owns account metadata and checks resource ownership. Payment
Service persists transfer states and orchestrates retries. Ledger Service owns
balances and immutable entries. Ledger postings use a stable payment ID as
their idempotency reference; retrying with the same key safely resumes an
ambiguous posting. The Ledger Service uses JDBC to keep locking explicit.

Payment completion and rejection events are written to a PostgreSQL outbox in
the same transaction as the payment state change. A background publisher retries
delivery to Kafka; the consumer records event IDs in an inbox so redelivery has
no duplicate effect. Consumer failures are retried and then routed to the
`forpay.payment-events.DLT` topic. The outbox survives Kafka outages, and Kafka
uses a named local volume for broker data.

## Scope and limitations

Three application services plus Keycloak, Redis, Kafka, and the API gateway run
in Compose. Account blocking, fraud review, automatic background recovery of
stuck payments, separate notification and audit services, advanced
observability, and cloud deployment are not implemented. Credentials and demo
users are for local development only; do not expose this setup to the internet.

The documents in `docs/` describe the target design and roadmap.
