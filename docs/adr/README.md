# Architecture decision records
All are **Proposed** until approved.

## ADR-001 Monorepo
Simple atomic changes and one CI. Cost: discipline to avoid coupling. Alternative: one repository per service.

## ADR-002 Microservices
Chosen to demonstrate distributed systems. Cost: memory, operations, partial failures. A modular monolith would be the better choice for a real product of this size.

## ADR-003 One PostgreSQL instance, database per service
Saves memory while keeping ownership. Cost: shared failure domain.

## ADR-004 Ledger is the only owner of balances
Debit and credit commit atomically. Cost: Ledger is critical for all money movement. Alternative (balance in Account) would need distributed coordination.

## ADR-005 Pessimistic locking for balances, optimistic for transaction state
Predictable under contention. Cost: lock waits on hot accounts. Alternative: SERIALIZABLE with retries.

## ADR-006 Polling transactional outbox
Easy to run and understand. Cost: latency and polling load. Alternative: Debezium, which needs more memory.

## ADR-007 Keycloak
No custom cryptography or password storage. Cost: several hundred MB of RAM.

## ADR-008 REST for the money path, Kafka for side effects
Caller gets a direct answer. Cost: temporal coupling with the Ledger. Alternative: fully asynchronous orchestration.

## ADR-009 Spring Boot 4.1 instead of 3.x
Open-source support for 3.5, the last 3.x line, ended on 2026-06-30. 4.1 is supported until July 2027. Cost: fewer examples online and some renamed modules. Alternative: stay on 3.5.16 without free security fixes.
Source: https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/
