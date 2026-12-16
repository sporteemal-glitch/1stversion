#!/usr/bin/env bash
# 로컬 개발 환경: PostgreSQL + PostgREST + 대체 서버(로그인·사진)
# 필요: PostgreSQL 15+ (initdb, pg_ctl, psql), PostgREST 12 실행 파일 (POSTGREST 환경변수로 경로 지정), Node 20+
# 실행하면 DB를 새로 만들고 샘플 데이터를 넣는다. Ctrl+C 로 모두 종료.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
SB="$HERE/../supabase"
BIN=${PG_BIN:-$(dirname "$(command -v pg_ctl 2>/dev/null || ls -d /usr/lib/postgresql/*/bin/pg_ctl | tail -1)")}
POSTGREST=${POSTGREST:-postgrest}
DATA="$HERE/.pgdata"; PGPORT=${PGPORT:-54322}
SECRET=${JWT_SECRET:-local-dev-secret-at-least-32-characters-long}

rm -rf "$DATA" "$HERE/.storage"
"$BIN/initdb" -D "$DATA" -U postgres -A trust >/dev/null
"$BIN/pg_ctl" -D "$DATA" -o "-p $PGPORT -k $DATA -c listen_addresses=127.0.0.1" -l "$DATA/log" start >/dev/null
PIDS=()
cleanup() { kill "${PIDS[@]}" 2>/dev/null || true; "$BIN/pg_ctl" -D "$DATA" stop -m fast >/dev/null || true; }
trap cleanup EXIT

DB="postgresql://postgres@127.0.0.1:$PGPORT/postgres"
PSQL=(psql -X -q "$DB" -v ON_ERROR_STOP=1)
"${PSQL[@]}" -f "$SB/tests/00_local_stub.sql"
for f in "$SB"/migrations/*.sql; do "${PSQL[@]}" -f "$f" 2>&1 | grep -v NOTICE || true; done
"${PSQL[@]}" -f "$SB/seed.sql"
"${PSQL[@]}" -c "alter role authenticator password 'authpass'"
"${PSQL[@]}" -f "$HERE/dev-users.sql"

PGRST_DB_URI="postgresql://authenticator:authpass@127.0.0.1:$PGPORT/postgres" PGRST_DB_SCHEMAS=public \
PGRST_DB_ANON_ROLE=anon PGRST_JWT_SECRET="$SECRET" PGRST_SERVER_PORT=3000 PGRST_LOG_LEVEL=warn \
  "$POSTGREST" & PIDS+=($!)
DATABASE_URL="$DB" JWT_SECRET="$SECRET" STORAGE_DIR="$HERE/.storage" node "$HERE/fake-supabase.mjs" & PIDS+=($!)
echo "계정: staff1@ian.test / demo1234 (직원), admin@ian.test (본사), clienta@ian.test (고객)"
wait
