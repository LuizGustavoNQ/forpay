CREATE TABLE payment_transaction (
  id uuid PRIMARY KEY,
  owner_id uuid NOT NULL,
  idempotency_key varchar(120) NOT NULL,
  from_account_id uuid NOT NULL,
  to_account_id uuid NOT NULL,
  amount numeric(19,2) NOT NULL CHECK (amount > 0),
  status varchar(20) NOT NULL CHECK (status IN ('CREATED', 'PROCESSING', 'COMPLETED', 'REJECTED')),
  ledger_transaction_id uuid,
  failure_status integer,
  failure_reason varchar(240),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (owner_id, idempotency_key),
  CHECK (from_account_id <> to_account_id),
  CHECK ((status = 'COMPLETED') = (ledger_transaction_id IS NOT NULL)),
  CHECK ((status = 'REJECTED') = (failure_status IS NOT NULL))
);

CREATE INDEX payment_transaction_owner_created_idx
  ON payment_transaction (owner_id, created_at DESC);
