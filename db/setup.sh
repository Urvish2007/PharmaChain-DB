#!/usr/bin/env bash
# Loads the whole PharmaChain schema + seed data into an EMPTY database, in the right order,
# stopping at the first error.
#
# Local Postgres:   ./db/setup.sh                      (uses PGHOST/PGUSER/... or localhost/postgres)
# Any URL:          DATABASE_URL="postgresql://user:pass@host:5432/pharmachain" ./db/setup.sh
#
# Optional checks afterwards:
#   psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f db/demo/verify_business_rules.sql
#   psql "$DATABASE_URL" -f db/demo/rule_violations_demo.sql
set -euo pipefail
cd "$(dirname "$0")"

TARGET="${DATABASE_URL:-postgresql://${DB_USER:-postgres}@${DB_HOST:-localhost}:${DB_PORT:-5432}/${DB_NAME:-pharmachain}}"

FILES=(
  01_schema_and_data.sql
  02_security_schema.sql
  03_fda_compliance_triggers.sql
  03_staff_expansion.sql
  03_1000_medicines.sql
  04_audit_ledger.sql
  05_multi_facility.sql
  06_serialization_and_tracking.sql
)

for f in "${FILES[@]}"; do
  echo ">> $f"
  psql "$TARGET" -v ON_ERROR_STOP=1 -q -f "$f"
done
echo "Database ready."
