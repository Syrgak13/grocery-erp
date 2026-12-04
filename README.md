# Grocery ERP

Веб-ERP для малых продуктовых магазинов Кыргызстана: партионный учёт сроков годности (FEFO), касса, закупки, склад, финансы и объяснимые рекомендации по пополнению запасов. Дипломный проект; интерфейс только на русском языке.

**Состояние:** Фаза 5 (реализация), Sprint 1 — магазин, вход, роли OWNER/STAFF, сотрудники и настройки. Ход работ — [`docs/PROGRESS.md`](docs/PROGRESS.md).

## Стек

| Часть | Технологии |
|---|---|
| Backend | Java 21, Spring Boot 4.1 (D-048), Spring Security, Spring Data JPA, PostgreSQL 16, Flyway, springdoc-openapi |
| Frontend | React 19, TypeScript 6, Vite 8, Tailwind CSS 4, shadcn/ui, React Router 8, TanStack Query 5, i18next (`ru`), big.js |
| Тесты | JUnit 6, Testcontainers, ArchUnit, Vitest, Testing Library, MSW, Playwright |
| Инфраструктура | Docker Compose, Nginx, GitHub Actions |

## Что нужно на компьютере

- JDK 21 (например, Eclipse Temurin 21). Maven ставить не нужно — есть `./mvnw`.
- Node.js 24 LTS (npm 11) — версия в `frontend/.nvmrc`.
- Docker с Docker Compose v2 (для базы данных и интеграционных тестов).

## Запуск для разработки

```bash
cp .env.example .env            # заполнить пароли: openssl rand -base64 24
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d db

# backend (профиль dev: OpenAPI на http://localhost:8080/swagger-ui.html)
cd backend
set -a; source ../.env; set +a
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run

# frontend (http://localhost:5173, /api проксируется на :8080)
cd frontend
npm ci
npm run dev
```

## Весь стек в Docker

```bash
cp .env.example .env            # заполнить пароли и JWT_SECRET_CURRENT (openssl rand -base64 32)
docker compose up --build -d
# http://localhost — интерфейс; /api/v1/... — API через Nginx
```

Первый магазин регистрируется на странице «Зарегистрировать магазин». Если задан `REGISTRATION_INVITE_CODE`,
для регистрации нужен этот код.

**Владелец забыл пароль** (сброс оператором сервера, FR-008):

```bash
docker compose run --rm backend --operator.reset-owner-password=<логин>
# печатает временный пароль; при входе владелец сразу сменит его на свой
```

## Проверки

```bash
cd backend && ./mvnw verify                              # 72 юнит + 70 интеграционных тестов (нужен Docker)
cd frontend && npm run typecheck && npm run lint && npm test && npm run build && npm run check:size
cd frontend && npm run test:e2e                          # smoke E2E (нужен npx playwright install chromium)
# полный сценарий E2E: backend запущен на :8080 (профиль dev), затем
cd frontend && npm run build && E2E_FULL_STACK=1 npm run test:e2e
```

Если API изменился: `cd backend && ./mvnw verify -Dopenapi.update=true`, затем `cd frontend && npm run gen:api`.

## Структура

```
backend/    Spring Boot: kg.groceryerp.<module>.{api,web,application,domain,persistence}; общий код — shared
frontend/   SPA: src/app, src/shared, src/features/<функция>, src/locales/ru
infra/      nginx, скрипт ролей PostgreSQL
docs/       исследование, требования, архитектура, ADR, дизайн, docs/api/openapi.json, PROGRESS.md
```

Правила работы и кода — [`CLAUDE.md`](CLAUDE.md). Решения — [`docs/DECISIONS.md`](docs/DECISIONS.md).
