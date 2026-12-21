# Requirements and MVP

## Overview
ForPay simulates digital accounts, deposits, transfers, payments and reversals in BRL, backed by a double-entry ledger. The goal is to demonstrate financial consistency under concurrency and partial failure.

## Functional requirements
| ID | Requirement | Phase |
|----|-------------|-------|
| FR01 | Open and query digital accounts; block and unblock | 2 |
| FR02 | Simulated deposits, balance, statement | 2 |
| FR03 | Internal transfers with idempotency | 3 |
| FR04 | Simulated payments (transfer to a merchant account) | 3 |
| FR05 | Full reversal of completed transactions | 3 |
| FR06 | Registration, authentication, role-based access | 4 |
| FR07 | Domain events through Kafka | 5 |
| FR08 | Rule-based fraud screening | 6 |
| FR09 | Simulated notifications and audit queries | 6 |
| FR10 | Ledger reconciliation and incident investigation | 7 |

## Non-functional requirements
These are targets, not measured results.

| ID | Requirement |
|----|-------------|
| NFR01 | Zero tolerance for unbalanced entries, negative customer balances or duplicate postings |
| NFR02 | Transfer p95 below 500 ms at 50 requests/s on the local profile |
| NFR03 | Each development profile fits an 8 GB Windows machine with Docker Desktop |
| NFR04 | Every request is traceable by correlation ID |
| NFR05 | No secrets in the repository or logs |
| NFR06 | Only free tools |

## MVP (Phases 1 to 3)
**In:** account, ledger and payment services; deposits, balance, statement, transfers, reversals; idempotency; concurrency tests.

**Out:** Kafka, Keycloak, gateway, fraud, notifications, audit, balance reservations, partial reversals, currencies other than BRL, cloud.

Until Phase 4 there is no real authentication. Services bind to localhost only. Accounts carry `owner_id` from the start, supplied by a development-only header that Phase 4 removes.
