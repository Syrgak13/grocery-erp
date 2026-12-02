# Общие параметры проксирования на backend. X-Request-Id из Nginx backend примет, если это UUID.
proxy_http_version 1.1;
proxy_set_header Host $host;
proxy_set_header X-Real-IP $remote_addr;
proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
proxy_set_header X-Forwarded-Proto $scheme;
proxy_set_header X-Request-Id $request_uuid;
proxy_read_timeout 30s;
# Заголовки ниже задаёт Nginx; одноимённые от backend скрываются, чтобы не было дублей
proxy_hide_header Cache-Control;
proxy_hide_header X-Content-Type-Options;
proxy_hide_header Pragma;
proxy_hide_header Expires;
add_header Cache-Control "no-store" always;
add_header X-Content-Type-Options "nosniff" always;
