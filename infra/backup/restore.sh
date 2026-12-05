#!/bin/bash
# Восстановление из зашифрованной копии (DEPLOYMENT_ARCHITECTURE §6.2, NFR-072; инструкция — docs/runbooks/restore.md).
#
#   restore.sh <копия.dump.age> <файл-ключа-age>
#
# Расшифровывает копию во временный каталог, проверяет её и восстанавливает в базу PGDATABASE под ролью
# владельца схемы (PGUSER, обычно grocery_owner) с --clean --if-exists. После восстановления печатает число строк
# в каждой таблице — его сравнивают с исходной базой. Ничего не делает без подтверждения, если не задан
# RESTORE_CONFIRM=yes: восстановление заменяет данные базы.
set -euo pipefail
umask 077

if (( $# != 2 )); then
  echo "Использование: restore.sh <копия.dump.age> <файл-ключа-age>" >&2
  exit 2
fi
backup_file=$1
identity=$2

: "${PGHOST:=db}"
: "${PGPORT:=5432}"
: "${PGDATABASE:=grocery}"
: "${PGUSER:=grocery_owner}"
: "${PGPASSWORD:?PGPASSWORD (пароль роли владельца схемы) не задан}"
export PGHOST PGPORT PGDATABASE PGUSER PGPASSWORD

[[ -r "$backup_file" ]] || { echo "Нет файла копии: $backup_file" >&2; exit 2; }
[[ -r "$identity" ]] || { echo "Нет файла ключа age: $identity" >&2; exit 2; }

if [[ "${RESTORE_CONFIRM:-}" != "yes" ]]; then
  read -r -p "Данные базы $PGDATABASE на $PGHOST будут заменены копией $(basename "$backup_file"). Продолжить? [yes/N] " answer
  [[ "$answer" == "yes" ]] || { echo "Отменено."; exit 1; }
fi

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

age --decrypt --identity "$identity" --output "$work/restore.dump" "$backup_file"
pg_restore --list "$work/restore.dump" > /dev/null
echo "restore: копия расшифрована и прочитана"

pg_restore --dbname "$PGDATABASE" --role "$PGUSER" --clean --if-exists --no-password --exit-on-error \
  --single-transaction "$work/restore.dump"
echo "restore: восстановлено в $PGDATABASE"

echo "restore: число строк по таблицам"
psql --no-psqlrc --quiet --tuples-only --no-align --field-separator ' ' --dbname "$PGDATABASE" <<'SQL'
SELECT format('SELECT %L, count(*) FROM %I.%I', table_name, table_schema, table_name)
  FROM information_schema.tables
 WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
 ORDER BY table_name
\gexec
SQL
