# Журнал разработки (Фаза 5)

Каждый спринт: план → утверждение автора → реализация → отчёт здесь → утверждение → следующий спринт.

| Спринт | Содержание | Статус |
|---|---|---|
| Sprint 0 | Фундамент: каркас backend и frontend, БД, Docker, CI, ошибки, журналы, OpenAPI, локализация, тесты | **Реализован 02.12.2026, ждёт приёмки автора** |
| Sprint 1 | Магазин, вход, роли OWNER/STAFF, JWT и refresh, сотрудники, изоляция магазинов | Не начат |
| Sprint 2 | Каталог: товары, категории, штрихкоды, единицы, цены, поиск | Не начат |
| Sprint 3 | Поставщики, приёмка, партии, минимальный склад (D-050) | Не начат |
| Sprint 4 | Склад: корректировки, списания, предупреждения, сверка | Не начат |
| Sprint 5 | Касса, FEFO, идемпотентность, защита от перепродажи | Не начат |
| Sprint 6 | Финансы: выручка, себестоимость, валовая прибыль, расходы | Не начат |
| Sprint 7 | Возвраты и исправления | Не начат |
| Sprint 8 | Центр действий по срокам годности | Не начат |
| Sprint 9 | Объяснимое пополнение | Не начат |
| Sprint 10 | Панели, интеграция, E2E | Не начат |

---

## Sprint 0 — Фундамент

План: `/mnt/project-files/phase5/SPRINT_0_PLAN.md` (утверждён автором 02.12.2026; версия Spring Boot выбрана 27.11.2026, D-048).
Ветка: `claude/project-thread-pbj3f1` (от `claude/project-thread-njeqr2`), не отправлена на GitHub.

### 1. Что сделано

**Документы.** Документы Фазы 4 (`docs/design/`) и решения D-044–D-047 перенесены в репозиторий; нумерация фаз в `CLAUDE.md` исправлена (D-044). Новые решения D-048–D-052.

**Backend** (`backend/`, Spring Boot 4.1.2, Maven Wrapper 3.3.4 / Maven 3.9.11):

| Компонент | Где | Что делает |
|---|---|---|
| Обработка ошибок | `shared/error` | Любое исключение → `application/problem+json` (RFC 9457) с `type, title, status, code, message, params, errors[], requestId, timestamp`. 500 — без стека, SQL и имён классов |
| Коды ошибок | `ErrorCode`, `problem-messages.properties` | 13 стабильных кодов Sprint 0; русские тексты вынесены из кода |
| Безопасность | `shared/security/SecurityConfig` | Без сессий, всё закрыто; открыт только `/actuator/health/**` (и OpenAPI в профиле `dev`). 401/403 — тоже в формате RFC 9457 |
| Идентификатор запроса | `shared/web/RequestIdFilter` | `X-Request-Id` на каждом ответе, в MDC и в журнале; от Nginx принимается только UUID |
| Журнал | `application-prod.yml` | JSON (ECS) в stdout с полем `requestId`; одна строка на запрос: метод, путь, статус, время |
| Время | `shared/time/BusinessClock` | «Сейчас» (UTC) и «сегодня» (Asia/Bishkek) |
| Деньги и количества | `shared/money` | `Money` (2 знака), `UnitCost` (4), `Quantity` (3), HALF_UP, JSON-строки, строгий разбор ввода |
| OpenAPI | `shared/openapi`, `docs/api/openapi.json` | springdoc только в `dev`; файл спецификации сверяется тестом |
| Flyway | `db/migration/V001__baseline.sql`, `R__grants.sql` | `pg_trgm`; права роли приложения (только DML) и роли только-чтение |
| Health | Actuator | `liveness`, `readiness` (включает БД); детали не показываются |
| Docker | `backend/Dockerfile` | Многоэтапная сборка, JRE 21, пользователь `app`, `-Xmx1g`, HEALTHCHECK |

**Frontend** (`frontend/`): Vite 8.3.8, React 19.3.1, TypeScript 6.0.3 (strict, `noUncheckedIndexedAccess`, `exactOptionalPropertyTypes`), Tailwind 4.3.5 с токенами `DESIGN_SYSTEM.md` §2.5 (вариант A, D-047), компоненты shadcn/ui `Button`, `Card`, React Router 8.5.2 (SPA), TanStack Query 5.108.0, i18next 27.1.5 (одна локаль `ru`: `common`, `errors`, `validation`), клиент `openapi-fetch` с типами из спецификации, форматирование денег/количеств/дат по `LOCALIZATION_GUIDE.md`, перевод ошибок сервера по коду. Страницы: стартовая (честно: «вход появится в следующем этапе», без цифр), 404, аварийная.

**Инфраструктура:** `docker-compose.yml` (db, backend, nginx; сети `edge` и `internal`, лимиты памяти, ротация журналов), `docker-compose.dev.yml`, `infra/postgres/init/01-roles.sh`, `infra/nginx/` (SPA, прокси `/api`, `/actuator` и `/v3` → 404, CSP и заголовки безопасности, лимит частоты входа), `.env.example`, `.gitignore`, `.gitattributes`, `.editorconfig`.

**CI:** `.github/workflows/ci.yml` — задания `backend`, `frontend`, `security`; Actions закреплены по SHA. `.github/dependabot.yml`.

### 2. Миграции базы данных

| Файл | Содержание |
|---|---|
| `V001__baseline.sql` | `CREATE EXTENSION pg_trgm`; комментарий к схеме |
| `R__grants.sql` | `USAGE` на схему; права по умолчанию: `grocery_app` — `SELECT, INSERT, UPDATE, DELETE` на будущие таблицы и последовательности, `grocery_readonly` — `SELECT`; у приложения нет доступа к `flyway_schema_history` |

Бизнес-таблиц пока нет: первая — `store` в Sprint 1.

### 3. Маршруты API

Бизнес-маршрутов нет. Служебные:

| Маршрут | Доступ |
|---|---|
| `GET /actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` | Без входа; через Nginx снаружи — 404 |
| `GET /v3/api-docs`, `/swagger-ui.html` | Только профиль `dev` |
| Любой другой путь | 401 `UNAUTHENTICATED` (RFC 9457) |

### 4. Тесты и фактические результаты (02.12.2026, облачный контейнер)

| Проверка | Команда | Результат |
|---|---|---|
| Backend: юнит + ArchUnit | `./mvnw verify` (surefire) | **42 / 42 прошли** |
| Backend: интеграционные на PostgreSQL 16.16 (Testcontainers) | `./mvnw verify` (failsafe) | **17 / 17 прошли**, `BUILD SUCCESS` |
| Frontend: типы | `npm run typecheck` | 0 ошибок |
| Frontend: линтер (в т. ч. «нет строк вне locales/ru») | `npm run lint` | 0 ошибок, 0 предупреждений |
| Frontend: юнит и компоненты (Vitest, Testing Library, MSW) | `npm test` | **23 / 23 прошли** (6 файлов) |
| Frontend: сборка и бюджет | `npm run build && npm run check:size` | стартовый JS 131,2 КБ gzip из 500 КБ |
| E2E smoke (Playwright, Chromium) | `npx playwright test` | **2 / 2 прошли** |
| Секреты | gitleaks 8.30.0 по истории git (как в CI) | **0 находок** |
| Уязвимости npm | `npm audit` | 0 |
| Синтаксис CI | actionlint 1.7.8 | 0 замечаний |
| Стек в Docker Compose | ручная проверка (раздел 7) | db, backend, nginx — healthy |

Какие тесты что доказывают:

| Критерий | Тесты |
|---|---|
| S0-AC-01 | Весь `./mvnw verify` |
| S0-AC-02 | `ApplicationStartupIT.migrationsAreAppliedToEmptyDatabase`, `DatabaseRolesIT` (5 тестов: приложение под `grocery_app`, не суперпользователь, не может `CREATE TABLE` и читать историю Flyway, новые таблицы владельца получают DML-права) |
| S0-AC-03 | `ApplicationStartupIT.readinessIncludesDatabaseAndIsUp`, `livenessIsUp`, `healthDoesNotExposeDetails` |
| S0-AC-04 | `SecurityBaselineIT.apiWithoutTokenReturns401Problem`, `postWithoutTokenIsUnauthenticatedNotCsrfForbidden` |
| S0-AC-05 | `GlobalExceptionHandlerTest` (9 тестов) |
| S0-AC-06 | `SecurityBaselineIT` (3 теста про `X-Request-Id`), `RequestIdsTest` |
| S0-AC-07 | `OpenApiDriftIT`, `SecurityBaselineIT.openApiIsNotPublishedOutsideDevProfile` |
| S0-AC-08 | `MoneyTest`, `QuantityTest`, `UnitCostTest` |
| S0-AC-09, S0-AC-10 | `npm run typecheck/lint/test/build/check:size` |
| S0-AC-11 | Ручная проверка Compose (раздел 7) |
| S0-AC-12 | gitleaks |
| S0-AC-13 | actionlint; GitHub Actions: Backend, Frontend, Security — success |

Правила ArchUnit (`ArchitectureTest`, 8 правил) проверены «от обратного»: временно добавленные классы с `LocalDate.now()`, полем `double` в `domain` и обращением `sales.web → catalog.domain` вызвали 3 нарушения, после удаления классов тест снова зелёный.

### 5. Проверка безопасности и целостности данных

- Секретов в репозитории нет: только `.env.example` без значений; `.env` в `.gitignore`.
- Приложение работает под ролью без DDL; Flyway — под владельцем схемы, не суперпользователем (D-051).
- Наружу публикуется только Nginx; база и backend — в сети `internal: true`.
- Ответы об ошибках не раскрывают стек, SQL, имена классов (`unexpectedExceptionHidesInternals`).
- `X-Request-Id` от клиента принимается только в виде UUID — нельзя подделать строку журнала.
- `/actuator` и `/v3` снаружи закрыты Nginx, а `/v3/api-docs` вне `dev` закрыт ещё и самим backend.
- CSP запрещает inline-скрипты; `style-src 'unsafe-inline'` оставлен по SECURITY §6.
- Деньги: `double`/`float` в `domain`, `web`, `shared.money` запрещены тестом; ввод с лишними знаками отклоняется, а не округляется.

### 6. Известные ограничения и проблемы

1. **Сборочные этапы Dockerfile в этом окружении не проверены.** Контейнеры сборки облачного окружения не имеют доступа к Maven Central и npm через прокси. Проверено: финальные образы (runtime-этапы тех же Dockerfile) на артефактах, собранных на хосте, весь стек поднимается. На вашем компьютере `docker compose up --build` должен собрать всё сам; пожалуйста, проверьте.
2. **GitHub Actions** (push с разрешения автора 02.12.2026): первый прогон — Backend и Security зелёные, Frontend упал на `npm ci` (lock-файл, созданный npm 11.6, не содержал необязательных записей `@emnapi/*`, которых требует npm 11.19 в CI). Lock-файл пересоздан npm 11.19.1; второй прогон — **все три задания зелёные** (коммит `996e856`).
3. gitleaks на рабочей папке нашёл «ключ» в `backend/target/surefire-reports` (сгенерированный Spring тестовый пароль в отчёте теста `@WebMvcTest`); `target/` в `.gitignore` и не коммитится. Проверка по истории git (как в CI) находок не дала.
4. В выводе тестов есть предупреждение JDK «A Java agent has been loaded dynamically» (Mockito). На результат не влияет; уберу при настройке JaCoCo.
5. Шрифт Inter подключён целиком (`wght.css`), а не только кириллица и латиница: браузер всё равно скачивает лишь нужные подмножества по `unicode-range`, но в `dist` лежат все файлы.
6. Ветки `main` нет (D-024) — CI запускается на push в любую ветку.

### 7. Как проверить вручную

```bash
git checkout claude/project-thread-pbj3f1

# 1. Backend: все тесты (нужен запущенный Docker)
cd backend && ./mvnw verify            # ожидается: Tests run: 42 ... Tests run: 17 ... BUILD SUCCESS

# 2. Frontend (Node 24)
cd ../frontend && npm ci && npm run typecheck && npm run lint && npm test && npm run build && npm run check:size

# 3. Весь стек
cd .. && cp .env.example .env          # заполнить 4 пароля
docker compose up --build -d
docker compose ps                      # db, backend, nginx — (healthy)
curl -i http://localhost/                    # 200, русская стартовая страница, заголовок Content-Security-Policy
curl -i http://localhost/api/v1/products     # 401, application/problem+json, code=UNAUTHENTICATED, X-Request-Id
curl -i http://localhost/actuator/health     # 404 (служебное закрыто снаружи)
docker compose logs backend | tail -3        # JSON-строки с requestId
docker compose down -v
```

Откройте `http://localhost/` и `http://localhost/любой-путь` — стартовая страница и страница 404 на русском.

### 8. Пояснения для защиты

**Почему ошибки в формате RFC 9457 с кодами.** Клиент (интерфейс) переводит ошибку по стабильному коду (`errors.UNAUTHENTICATED`), а не по тексту сервера. Тексты интерфейса живут в одном месте (`locales/ru`), а код ошибки — часть контракта API, который не меняется при правке формулировок. Поле `requestId` связывает сообщение пользователя («код для поддержки») со строкой журнала сервера.

**Почему у приложения нет прав менять схему.** Если злоумышленник найдёт SQL-инъекцию, роль `grocery_app` не сможет удалить таблицы или изменить журнал аудита (в Sprint 1 у `audit_log` будут отозваны и `UPDATE`/`DELETE`). Схему меняет только Flyway под отдельной ролью — это принцип наименьших привилегий (DATABASE.md §6, AC-AUD-02).

**Почему деньги не `double`.** `0.1 + 0.2` в двоичной плавающей точке равно `0.30000000000000004`. В учёте копейки (тыйыны) должны сходиться точно, поэтому на сервере — `BigDecimal` с фиксированным масштабом и округлением HALF_UP, в JSON — строки, на клиенте — `big.js`. Тест `sums decimal strings exactly (0.1 + 0.2 = 0.30)` это демонстрирует.

**Почему «сегодня» только через `BusinessClock`.** Сервер хранит время в UTC, а магазин работает по времени Бишкека (UTC+6). Продажа в 00:30 по Бишкеку — это 18:30 UTC предыдущего дня. Если взять дату сервера, отчёт за день и проверка сроков годности сдвинутся на сутки. Тест `lateEveningUtcIsNextBusinessDayInBishkek` это проверяет; ArchUnit запрещает `LocalDate.now()` в остальном коде.

**Зачем ArchUnit в пустом проекте.** Правила модульного монолита (модули общаются только через `api`, нет циклов) проверяются автоматически с первого дня. Любой спринт, нарушивший границы, «покраснеет» в CI.

**Зачем сверка OpenAPI.** Типы frontend генерируются из `docs/api/openapi.json`. Если backend изменил API, а файл не обновлён, тест `OpenApiDriftIT` падает — клиент и сервер не могут разойтись незаметно (NFR-052).

### 9. Сообщение коммита

```
chore: bootstrap backend, frontend, infra and CI (Sprint 0)
```

### 10. Что дальше

Sprint 1 (после вашей приёмки Sprint 0): таблицы `store`, `app_user`, `refresh_token`, `audit_log`, `idempotency_key`; регистрация магазина; вход по JWT с refresh-cookie; роли OWNER/STAFF и права; аннотации `@RequiresRole`/`@RequiresPermission` и правило ArchUnit «у каждого маршрута есть аннотация»; матрица прав и изоляция магазинов в тестах; задание `e2e` в CI.
