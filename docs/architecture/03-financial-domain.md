# Financial domain, consistency and idempotency

## Model
```mermaid
erDiagram
  LEDGER_ACCOUNT ||--o{ ENTRY : receives
  JOURNAL_TRANSACTION ||--|{ ENTRY : contains
  LEDGER_ACCOUNT {
    uuid id PK
    uuid account_id UK
    uuid owner_id
    string type "ASSET or LIABILITY"
    numeric balance "NUMERIC(19,2)"
    boolean frozen
    boolean allow_negative
  }
  JOURNAL_TRANSACTION {
    uuid id PK
    string reference UK "idempotency at the ledger"
    string request_hash
    string type
    uuid reverses_id UK "nullable"
    timestamptz posted_at
  }
  ENTRY {
    uuid id PK
    uuid journal_id FK
    uuid ledger_account_id FK
    string direction "DEBIT or CREDIT"
    numeric amount "positive"
    numeric balance_after
  }
```
Customer balances are liabilities of ForPay, so a credit increases them.

| Operation | Debit | Credit |
|-----------|-------|--------|
| Deposit | SIMULATED_CASH (asset) | Customer (liability) |
| Transfer or payment | Sender | Receiver |
| Reversal | Original receiver | Original sender |

## Database guarantees
- A deferred constraint trigger rejects a journal transaction unless debits equal credits and it has at least two entries.
- `CHECK (allow_negative OR balance >= 0)`.
- Journal and entries are append-only: the runtime database user has no UPDATE or DELETE on them. Flyway runs with a separate owner user.
- Balance rows are locked with `SELECT ... FOR UPDATE` in ascending ID order. Isolation is READ COMMITTED; status, funds and uniqueness are checked inside the locked transaction.
- Deadlock (40P01) and serialization (40001) errors retry the whole transaction, with a bounded attempt count.

## Consistency
| Strong (one local transaction) | Eventual |
|--------------------------------|----------|
| Debit, credit, balance, outbox row | Payment status after a lost response |
| Funds and freeze check | Notifications |
| Reference uniqueness | Audit trail |
| Single reversal per posting | Fraud velocity counters |

**Blocking:** Account Service marks the account `BLOCK_PENDING`, calls the Ledger to freeze it, and only then marks it `BLOCKED`. The call is retried until confirmed. The freeze takes the same row lock as postings.

**Opening:** an account stays `PENDING` until the ledger account exists. The call is idempotent.

**CAP:** during a partition the money path rejects or delays operations instead of accepting inconsistent writes.

## Transfer sequence
```mermaid
sequenceDiagram
  actor C as Client
  participant G as Gateway
  participant P as Payment
  participant A as Account
  participant F as Fraud
  participant L as Ledger
  participant K as Kafka
  participant N as Notification and Audit
  C->>G: POST /transfers (Idempotency-Key)
  G->>P: forward with JWT and correlation ID
  P->>P: insert transaction and key (CREATED, PENDING)
  P->>A: check source ownership
  P->>F: assess (short timeout)
  F-->>P: approved
  P->>P: APPROVED, then PROCESSING (commit)
  P->>L: POST posting (reference = transactionId)
  L->>L: one DB tx: lock, validate, entries, balances, outbox
  alt response received
    L-->>P: posted or rejected
    P->>P: COMPLETED or REJECTED, plus outbox
    P-->>C: 201 or 422
  else timeout
    P-->>C: 202 PROCESSING
    P->>L: recovery job: query by reference, resend if absent
    L-->>P: same result, no second posting
  end
  L--)K: LedgerTransactionPosted
  P--)K: TransferCompleted
  K--)N: consume with inbox deduplication
```

## Failure handling
| Failure point | Reaction |
|---------------|----------|
| Gateway or authentication | Nothing created; client retries with the same key |
| Account unavailable | Transaction FAILED, nothing was sent to the ledger |
| Fraud unavailable | UNDER_REVIEW, never silently approved |
| Crash before PROCESSING is committed | Recovery job resumes the pre-ledger steps |
| Ledger timeout or crash | Stay PROCESSING; query or resend with the same reference |
| Kafka unavailable | Posting still commits; outbox publishes later |
| Payment does not receive the response | Recovery job or ledger event completes it |
| Consumer failure | Backoff retry, then dead letter topic |

"Reference not found" does not prove failure, because the original request may still be in flight. Resending is safe; marking FAILED is not.

## State machine
```mermaid
stateDiagram-v2
  [*] --> CREATED
  CREATED --> PENDING
  PENDING --> APPROVED
  PENDING --> UNDER_REVIEW
  PENDING --> REJECTED
  PENDING --> FAILED
  UNDER_REVIEW --> APPROVED
  UNDER_REVIEW --> REJECTED
  APPROVED --> PROCESSING
  PROCESSING --> COMPLETED
  PROCESSING --> REJECTED
  PROCESSING --> FAILED
  COMPLETED --> REVERSAL_PENDING
  REVERSAL_PENDING --> REVERSED
  REVERSAL_PENDING --> COMPLETED: reversal refused
```
Transitions live in the domain model and are persisted as compare-and-set (`WHERE status = ? AND version = ?`), with a history row. PROCESSING becomes FAILED only if the ledger definitively confirms that nothing was and nothing can be posted. UNDER_REVIEW holds no funds; balance is checked at posting.

## Idempotency
| Layer | Key | Protects against |
|-------|-----|------------------|
| Payment API | UNIQUE(user_id, idempotency_key) plus payload hash | Client retries |
| Ledger API | UNIQUE(reference) plus payload hash | Service retries |
| Consumers | UNIQUE(consumer, event_id) | Kafka redelivery |

- Same key, same payload: return the existing transaction and its current state.
- Same key, different payload: 422.
- Concurrent duplicates: the unique constraint picks one winner.
- Keys live as long as the transaction. Redis is not used for this.

## Events
Envelope: `eventId, eventType, eventVersion, occurredAt, correlationId, causationId, aggregateId, aggregateVersion, payload`. Money is a decimal string.

Events: AccountCreated, AccountBlocked, TransferRequested, TransactionApproved, TransactionRejected, LedgerTransactionPosted, TransferCompleted, TransferFailed, TransactionReversed, FraudDetected, NotificationRequested.

- One topic per producing aggregate; partition key is the aggregate ID. Order holds only within a partition, and retry topics can break it, so consumers check `aggregateVersion`.
- Additive changes keep the version; breaking changes publish a new version alongside the old one during migration.
- Delivery is at-least-once. The first outbox relay runs as a single instance to preserve order.
