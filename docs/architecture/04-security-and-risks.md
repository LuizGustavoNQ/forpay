# Security and risks

## Strategy
- Keycloak handles credentials; Authorization Code with PKCE for users, Client Credentials between services.
- Every service validates the JWT (issuer, audience, expiry) and checks resource ownership. The gateway is not the only barrier.
- Roles: CUSTOMER, OPERATOR, AUDITOR. Internal posting endpoints accept service tokens only and are not routed by the gateway.
- Rate limiting at the gateway with Redis.
- Replay: short-lived tokens, TLS outside localhost, mandatory Idempotency-Key.
- Secrets in an ignored `.env`; only `.env.example` is committed.
- Errors follow RFC 9457 and leak no internals.

The current local stack implements the gateway with Spring MVC rather than
Spring Cloud Gateway to keep compatibility with the selected Spring Boot line.
The browser uses the gateway on port 8080 and Keycloak on port 8083. Application
services are not published to the host. User ownership is based on the
Keycloak subject; service-to-service requests use Client Credentials. The
gateway's fixed-window Redis limit defaults to 120 requests per subject per
60 seconds and fails closed with HTTP 503 when Redis is unavailable.

## Initial threat model
| Threat | Mitigation |
|--------|------------|
| Accessing another user's account | Ownership check in each service |
| Duplicated request | Idempotency at two layers |
| Forged internal call | Service tokens, private network |
| Tampering with history | Append-only permissions |
| Sensitive data in logs or audit | Field allowlist |
| Vulnerable dependency or image | CI scanning |

## Technical risks
| Risk | Mitigation |
|------|------------|
| 8 GB of RAM cannot comfortably run everything | Compose profiles, memory limits, services run selectively |
| Scope too large for a portfolio project | Each phase ends in a runnable result |
| SIMULATED_CASH row becomes a lock hotspot | Accept in MVP; measure in load tests |
| Recipient spent the money before a reversal | Reversal refused; transaction stays COMPLETED |
| Outbox backlog | Metric on oldest unpublished row |
| Balance drifts from entries | Reconciliation compares both |
| Spring Cloud or library incompatibility with the chosen Boot line | Verify and pin versions in Phase 1 |
