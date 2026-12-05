#!/bin/bash
# Демо-данные магазина «Береке» за DEMO_DAYS дней (NFR-060, план Фазы 6): заполняет базу стека через API
# приложения, запущенного в тестовом процессе с часами в прошлом (backend/src/test/.../DemoDataGeneration).
# Только для демо и нагрузочного теста — не запускать на базе с настоящими данными магазина.
#
#   infra/demo/generate.sh                       # 3 года, 5 000 товаров, 300 чеков в день (NFR-060), ≈ 1–2 ч
#   DEMO_DAYS=90 DEMO_PRODUCTS=800 DEMO_SALES=120 infra/demo/generate.sh   # быстрый набор для показа
#
# Нужны .env стека (пароли ролей БД) и база на localhost:5432 (docker-compose.dev.yml публикует порт).
set -euo pipefail
cd "$(dirname "$0")/../.."
ENV_FILE=${ENV_FILE:-.env}
[[ -f "$ENV_FILE" ]] || { echo "нет $ENV_FILE" >&2; exit 1; }
set -a; . "$ENV_FILE"; set +a
cd backend
./mvnw -B -q -ntp test-compile surefire:test -Djacoco.skip=true -Dsurefire.failIfNoSpecifiedTests=false \
  -Dtest=DemoDataGeneration -DtrimStackTrace=false -DargLine="-Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8" \
  -Ddemo.jdbc-url="jdbc:postgresql://${DEMO_DB_HOST:-localhost}:${DEMO_DB_PORT:-5432}/grocery" \
  -Ddemo.app-user="${DB_APP_USER:-grocery_app}" -Ddemo.app-password="$DB_APP_PASSWORD" \
  -Ddemo.owner-user="${DB_OWNER_USER:-grocery_owner}" -Ddemo.owner-password="$DB_OWNER_PASSWORD" \
  -Ddemo.login="${DEMO_LOGIN:-demo}" -Ddemo.password="${DEMO_PASSWORD:-Demo-Bereke-2026}" \
  -Ddemo.days="${DEMO_DAYS:-1095}" -Ddemo.products="${DEMO_PRODUCTS:-5000}" \
  -Ddemo.sales-per-day="${DEMO_SALES:-300}" -Ddemo.threads="${DEMO_THREADS:-6}"
