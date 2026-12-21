CREATE TABLE customer_account (
  id uuid PRIMARY KEY,
  owner_id uuid NOT NULL,
  idempotency_key varchar(120) NOT NULL,
  name varchar(80) NOT NULL,
  status varchar(20) NOT NULL CHECK (status IN ('PENDING', 'ACTIVE', 'BLOCKED')),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (owner_id, idempotency_key)
);

CREATE INDEX customer_account_owner_created_idx
  ON customer_account (owner_id, created_at DESC);
