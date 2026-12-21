ALTER TABLE account RENAME TO ledger_account;
ALTER TABLE ledger_account RENAME COLUMN name TO legacy_name;
ALTER TABLE ledger_account ALTER COLUMN legacy_name DROP NOT NULL;
ALTER TABLE ledger_account ALTER COLUMN legacy_name SET DEFAULT '';
ALTER TABLE entry RENAME COLUMN account_id TO ledger_account_id;

CREATE OR REPLACE FUNCTION check_balanced() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF (SELECT sum(amount) <> 0 OR count(*) < 2 FROM entry WHERE journal_id = NEW.journal_id) THEN
    RAISE EXCEPTION 'unbalanced journal %', NEW.journal_id USING ERRCODE = '23514';
  END IF;
  RETURN NULL;
END $$;
