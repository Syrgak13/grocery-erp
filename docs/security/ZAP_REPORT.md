# OWASP ZAP: результаты сканирования (NFR-034)

Дата: 05.12.2026, Фаза 6. Цель NFR-034: OWASP ZAP baseline без находок уровня High.

## Как сканировали

- **Стенд**: локальный стек в облачном контейнере разработки — Nginx (`infra/nginx/default.conf`, те же заголовки и лимиты, что в рабочем режиме) → backend 0.1.0 (сборка ветки Фазы 6) → PostgreSQL 16 с демо-данными. Без TLS: сервера с доменом ещё нет, поэтому HSTS и настройки TLS не проверялись (NFR-030 — после развёртывания).
- **Образ**: `zaproxy/zap-stable:2.16.1`.
- **Baseline** (пассивный: паук + анализ ответов), 3 минуты паука:
  `docker run --rm --network host -v $PWD:/zap/wrk zaproxy/zap-stable:2.16.1 zap-baseline.py -t http://localhost:8088 -j -m 3 -r baseline.html -J baseline.json -I`
- **Активный скан API** по `docs/api/openapi.json` (128 операций, без входа — проверяется в основном то, что доступно до аутентификации, и реакция на испорченные запросы):
  `zap-api-scan.py -t /zap/wrk/openapi.json -f openapi -O http://localhost:8088 -r api.html -J api.json -I`

## Итог

| Скан | High | Medium | Low | Info | Проверок пройдено |
|---|---|---|---|---|---|
| Baseline | **0** | 1 | 0 | 3 | 54 |
| Активный скан API | **0** | 0 | 1 | 2 | 106 |

**NFR-034 выполнено**: находок High нет. Полный отчёт baseline — [`zap-baseline-2026-12-05.html`](zap-baseline-2026-12-05.html); отчёт активного скана (9,5 МБ) в репозиторий не добавлен, его можно повторить командой выше.

## Находки и решения

| Находка | Уровень | Где | Решение |
|---|---|---|---|
| CSP: `style-src 'unsafe-inline'` | Medium | Заголовок `Content-Security-Policy` всех страниц | **Принятый риск.** Встроенные стили ставят библиотеки интерфейса (Radix — позиционирование всплывающих окон, sonner — уведомления). `script-src 'self'` строгий: встроенные и чужие скрипты запрещены, поэтому внедрение стилей не даёт выполнить код. Пересмотреть при переходе на nonce для стилей (R3). |
| Unexpected Content-Type | Low | `GET /` и несуществующие пути вне `/api` | Ожидаемо: Nginx отдаёт `index.html` одностраничного приложения на любой путь вне API (маршрутизация на клиенте). Пути `/api/*` отвечают JSON. |
| Sensitive Information in URL | Info | `GET /api/v1/audit-log?userId=…` | Ложное срабатывание: в URL передаётся числовой id сотрудника для фильтра, не секрет и не персональные данные. Токены и пароли в URL не передаются. |
| Information Disclosure — Suspicious Comments | Info | Сборка JS | Комментарии сторонних библиотек в минифицированном коде (слова вроде `select`, `user`); секретов нет. |
| Modern Web Application, Authentication Request Identified | Info | — | Информационные отметки ZAP, не уязвимости. |

## Что не покрыто

- Сканирование **после входа** (OWNER и STAFF): права и изоляция магазинов проверяются автотестами по всем маршрутам — `RoleMatrixIT` (NFR-032) и `TenantIsolationIT` (NFR-033).
- TLS, HSTS, SSL Labs (NFR-030) — после развёртывания на сервере с доменом.
