#!/bin/sh
set -eu

psql \
  --set=ON_ERROR_STOP=1 \
  --set=ledger_password="$LEDGER_DB_PASSWORD" \
  --set=account_password="$ACCOUNT_DB_PASSWORD" \
  --set=payment_password="$PAYMENT_DB_PASSWORD" \
  --username "$POSTGRES_USER" \
  --dbname "$POSTGRES_DB" <<'SQL'
CREATE ROLE forpay_ledger LOGIN PASSWORD :'ledger_password';
CREATE ROLE forpay_account LOGIN PASSWORD :'account_password';
CREATE ROLE forpay_payment LOGIN PASSWORD :'payment_password';

CREATE DATABASE forpay_ledger OWNER forpay_ledger;
CREATE DATABASE forpay_account OWNER forpay_account;
CREATE DATABASE forpay_payment OWNER forpay_payment;

REVOKE CONNECT ON DATABASE forpay_admin FROM PUBLIC;
REVOKE CONNECT ON DATABASE forpay_ledger FROM PUBLIC;
REVOKE CONNECT ON DATABASE forpay_account FROM PUBLIC;
REVOKE CONNECT ON DATABASE forpay_payment FROM PUBLIC;
GRANT CONNECT ON DATABASE forpay_ledger TO forpay_ledger;
GRANT CONNECT ON DATABASE forpay_account TO forpay_account;
GRANT CONNECT ON DATABASE forpay_payment TO forpay_payment;
SQL
