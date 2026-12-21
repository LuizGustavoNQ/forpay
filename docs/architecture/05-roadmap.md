# Repository layout, roadmap and acceptance criteria

## Layout
```text
forpay/
├── services/{api-gateway,identity-service,account-service,ledger-service,
│             payment-service,fraud-service,notification-service,audit-service}/
├── infrastructure/{docker,kubernetes,terraform,observability}/
├── tests/{performance,end-to-end}/
├── docs/{architecture,adr,diagrams,api}/
├── .github/workflows/
├── docker-compose.yml
├── .env.example
├── .gitignore
├── LICENSE
├── PROJECT_STATUS.md
└── README.md
```
Folders are created when first used. Base package: `com.forpay.<service>`.

## Compose profiles (estimates to be measured)
| Profile | Contents | Estimated RAM |
|---------|----------|---------------|
| core | PostgreSQL, account, ledger, payment | 2 GB |
| security | Keycloak, gateway, Redis | +1.2 GB |
| messaging | Kafka, notification, audit, fraud | +1.8 GB |
| observability | Prometheus, Grafana, Tempo | +1 GB |

## Roadmap and acceptance criteria
| Phase | Deliverables | Done when |
|-------|--------------|-----------|
| 0 Planning | These documents | Owner approves them |
| 1 Foundation | Monorepo, Compose, PostgreSQL, Flyway, skeletons, basic CI | Build and tests pass; health is UP; a service user cannot read another database |
| 2 Core banking | Account, Ledger, deposits, balance, statement | Unbalanced posting is rejected by the database; repeated deposit posts once |
| 3 Payments | Transfers, reversals, state machine, idempotency | 100 concurrent transfers never overdraw; timeout after commit causes one posting; double reversal refused |
| 4 Security | Keycloak, gateway, authorization, rate limit | Third-party access denied; missing token 401; limit returns 429 |
| 5 Distributed | Kafka, outbox, inbox, retry, DLT | Kafka outage loses no event; duplicates have one effect |
| 6 Services | Fraud, notification, audit | Rules flag test cases; audit holds no secrets |
| 7 Observability | Metrics, traces, circuit breaker, reconciliation | One transfer visible as one trace; injected drift is detected |
| 8 Quality | End-to-end, k6, scanning, smaller images | Pipeline green; real load results published |
| 9 Cloud | Kubernetes, Terraform, AWS plan and costs | `terraform validate` passes; nothing provisioned without approval |

Saga: the transfer is a single ledger transaction, so no distributed saga is needed for the money. Payment Service acts as a small orchestrator with recovery. A fuller saga is justified only if reservations or an external provider are added.
