#!/usr/bin/env bash
# 빈 임시 PostgreSQL 에 스텁 → 마이그레이션 → seed → 시험을 순서대로 적용한다.
set -euo pipefail
cd "$(dirname "$0")/.."
BIN=$(ls -d /usr/lib/postgresql/*/bin | tail -1)
DATA=$(mktemp -d)
PORT=${PORT:-55432}
"$BIN/initdb" -D "$DATA" -U postgres -A trust >/dev/null
"$BIN/pg_ctl" -D "$DATA" -o "-p $PORT -k $DATA" -l "$DATA/log" start >/dev/null
trap '"$BIN/pg_ctl" -D "$DATA" stop -m fast >/dev/null; rm -rf "$DATA"' EXIT
PSQL=(psql -X -q -h "$DATA" -p "$PORT" -U postgres -d postgres -v ON_ERROR_STOP=1)
"${PSQL[@]}" -f tests/00_local_stub.sql
for f in migrations/*.sql; do echo "적용: $f"; "${PSQL[@]}" -f "$f"; done
"${PSQL[@]}" -f seed.sql
"${PSQL[@]}" -f tests/01_flow_and_rls_test.sql
