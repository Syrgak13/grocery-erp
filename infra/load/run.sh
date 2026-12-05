#!/bin/bash
# Нагрузочный тест k6 (NFR-001–007, NFR-061) против запущенного стека на BASE_URL.
# Сервер пилота — 2 vCPU и 4 ГБ (NFR-061). Эмуляция на одной машине: backend, PostgreSQL и Nginx делят
# два ядра (CPUSET, по умолчанию 0,1), k6 работает на остальных ядрах (K6_CPUSET), чтобы не отнимать их у сервера.
# Ограничения ставит вызывающий: для контейнеров — docker update (см. ниже), для backend вне Docker — taskset.
#
#   infra/load/run.sh                      # 5 минут, отчёт в infra/load/results/
#   DURATION=1m infra/load/run.sh          # короткий прогон
set -euo pipefail
cd "$(dirname "$0")"
: "${BASE_URL:=http://localhost:8088}"
: "${DURATION:=5m}"
: "${K6_CPUSET:=2,3}"
: "${K6_IMAGE:=grafana/k6:1.4.2}"
mkdir -p results
chmod 777 results
docker run --rm --network host --cpuset-cpus "$K6_CPUSET" -v "$PWD:/load" -w /load \
  -e BASE_URL="$BASE_URL" -e DURATION="$DURATION" -e DEMO_LOGIN="${DEMO_LOGIN:-demo}" \
  -e DEMO_PASSWORD="${DEMO_PASSWORD:-Demo-Bereke-2026}" \
  "$K6_IMAGE" run --summary-export results/summary.json k6-load.js 2>&1 | tee results/k6.log
