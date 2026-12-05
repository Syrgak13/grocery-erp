#!/bin/bash
# Только для e2e в CI (NFR-090): HTTPS перед стеком на http://localhost:${UPSTREAM_PORT}.
# WebKit (Playwright, Linux) не сохраняет cookie с флагом Secure по http://localhost, а cookie сеанса
# всегда Secure (SECURITY §2.3). Поэтому WebKit ходит через https://localhost:${TLS_PORT} с одноразовым
# самоподписанным сертификатом; защиту cookie не ослабляем.
set -euo pipefail
: "${UPSTREAM_PORT:=8088}"
: "${TLS_PORT:=8443}"
dir=$(mktemp -d)
chmod 755 "$dir"
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=localhost \
  -keyout "$dir/key.pem" -out "$dir/cert.pem" 2>/dev/null
chmod 644 "$dir/key.pem"
cat > "$dir/default.conf" <<CONF
server {
  listen ${TLS_PORT} ssl;
  ssl_certificate /etc/nginx/tls/cert.pem;
  ssl_certificate_key /etc/nginx/tls/key.pem;
  location / {
    proxy_pass http://127.0.0.1:${UPSTREAM_PORT};
    proxy_set_header Host \$http_host;
    proxy_set_header X-Forwarded-Proto https;
  }
}
CONF
docker rm -f e2e-tls >/dev/null 2>&1 || true
docker run -d --name e2e-tls --network host \
  -v "$dir:/etc/nginx/tls:ro" -v "$dir/default.conf:/etc/nginx/conf.d/default.conf:ro" \
  nginx:1.30-alpine >/dev/null
for _ in $(seq 1 30); do
  if curl -ksf "https://localhost:${TLS_PORT}/healthz" >/dev/null; then
    echo "e2e-tls: https://localhost:${TLS_PORT} -> http://localhost:${UPSTREAM_PORT}"
    exit 0
  fi
  sleep 1
done
docker logs e2e-tls >&2
exit 1
