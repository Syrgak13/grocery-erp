#!/bin/bash
# Одна резервная копия (DEPLOYMENT_ARCHITECTURE §6.1, NFR-070, NFR-071):
#   1) pg_dump -Fc под ролью только для чтения grocery_backup;
#   2) проверка: файл не пустой и pg_restore --list его читает;
#   3) шифрование age открытым ключом — незашифрованная копия на диске не остаётся;
#   4) выгрузка rclone вне сервера (если задан RCLONE_REMOTE) и удаление там копий старше BACKUP_REMOTE_DAYS;
#   5) удаление локальных копий старше BACKUP_LOCAL_DAYS.
# Пароли не печатаются; приватный ключ age на сервере не хранится (SEC-012).
set -euo pipefail
umask 077

: "${PGHOST:=db}"
: "${PGPORT:=5432}"
: "${PGDATABASE:=grocery}"
: "${PGUSER:=grocery_backup}"
: "${BACKUP_DIR:=/backups}"
: "${BACKUP_LOCAL_DAYS:=7}"
: "${BACKUP_REMOTE_DAYS:=30}"
: "${BACKUP_AGE_PUBLIC_KEY:?BACKUP_AGE_PUBLIC_KEY не задан: без открытого ключа age копия не создаётся}"
: "${PGPASSWORD:?PGPASSWORD (пароль роли grocery_backup) не задан}"
export PGHOST PGPORT PGDATABASE PGUSER PGPASSWORD

log() { echo "backup: $(date '+%Y-%m-%d %H:%M:%S %Z') $*"; }

stamp=$(date -u +%Y%m%dT%H%M%SZ)
name="grocery-${stamp}.dump"
work=$(mktemp -d "${BACKUP_DIR}/.work.XXXXXX")
trap 'rm -rf "$work"' EXIT

log "начало: база $PGDATABASE на $PGHOST:$PGPORT, роль $PGUSER"
pg_dump --format=custom --compress=6 --no-password --file="$work/$name"

size=$(stat -c %s "$work/$name")
if (( size == 0 )); then
  log "ОШИБКА: пустой файл копии"
  exit 1
fi
objects=$(pg_restore --list "$work/$name" | grep -cv '^;')
log "копия прочитана pg_restore --list: $objects объектов, $size байт"

age --encrypt --recipient "$BACKUP_AGE_PUBLIC_KEY" --output "$work/$name.age" "$work/$name"
rm -f "$work/$name"
mv "$work/$name.age" "$BACKUP_DIR/$name.age"
log "зашифровано: $BACKUP_DIR/$name.age ($(stat -c %s "$BACKUP_DIR/$name.age") байт)"

if [[ -n "${RCLONE_REMOTE:-}" ]]; then
  rclone copy --no-traverse "$BACKUP_DIR/$name.age" "$RCLONE_REMOTE"
  log "выгружено вне сервера: $RCLONE_REMOTE"
  rclone delete --min-age "${BACKUP_REMOTE_DAYS}d" --include 'grocery-*.dump.age' "$RCLONE_REMOTE"
  log "вне сервера удалены копии старше $BACKUP_REMOTE_DAYS дн."
else
  log "ВНИМАНИЕ: RCLONE_REMOTE не задан — копия только на этом сервере"
fi

deleted=$(find "$BACKUP_DIR" -maxdepth 1 -name 'grocery-*.dump.age' -type f -mmin +$(( BACKUP_LOCAL_DAYS * 24 * 60 )) -print -delete | wc -l)
log "локально удалено старых копий: $deleted (храним $BACKUP_LOCAL_DAYS дн.)"
log "готово"
