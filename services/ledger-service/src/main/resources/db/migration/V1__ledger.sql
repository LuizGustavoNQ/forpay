CREATE TABLE account (
  id uuid PRIMARY KEY,
  name varchar(80) NOT NULL,
  balance numeric(19,2) NOT NULL DEFAULT 0,
  system boolean NOT NULL DEFAULT false,
  CHECK (system OR balance >= 0)
);
CREATE TABLE journal (
  id uuid PRIMARY KEY,
  reference varchar(120) NOT NULL UNIQUE,
  payload varchar(200) NOT NULL,
  type varchar(20) NOT NULL,
  reverses_id uuid UNIQUE REFERENCES journal(id),
  posted_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE entry (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  journal_id uuid NOT NULL REFERENCES journal(id),
  account_id uuid NOT NULL REFERENCES account(id),
  amount numeric(19,2) NOT NULL CHECK (amount <> 0)  -- negative = debit, positive = credit
);
CREATE FUNCTION check_balanced() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF (SELECT sum(amount) <> 0 OR count(*) < 2 FROM entry WHERE journal_id = NEW.journal_id) THEN
    RAISE EXCEPTION 'unbalanced journal %', NEW.journal_id;
  END IF;
  RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER entry_balanced AFTER INSERT ON entry
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_balanced();
CREATE FUNCTION forbid_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'ledger history is append-only'; END $$;
CREATE TRIGGER journal_immutable BEFORE UPDATE OR DELETE ON journal FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER entry_immutable BEFORE UPDATE OR DELETE ON entry FOR EACH ROW EXECUTE FUNCTION forbid_change();
INSERT INTO account VALUES ('00000000-0000-0000-0000-000000000001', 'SIMULATED_CASH', 0, true);
