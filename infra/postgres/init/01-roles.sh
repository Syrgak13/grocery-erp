#!/bin/bash
# Создание ролей базы данных при первом запуске контейнера PostgreSQL (DATABASE.md §6, D-051).
# Выполняется образом postgres из /docker-entrypoint-initdb.d под суперпользователем POSTGRES_USER,
# который нужен только здесь. Приложение и Flyway суперпользователем не пользуются.
set -euo pipefail

: "${DB_OWNER_USER:=grocery_owner}"
: "${DB_APP_USER:=grocery_app}"
: "${DB_BACKUP_USER:=grocery_backup}"
: "${DB_OWNER_PASSWORD:?DB_OWNER_PASSWORD is required}"
: "${DB_APP_PASSWORD:?DB_APP_PASSWORD is required}"
: "${DB_BACKUP_PASSWORD:?DB_BACKUP_PASSWORD is required}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v db="$POSTGRES_DB" \
  -v owner="$DB_OWNER_USER" -v owner_pw="$DB_OWNER_PASSWORD" \
  -v app="$DB_APP_USER" -v app_pw="$DB_APP_PASSWORD" \
  -v backup="$DB_BACKUP_USER" -v backup_pw="$DB_BACKUP_PASSWORD" <<'SQL'
-- Владелец схемы: DDL через Flyway
CREATE ROLE :"owner" LOGIN PASSWORD :'owner_pw';
-- Приложение: только DML, права выдаёт R__grants.sql
CREATE ROLE :"app" LOGIN PASSWORD :'app_pw';
-- Только чтение: оператор и резервное копирование
CREATE ROLE grocery_readonly NOLOGIN;
CREATE ROLE :"backup" LOGIN PASSWORD :'backup_pw' IN ROLE grocery_readonly;

ALTER DATABASE :"db" OWNER TO :"owner";
ALTER SCHEMA public OWNER TO :"owner";

-- Никто, кроме владельца, не создаёт объекты в схеме
REVOKE ALL ON SCHEMA public FROM PUBLIC;
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO :"app";
GRANT CONNECT ON DATABASE :"db" TO grocery_readonly;
SQL
