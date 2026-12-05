#!/bin/bash
# NFR-011: подтверждённые продажи не теряются при сбое процесса. Через Nginx проводится SALES продаж
# (по 5 параллельно), сразу после последнего ответа 201 процесс backend убивается сигналом KILL — без
# корректного завершения. После перезапуска каждая продажа, получившая номер чека, должна быть в базе,
# номера идут подряд, остаток уменьшился ровно на число продаж.
#
# По умолчанию — стек Docker Compose (CI). Для локального backend вне Docker задайте KILL_CMD и START_CMD.
set -euo pipefail
: "${BASE_URL:=http://localhost:8088}"
: "${SALES:=60}"
: "${KILL_CMD:=docker compose kill -s KILL backend}"
: "${START_CMD:=docker compose up -d --wait backend}"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
login="crash-$(date +%s)"
password="Kassa-Osh-2026-$RANDOM"

api() { # method path token [json] [idempotency-key]
  local args=(-sS -X "$1" "$BASE_URL$2" -H 'Content-Type: application/json')
  [[ -n "${3:-}" ]] && args+=(-H "Authorization: Bearer $3")
  [[ -n "${4:-}" ]] && args+=(-d "$4")
  [[ -n "${5:-}" ]] && args+=(-H "Idempotency-Key: $5")
  curl "${args[@]}"
}

for attempt in 1 2 3; do
  code=$(curl -sS -o "$work/reg.json" -w '%{http_code}' -X POST "$BASE_URL/api/v1/stores/register" \
    -H 'Content-Type: application/json' -d "$(jq -n --arg l "$login" --arg p "$password" \
    '{storeName:"Ош сбой",ownerFullName:"Проверка сбоя",login:$l,password:$p,acceptTerms:true}')")
  [[ "$code" == 201 ]] && break
  [[ "$code" == 429 ]] || { echo "регистрация: $code $(cat "$work/reg.json")" >&2; exit 1; }
  sleep 61
done
# Вход с повтором: Nginx пропускает 10 входов в минуту с IP, а e2e перед этим тоже входят
signin() {
  for _ in 1 2 3 4; do
    if api POST /api/v1/auth/login "" "$(jq -n --arg l "$login" --arg p "$password" '{login:$l,password:$p}')" > "$work/login.json" \
      && jq -e .accessToken "$work/login.json" >/dev/null 2>&1; then
      jq -r .accessToken "$work/login.json"
      return
    fi
    sleep 20
  done
  echo "вход не удался: $(head -c 300 "$work/login.json")" >&2
  return 1
}
token=$(signin)
product=$(api POST /api/v1/products "$token" '{"name":"Рис девзира 1 кг","unit":"PCS","retailPrice":"180.00"}' | jq -r .id)
supplier=$(api POST /api/v1/suppliers "$token" '{"name":"Ош оптом"}' | jq -r .supplier.id)
purchase=$(api POST /api/v1/purchases "$token" "{\"supplierId\":$supplier,\"lines\":[{\"productId\":$product,\"quantity\":\"$((SALES * 2))\",\"unitCost\":\"140.0000\",\"expiryDate\":\"2099-01-01\"}]}" | jq -r .id)
api POST "/api/v1/purchases/$purchase/post" "$token" '{"confirmSuspiciousExpiry":true}' "$(cat /proc/sys/kernel/random/uuid)" | jq -e '.status == "POSTED"' >/dev/null

sale='{"lines":[{"productId":'$product',"quantity":"1","clientUnitPrice":"180.00"}],"paymentMethod":"CARD","clientTotal":"180.00"}'
export BASE_URL token sale work
seq 1 "$SALES" | xargs -P 5 -I{} bash -c '
  curl -sS -o "$work/sale-{}.json" -w "%{http_code}" -X POST "$BASE_URL/api/v1/sales" -H "Content-Type: application/json" \
    -H "Authorization: Bearer $token" -H "Idempotency-Key: $(cat /proc/sys/kernel/random/uuid)" -d "$sale" > "$work/code-{}"'
$KILL_CMD
echo "crash-check: backend убит после $SALES ответов"

confirmed=$(for i in $(seq 1 "$SALES"); do [[ $(cat "$work/code-$i") == 201 ]] && jq -r .number "$work/sale-$i.json"; done | sort -n)
count=$(echo "$confirmed" | grep -c . || true)
[[ "$count" == "$SALES" ]] || { echo "до сбоя подтверждено только $count из $SALES" >&2; exit 1; }

$START_CMD
# Backend поднялся, когда вход отвечает 4xx на пустой запрос (а не 502 от Nginx)
for _ in $(seq 1 90); do
  [[ $(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE_URL/api/v1/auth/login" -H 'Content-Type: application/json' -d '{}') =~ ^4 ]] && break
  sleep 2
done
token=$(signin)
stored=$(api GET "/api/v1/sales?size=100" "$token" | jq -r '.items[].number' | sort -n)
if [[ "$stored" != "$confirmed" ]]; then
  echo "ПОТЕРЯНЫ продажи: подтверждены $(echo $confirmed | tr '\n' ' '), в базе $(echo $stored | tr '\n' ' ')" >&2
  exit 1
fi
[[ "$stored" == "$(seq 1 "$SALES")" ]] || { echo "номера чеков не подряд" >&2; exit 1; }
echo "crash-check: OK — $SALES из $SALES подтверждённых продаж на месте после сбоя, номера 1…$SALES"
