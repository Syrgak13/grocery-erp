#!/bin/bash
# Расписание резервного копирования: каждый день в BACKUP_AT (по умолчанию 02:30) по времени Asia/Bishkek.
# Без cron: один процесс спит до следующего запуска, журнал идёт в stdout контейнера (docker compose logs backup).
set -euo pipefail

: "${BACKUP_AT:=02:30}"

if [[ ! "$BACKUP_AT" =~ ^([01][0-9]|2[0-3]):[0-5][0-9]$ ]]; then
  echo "backup: BACKUP_AT должен быть в виде ЧЧ:ММ, получено «$BACKUP_AT»" >&2
  exit 1
fi

if [[ "${1:-}" == "now" ]]; then
  exec /usr/local/bin/backup.sh
fi

echo "backup: расписание — ежедневно в $BACKUP_AT ($TZ)"
while true; do
  now=$(date +%s)
  next=$(date -d "today $BACKUP_AT" +%s)
  if (( next <= now )); then
    next=$(date -d "tomorrow $BACKUP_AT" +%s)
  fi
  echo "backup: следующая копия $(date -d "@$next" '+%Y-%m-%d %H:%M %Z')"
  sleep $(( next - now ))
  # Неудачная копия не останавливает расписание: ошибка уже в журнале, следующая попытка — завтра
  /usr/local/bin/backup.sh || echo "backup: ОШИБКА — копия не создана, см. сообщения выше" >&2
done
