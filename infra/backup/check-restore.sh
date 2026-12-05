#!/bin/bash
# Проверка копии и восстановления на работающем стеке (CI и локально, NFR-070, NFR-072):
# разовая копия контейнером backup с одноразовым ключом age → восстановление в пустую базу PostgreSQL 16.16
# с теми же ролями → число строк в каждой таблице совпадает с исходной базой.
# Запуск из корня репозитория при поднятом `docker compose up` и заполненном .env.
# SKIP_BUILD=1 — не собирать образ (он уже есть под именем из docker-compose.yml).
set -euo pipefail

set -a
# shellcheck disable=SC1091
. ./.env
set +a

project=${COMPOSE_PROJECT_NAME:-grocery-erp}
network="${project}_internal"
target=grocery-restore-check
work=$(mktemp -d)
cleanup() {
  docker rm -f "$target" >/dev/null 2>&1 || true
  rm -rf "$work"
}
trap cleanup EXIT

compose() { docker compose --profile backup "$@"; }

if [[ "${SKIP_BUILD:-}" != "1" ]]; then
  compose build backup
fi

# Одноразовый ключ: живёт только в этом каталоге и удаляется в конце
compose run --rm --no-deps --entrypoint age-keygen backup > "$work/key.txt" 2>/dev/null
chmod 755 "$work" && chmod 644 "$work/key.txt"
public_key=$(grep -o 'age1[0-9a-z]*' "$work/key.txt" | head -1)

compose run --rm --no-deps -e BACKUP_AGE_PUBLIC_KEY="$public_key" -e RCLONE_REMOTE= backup now
file=$(compose run --rm --no-deps --entrypoint sh backup -c 'ls -1 /backups/grocery-*.dump.age | tail -1' | tr -d '\r')
echo "check-restore: копия $file"

docker run -d --name "$target" --network "$network" \
  -e POSTGRES_DB=grocery -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD="$POSTGRES_ADMIN_PASSWORD" \
  -e DB_OWNER_USER="${DB_OWNER_USER:-grocery_owner}" -e DB_OWNER_PASSWORD="$DB_OWNER_PASSWORD" \
  -e DB_APP_USER="${DB_APP_USER:-grocery_app}" -e DB_APP_PASSWORD="$DB_APP_PASSWORD" \
  -e DB_BACKUP_PASSWORD="$DB_BACKUP_PASSWORD" \
  -v "$PWD/infra/postgres/init:/docker-entrypoint-initdb.d:ro" postgres:16.16 >/dev/null
for _ in $(seq 1 60); do
  if docker exec "$target" pg_isready -U postgres -d grocery >/dev/null 2>&1 \
     && docker exec "$target" psql -U postgres -d grocery -tAc "select 1 from pg_roles where rolname='grocery_backup'" | grep -q 1; then
    break
  fi
  sleep 1
done

compose run --rm --no-deps -v "$work:/key:ro" -e PGHOST="$target" -e PGUSER="${DB_OWNER_USER:-grocery_owner}" \
  -e PGPASSWORD="$DB_OWNER_PASSWORD" -e RESTORE_CONFIRM=yes --entrypoint restore.sh backup "$file" /key/key.txt \
  | tr -d '\r' > "$work/restore.out"
grep '^restore:' "$work/restore.out"
grep -v '^restore:' "$work/restore.out" > "$work/restored.txt"

docker compose exec -T db psql -U postgres -d grocery --no-psqlrc -q -tA -F' ' <<'SQL' | tr -d '\r' > "$work/source.txt"
SELECT format('SELECT %L, count(*) FROM %I.%I', table_name, table_schema, table_name)
  FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name
\gexec
SQL

if diff -u "$work/source.txt" "$work/restored.txt"; then
  echo "check-restore: OK — $(wc -l < "$work/source.txt") таблиц, число строк совпадает"
else
  echo "check-restore: ОШИБКА — число строк после восстановления отличается" >&2
  exit 1
fi
