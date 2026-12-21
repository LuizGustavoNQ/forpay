#!/bin/sh
set -eu

export PGPASSWORD="$POSTGRES_PASSWORD"

attempt=0
until pg_isready -h postgres -U "$POSTGRES_USER" -d "$POSTGRES_DB" >/dev/null 2>&1; do
  attempt=$((attempt + 1))
  if [ "$attempt" -ge 60 ]; then
    echo "PostgreSQL did not become ready for payment database setup" >&2
    exit 1
  fi
  sleep 1
done

role_exists=$(psql -h postgres -U "$POSTGRES_USER" -d "$POSTGRES_DB" -tAc \
  "SELECT 1 FROM pg_roles WHERE rolname = 'forpay_payment'")
if [ "$role_exists" = "1" ]; then
  psql -h postgres -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
    --set=payment_password="$PAYMENT_DB_PASSWORD" <<'SQL'
ALTER ROLE forpay_payment PASSWORD :'payment_password';
SQL
else
  psql -h postgres -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
    --set=payment_password="$PAYMENT_DB_PASSWORD" <<'SQL'
CREATE ROLE forpay_payment LOGIN PASSWORD :'payment_password';
SQL
fi

database_exists=$(psql -h postgres -U "$POSTGRES_USER" -d "$POSTGRES_DB" -tAc \
  "SELECT 1 FROM pg_database WHERE datname = 'forpay_payment'")
if [ "$database_exists" != "1" ]; then
  createdb -h postgres -U "$POSTGRES_USER" --owner=forpay_payment forpay_payment
fi

psql -h postgres -U "$POSTGRES_USER" -d "$POSTGRES_DB" <<'SQL'
REVOKE CONNECT ON DATABASE forpay_payment FROM PUBLIC;
GRANT CONNECT ON DATABASE forpay_payment TO forpay_payment;
SQL
