# Architecture

## C4 container diagram (target)
```mermaid
C4Container
title ForPay - Containers
Person(user, "Customer")
Person(admin, "Operator")
System_Boundary(forpay, "ForPay") {
  Container(gw, "API Gateway", "Spring Cloud Gateway", "Routing, token validation, rate limit")
  Container(idp, "Keycloak", "OIDC provider", "Credentials and tokens")
  Container(identity, "Identity Service", "Spring Boot", "User profile and provisioning")
  Container(account, "Account Service", "Spring Boot", "Account lifecycle")
  Container(payment, "Payment Service", "Spring Boot", "Transaction orchestration")
  Container(ledger, "Ledger Service", "Spring Boot", "Balances and journal")
  Container(fraud, "Fraud Service", "Spring Boot", "Risk rules")
  Container(notif, "Notification Service", "Spring Boot", "Simulated messages")
  Container(audit, "Audit Service", "Spring Boot", "Audit trail")
  ContainerDb(pg, "PostgreSQL", "One database and user per service")
  ContainerDb(redis, "Redis", "Rate limit counters")
  ContainerQueue(kafka, "Kafka", "KRaft")
}
Rel(user, gw, "HTTPS")
Rel(admin, gw, "HTTPS")
Rel(user, idp, "OIDC login")
Rel(gw, identity, "REST")
Rel(gw, account, "REST")
Rel(gw, payment, "REST")
Rel(gw, ledger, "REST, balance and statement")
Rel(gw, notif, "REST")
Rel(gw, audit, "REST")
Rel(gw, redis, "Counters")
Rel(identity, idp, "Admin API")
Rel(payment, account, "REST, ownership")
Rel(payment, fraud, "REST, assess")
Rel(payment, ledger, "REST, post")
Rel(account, ledger, "REST, open and freeze")
Rel(ledger, kafka, "Outbox events")
Rel(payment, kafka, "Outbox events")
Rel(account, kafka, "Outbox events")
Rel(fraud, kafka, "Outbox events")
Rel(kafka, notif, "Consume")
Rel(kafka, audit, "Consume")
```
Each service connects only to its own database.

## Boundaries
| Service | Owns | Does not own | Why separate |
|---------|------|--------------|--------------|
| Gateway | Edge policies | Business rules | Single entry point |
| Identity | Profile linked to the Keycloak subject | Passwords, token signing | Kept thin; could be dropped if it adds no behaviour |
| Account | Account number, owner, status | Balances | Lifecycle changes differ from money movement |
| Ledger | Ledger accounts, journal, balances, posting freeze | Workflow, fraud | Single source of financial truth |
| Payment | Transaction state, idempotency, reversals | Balances | Orchestration and retries |
| Fraud | Rules, assessments, velocity counters | Transaction state | Rules evolve independently |
| Notification | Delivery records | Financial decisions | Failure must not affect money |
| Audit | Append-only event trail | Source data | Separate retention and access |

`GET /accounts/{id}/balance` and `/statement` are routed by the gateway to the Ledger Service, which checks ownership against `owner_id` stored on the ledger account.

## Internal style
Hexagonal in Ledger and Payment (`domain`, `application`, `adapter/in`, `adapter/out`). Simple layers in Notification and Audit. No shared JPA entities or shared domain library.

## Service discovery
Docker DNS names are enough. No Eureka.
