CREATE TABLE payment_event_outbox (
  id uuid PRIMARY KEY,
  aggregate_id uuid NOT NULL REFERENCES payment_transaction(id),
  event_type varchar(80) NOT NULL,
  payload jsonb NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  published_at timestamptz,
  attempts integer NOT NULL DEFAULT 0 CHECK (attempts >= 0),
  next_attempt_at timestamptz NOT NULL DEFAULT now(),
  last_error varchar(160)
);

CREATE INDEX payment_event_outbox_pending_idx
  ON payment_event_outbox (next_attempt_at, created_at)
  WHERE published_at IS NULL;

CREATE TABLE payment_event_inbox (
  event_id uuid PRIMARY KEY,
  event_type varchar(80) NOT NULL,
  payload jsonb NOT NULL,
  received_at timestamptz NOT NULL DEFAULT now()
);
