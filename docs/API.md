# REST API

**Фаза 3 · Grocery ERP** · 27.11.2026 · статус: черновик на утверждение

Контракт REST API backend. В Фазе 4 он оформляется аннотациями springdoc, а OpenAPI-спецификация (`docs/api/openapi.json`) генерируется и проверяется в CI. Этот документ — источник истины до появления кода.

---

## 1. Общие правила

| Тема | Правило |
|---|---|
| Базовый путь | `/api/v1`. Несовместимые изменения — только в `/api/v2` |
| Формат | JSON, UTF-8, `Content-Type: application/json` (кроме экспорта и импорта файлов) |
| Имена полей | `camelCase` |
| Деньги | Строка с 2 знаками: `"1234.56"`. Себестоимость единицы — 4 знака: `"57.5000"` (BR-070) |
| Количества | Строка с 3 знаками: `"1.250"`; для PCS — `"3.000"` или `"3"` на входе |
| Проценты | Строка: `"10.00"` |
| Дата | `YYYY-MM-DD` (бизнес-дата Asia/Bishkek) |
| Момент времени | ISO 8601 UTC: `2026-11-26T17:30:00Z`; клиент показывает в Asia/Bishkek |
| Идентификаторы | Целые числа (`id`), номера документов — отдельное поле `number` |
| Аутентификация | `Authorization: Bearer <access-token>` для всех маршрутов, кроме `/auth/login`, `/auth/refresh`, `/stores/register` |
| Магазин | Из токена. Параметр `storeId` в API **отсутствует** (BR-121) |
| Язык | Только русский; поле `message` в ошибках — на русском (D-026) |
| Трассировка | Ответ всегда содержит заголовок `X-Request-Id` |

### 1.1. Пагинация

Списочные маршруты принимают `page` (с 0), `size` (по умолчанию 20, максимум 100) и `sort`:

```
GET /api/v1/products?page=0&size=50&sort=name,asc&sort=code,desc
```

```json
{ "items": [ ... ], "page": 0, "size": 50, "totalItems": 1234, "totalPages": 25 }
```

Поля сортировки — белый список для каждого маршрута; неизвестное поле → 400 `VALIDATION_SORT_FIELD`. Журнал аудита и движения (большие таблицы) используют курсорную пагинацию: `?cursor=<opaque>&size=50`, ответ `{ "items": [...], "nextCursor": "..." }`.

### 1.2. Фильтры

Простые параметры запроса: `?categoryId=5&active=true&q=молоко&from=2026-11-01&to=2026-11-30`. Периоды — включительно по бизнес-датам. Максимальный период отчёта — 366 дней (`VALIDATION_PERIOD_TOO_LONG`).

### 1.3. Идемпотентность

Заголовок `Idempotency-Key: <UUID v4>` **обязателен** для проведения документов (BR-054):

| Маршрут | Операция |
|---|---|
| `POST /sales` | SALE |
| `POST /returns` | RETURN |
| `POST /purchases/{id}/post` | PURCHASE_POST |
| `POST /purchases/{id}/cancel` | PURCHASE_CANCEL |
| `POST /write-offs`, `POST /write-offs/bulk-expired` | WRITE_OFF |
| `POST /write-offs/{id}/reverse` | WRITE_OFF_REVERSAL |
| `POST /stock-counts/{id}/post`, `POST /stock-adjustments` | STOCK_COUNT_POST |

| Ситуация | Ответ |
|---|---|
| Первый запрос | 201 Created (или 200 для `/post`) |
| Повтор с тем же ключом и тем же телом | **200 OK** с тем же документом и заголовком `Idempotent-Replayed: true` |
| Тот же ключ, другое тело | 409 `IDEMPOTENCY_CONFLICT` |
| Первый запрос ещё выполняется | 409 `REQUEST_IN_PROGRESS`, `Retry-After: 1` |
| Нет заголовка | 400 `IDEMPOTENCY_KEY_REQUIRED` |

Алгоритм — `ALGORITHMS.md`, раздел 8.

### 1.4. Оптимистическая блокировка справочников

Изменяемые справочники (товар, поставщик, настройки, расход) возвращают поле `version`. `PUT`/`PATCH` обязан передать его; несовпадение → 409 `VERSION_CONFLICT` (кто-то изменил запись раньше).

---

## 2. Коды состояния HTTP

| Код | Когда |
|---|---|
| 200 OK | Чтение; изменение; проведение существующего документа; идемпотентный повтор |
| 201 Created | Создание; заголовок `Location` |
| 204 No Content | Удаление черновика; выход |
| 400 Bad Request | Ошибка формата и валидации полей (`VALIDATION_*`) |
| 401 Unauthorized | Нет токена, токен истёк или отозван (`AUTH_TOKEN_EXPIRED`, `AUTH_INVALID`) |
| 403 Forbidden | Нет роли или права (`ACCESS_DENIED`), тело без данных (FR-004) |
| 404 Not Found | Объекта нет **или он принадлежит другому магазину** (BR-122); для STAFF — и чужой документ |
| 409 Conflict | Состояние не позволяет операцию: `STOCK_INSUFFICIENT`, `EXPIRED_ONLY`, `DOCUMENT_NOT_DRAFT`, `VERSION_CONFLICT`, `CONCURRENCY_RETRY`, `IDEMPOTENCY_CONFLICT`, `PRICE_CHANGED` |
| 422 Unprocessable Content | Бизнес-правило нарушено при корректном формате: `DISCOUNT_LIMIT_EXCEEDED`, `RETURN_WINDOW_EXPIRED`, `EXPIRED_ON_RECEIPT`, `COMMENT_REQUIRED` |
| 423 Locked | Учётная запись временно заблокирована после неудачных входов (`AUTH_LOCKED`, FR-003) |
| 429 Too Many Requests | Превышен лимит частоты, заголовок `Retry-After` |
| 500 | Внутренняя ошибка, без подробностей (SEC-013) |

Правило выбора 409 и 422: **409** — конфликт с текущим состоянием данных, который может исчезнуть (остаток, версия, параллельный запрос); **422** — запрос нарушает правило и повтор без изменения запроса бессмыслен.

---

## 3. Формат ошибки

RFC 9457 Problem Details (`application/problem+json`) с расширениями проекта (LOC-006):

```json
{
  "type": "/problems/stock-insufficient",
  "title": "Недостаточно товара",
  "status": 409,
  "code": "STOCK_INSUFFICIENT",
  "message": "Недостаточно товара «Молоко 1 л»: доступно 2 шт.",
  "params": { "productId": 42, "available": "2.000", "unit": "PCS" },
  "errors": [
    { "field": "lines[0].quantity", "code": "STOCK_INSUFFICIENT", "params": { "available": "2.000" } }
  ],
  "requestId": "6f1c2d3e-...",
  "timestamp": "2026-11-26T17:30:00Z"
}
```

- `code` — стабильный машинный код; клиент переводит по `errors.<code>` из `locales/ru/errors.json`.
- `message` — готовый русский текст для прямых клиентов API.
- `errors[]` — ошибки полей (валидация Bean Validation и бизнес-ошибки конкретной строки).
- В `params` никогда нет данных, скрытых от роли: для STAFF ошибка `BELOW_COST` не возникает (BR-085), а `STOCK_INSUFFICIENT` не содержит себестоимости.

**Справочник кодов** (основные): `VALIDATION_REQUIRED`, `VALIDATION_RANGE`, `VALIDATION_PATTERN`, `VALIDATION_QUANTITY_SCALE`, `VALIDATION_AMOUNT`, `AUTH_INVALID_CREDENTIALS`, `AUTH_LOCKED`, `AUTH_USER_INACTIVE`, `AUTH_REFRESH_INVALID`, `AUTH_REFRESH_REUSED`, `AUTH_PASSWORD_CHANGE_REQUIRED`, `CSRF_REJECTED`, `UNAUTHENTICATED`, `VALIDATION_PASSWORD_LENGTH`, `PASSWORD_TOO_COMMON`, `PASSWORD_EQUALS_LOGIN`, `PASSWORD_SAME_AS_CURRENT`, `PASSWORD_CURRENT_INVALID`, `USERNAME_TAKEN`, `INVITE_CODE_INVALID`, `USER_NOT_STAFF`, `FIELD_NOT_EDITABLE`, `VALIDATION_THRESHOLD_ORDER`, `ACCESS_DENIED`, `NOT_FOUND`, `VERSION_CONFLICT`, `STOCK_INSUFFICIENT`, `EXPIRED_ONLY`, `EXPIRED_BATCH`, `BATCH_BLOCKED`, `EXPIRED_ON_RECEIPT`, `PRICE_CHANGED`, `DISCOUNT_LIMIT_EXCEEDED`, `DISCOUNT_EXCEEDS_AMOUNT`, `ZERO_TOTAL_NOT_ALLOWED`, `RETURN_QTY_EXCEEDED`, `RETURN_WINDOW_EXPIRED`, `RETURN_REQUIRES_OWNER`, `COMMENT_REQUIRED`, `REASON_EXPIRED_NOT_EXPIRED`, `DOCUMENT_NOT_DRAFT`, `BATCH_ALREADY_USED`, `BATCH_SET_CHANGED`, `COUNT_STALE`, `COST_REQUIRED`, `UNIT_LOCKED`, `BARCODE_DUPLICATE`, `BARCODE_CHECKSUM`, `CATEGORY_NOT_EMPTY`, `CATEGORY_DEPTH`, `USER_LIMIT_REACHED`, `LAST_OWNER`, `IDEMPOTENCY_KEY_REQUIRED`, `IDEMPOTENCY_CONFLICT`, `REQUEST_IN_PROGRESS`, `CONCURRENCY_RETRY`, `RATE_LIMITED` (с заголовком `Retry-After` и `params.retryAfterSeconds`). Коды фундамента и входа — D-049, D-053; `AUTH_TOKEN_EXPIRED` не используется (истёкший токен — `UNAUTHENTICATED`).

---

## 4. Авторизация

Каждый маршрут объявляет требование аннотацией (`@RequiresRole(OWNER)`, `@RequiresPermission("purchase.receive")`, `@Authenticated`). Маршрут без аннотации не регистрируется — проверка при старте (ROLE_PERMISSIONS, раздел 4.1). Порядок проверки: 401 → `storeId` из токена → 403 → 404 → «своё» для STAFF → 409/422.

Обозначения в таблицах: **O** — только OWNER; **A** — любой аутентифицированный; **P:x** — OWNER или STAFF с правом `x`; **(разд.)** — разные DTO для OWNER и STAFF.

---

## 5. Маршруты

### 5.1. Аутентификация (`auth`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| POST | `/auth/login` | публично | Вход. Ответ: access-токен в теле, refresh — `Set-Cookie` |
| POST | `/auth/refresh` | cookie | Ротация refresh, новый access |
| POST | `/auth/logout` | A | Отзыв цепочки refresh, удаление cookie, 204 |
| POST | `/auth/logout-all` | A | Отзыв всех сеансов пользователя (`token_version + 1`) |
| GET | `/auth/me` | A | Профиль: id, имя, роль, права, магазин, `mustChangePassword` |
| POST | `/auth/change-password` | A | Смена своего пароля (FR-007) |

`LoginRequest`:

| Поле | Тип | Валидация |
|---|---|---|
| `login` | string | 3–40, `^[A-Za-z0-9._-]+$`, приводится к нижнему регистру |
| `password` | string | 1–128 (длина не раскрывает политику) |

`LoginResponse`: `{ "accessToken": "eyJ...", "expiresIn": 900, "user": MeResponse }`. Cookie: `refresh_token=<random>; HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth; Max-Age=86400`.

Ошибки входа: 401 `AUTH_INVALID_CREDENTIALS` одинаково для неверного логина и пароля (не раскрывает существование логина); 401 `AUTH_USER_INACTIVE` — только при верном пароле (D-054); 423 `AUTH_LOCKED` с `params.lockedUntil` — уже на 5-й неудаче за 15 минут (D-053); 429 `RATE_LIMITED` при превышении частоты.

`/auth/refresh` требует заголовок `X-Requested-With: grocery-erp` и `Origin` (или `Referer`) того же сайта, иначе 403 `CSRF_REJECTED`. При неудаче refresh cookie удаляется: 401 `AUTH_REFRESH_INVALID` (истёк, отозван, неизвестен) или `AUTH_REFRESH_REUSED` (повтор старого токена — вся цепочка отозвана).

`ChangePasswordRequest`: `currentPassword`, `newPassword` (8–128, не совпадает с логином и текущим паролем). Успех → 200 и новые токены; остальные сеансы отозваны (FR-006).

### 5.2. Магазин и сотрудники (`stores`, `users`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| POST | `/stores/register` | публично (+ код приглашения, если включён) | Регистрация магазина и первого OWNER (FR-009) |
| GET | `/store` | A (разд.) | Настройки; STAFF — ограниченный набор (ROLE_PERMISSIONS §2) |
| PUT | `/store` | O | Изменение названия, адреса, телефона, порогов, лимитов (FR-011) |
| GET | `/users` | O | Сотрудники с последним входом (FR-017); `{ items, activeCount, activeLimit }` без пагинации (D-053) |
| POST | `/users` | O | Создание STAFF (FR-013), 422 `USER_LIMIT_REACHED` |
| GET | `/users/{id}` | O | |
| PUT | `/users/{id}` | O | Имя |
| POST | `/users/{id}/deactivate` | O | 409 `LAST_OWNER` для последнего OWNER (FR-018) |
| POST | `/users/{id}/activate` | O | |
| POST | `/users/{id}/reset-password` | O | Временный пароль для STAFF (FR-008); 422 `USER_NOT_STAFF` для OWNER |
| PUT | `/users/{id}/permissions` | O | `{ "permissions": ["purchase.receive"] }` (FR-015) |

`RegisterStoreRequest`: `storeName` (1–120), `ownerFullName` (1–100), `login`, `password` (8–128), `inviteCode` (если включён), `acceptTerms: true`. Ответ 201 как у входа. Валюта и часовой пояс не принимаются (FR-012). Поля языка нет (D-026).

`CreateUserRequest`: `fullName`, `login`, `temporaryPassword`. Роль всегда STAFF (второго OWNER в MVP создаёт оператор, если потребуется).

### 5.3. Каталог (`catalog`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/products` | A (разд.) | Список: фильтры `q` (название без учёта регистра и «ё/е», точный код, точный штрихкод), `categoryId` (с подкатегориями, FR-038), `active`, `trackExpiry`; сортировка `name`, `code`, `retailPrice`, иначе 400 `VALIDATION_SORT_FIELD`. `lowStock=true` — товары без доступного остатка (AC-INV-07, R1; D-057) |
| GET | `/products/lookup?barcode=...` | A (разд.) | Касса: точный поиск по штрихкоду или коду (NFR-001) |
| GET | `/products/{id}` | A (разд.) | Карточка; OWNER видит `avgCost`, `lastPurchasePrice`, `markupPct` (до первой приёмки `null`) и `unitLocked` (FR-025) |
| POST | `/products` | O | Создание (FR-021): цена > 0 и ≤ 1 000 000 (`VALIDATION_PRICE`), до 10 штрихкодов (`BARCODE_LIMIT`), код товара — следующий по порядку в магазине |
| PUT | `/products/{id}` | O | Изменение; смена цены → аудит `PRICE_CHANGED`; смена единицы после движений → 409 `UNIT_LOCKED` |
| POST | `/products/{id}/archive`, `/restore` | O | FR-023 |
| GET | `/products/{id}/price-history` | O | FR-029 |
| PUT | `/products/{id}/replenishment-settings` | O | `preferredSupplierId`, `orderMultiple`, `minOrderQty`, `safetyDays` (FR-028) |
| POST | `/products/{id}/barcodes` | O | Добавить штрихкод; 409 `BARCODE_DUPLICATE`, 400 `BARCODE_CHECKSUM` |
| DELETE | `/products/{id}/barcodes/{barcodeId}` | O | |
| POST | `/products/{id}/barcodes/generate` | O | Внутренний EAN-13 с префиксом 2 (FR-036) |
| POST | `/products/import` | O | `multipart/form-data`, поле `file`, только CSV (D-058 п. 8); `dryRun=true` — проверка без записи; ошибки — 422 `IMPORT_INVALID` с `params.errors[{row, field, code}]` (FR-027) |
| GET | `/products/import/template` | O | Шаблон CSV с русскими заголовками |
| GET | `/categories` | A | Дерево категорий |
| POST | `/categories` | O | |
| PUT | `/categories/{id}` | O | |
| POST | `/categories/{id}/archive` | O | 409 `CATEGORY_NOT_EMPTY` (FR-032) |

`CreateProductRequest`:

| Поле | Тип | Валидация |
|---|---|---|
| `name` | string | обязательно, 1–200 |
| `categoryId` | integer? | существует в магазине |
| `unit` | `PCS`/`KG`/`L` | обязательно |
| `retailPrice` | money | 0,00–1 000 000,00 |
| `trackExpiry` | boolean | по умолчанию true |
| `shelfLifeDays` | integer? | 1–3650; допустимо только при `trackExpiry`. Необязательно, но без него не действуют подсказка срока при приёмке и ограничения BR-142, BR-175 |
| `barcodes` | string[] | 0–10, каждый 1–32 символа; контрольная цифра EAN-8/UPC-A/EAN-13 для числовых кодов 8/12/13 знаков |

`ProductOwnerResponse` = `ProductStaffResponse` + `avgCost`, `lastPurchasePrice`, `markupPct`, `stockValue`, `preferredSupplier`, `orderMultiple`, `minOrderQty`, `safetyDays`.

`ProductStaffResponse`: `id`, `code`, `name`, `category {id, name}`, `unit`, `retailPrice`, `trackExpiry`, `shelfLifeDays`, `barcodes[]`, `qtyOnHand`, `available` (без истёкших и заблокированных партий, FR-072), `active`, `version`. Архив товара с остатком → 409 `PRODUCT_HAS_STOCK` (`params.qty`).

### 5.4. Поставщики (`suppliers`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/suppliers` | A (разд.) | Действующие; `includeArchived=true` — только OWNER. STAFF — только `id`, `name` (FR-047) |
| GET | `/suppliers/{id}` | O | Контакты, сроки |
| POST, PUT | `/suppliers`, `/suppliers/{id}` | O | `name` (1–120), `contactPerson`, `phone`, `note`, `leadTimeDays` (0–60), `orderCycleDays` (1–30); PUT с `version`. Ответ `{ supplier, duplicateName }`: повторное название — предупреждение, не ошибка (AC-SUP-01) |
| POST | `/suppliers/{id}/archive`, `/restore` | O | Архивного нельзя выбрать в приёмке: 422 `SUPPLIER_ARCHIVED` |
| GET | `/suppliers/{id}/products` | O | Связи товар–поставщик (после спринта пополнения, D-057) |
| PUT | `/suppliers/{id}/products/{productId}` | O | `leadTimeDays` (переопределение; после спринта пополнения) |
| GET | `/suppliers/{id}/purchases` | O | `from`, `to` (как у отчётов, без них — текущий месяц): проведённые приёмки с датой, суммой и оплатой, `total` за период; `unpaidTotal`, `unpaidCount` — за всё время (FR-045, FR-046, D-064) |

### 5.5. Закупки (`purchases`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/purchases` | P:purchase.receive (разд.) | STAFF — только свои (ROLE_PERMISSIONS) |
| POST | `/purchases` | P:purchase.receive | Черновик |
| GET | `/purchases/{id}` | P:purchase.receive | |
| PUT | `/purchases/{id}` | P:purchase.receive | Только DRAFT, иначе 409 `DOCUMENT_NOT_DRAFT` |
| DELETE | `/purchases/{id}` | P:purchase.receive | Только DRAFT, 204 |
| POST | `/purchases/{id}/post` | P:purchase.receive | **Проведение**, `Idempotency-Key` |
| POST | `/purchases/{id}/cancel` | O | Сторно (FR-054), 409 `BATCH_ALREADY_USED` |
| PATCH | `/purchases/{id}/payment-status` | O | `{ status: PAID|UNPAID }`, только проведённая, иначе 409 `DOCUMENT_NOT_POSTED`; ответ — приёмка. `paymentStatus` в приёмке видит только OWNER (FR-046, D-064) |
| GET | `/purchase-orders` | O | Фильтры `status`, `supplierId`, `page`, `size`; в строке — `overdueDays` (FR-057) |
| POST | `/purchase-orders` | O | Черновик заказа `{ supplierId, expectedDate?, comment?, lines: [{ productId, quantity }] }`; номер присваивается сразу |
| GET | `/purchase-orders/{id}` | O | Строки: заказано, принято, отменено, ожидается, снимок рекомендации и объяснения (FR-194) |
| PUT | `/purchase-orders/{id}` | O | Только DRAFT и с `version`; снимок рекомендации по товару сохраняется |
| POST | `/purchase-orders/{id}/order` | O | DRAFT → ORDERED; `expectedDate` обязательна |
| POST | `/purchase-orders/{id}/reschedule` | O | Новая ожидаемая дата открытого заказа (BR-152) |
| POST | `/purchase-orders/{id}/cancel` | O | Черновик или остаток → CANCELLED, непринятое количество отменено (BR-153) |
| GET | `/purchase-orders/{id}/receipt-lines` | P:purchase.receive | Строки для приёмки по заказу: ожидаемый остаток; `unitCost` (последняя цена пары) — только OWNER (FR-058) |
| GET | `/purchase-orders/expected` | P:purchase.receive | Ожидаемые поставки: `overdueDays`, `ignored` при просрочке больше настройки магазина (FR-059, BR-152) |

Приёмка по заказу (FR-058, D-063): `POST /purchases` с `purchaseOrderId` открытого заказа; поставщик — поставщик заказа. При проведении принятое количество добавляется к строкам заказа (статус PARTIALLY_RECEIVED или RECEIVED, приёмка сверх заказа допустима), при отмене приёмки — вычитается. Проведение обновляет `product_supplier` (последняя цена и дата).

`PurchaseDraftRequest`:

```json
{
  "supplierId": 3, "invoiceNumber": "НК-1182", "invoiceDate": "2026-11-26", "purchaseOrderId": null,
  "lines": [
    { "productId": 42, "quantity": "24", "unitCost": "38.50", "expiryDate": "2026-12-10", "productionDate": "2026-11-24" }
  ]
}
```

Валидация строки (при сохранении черновика): `quantity > 0` и ≤ 999 999, целое для PCS, до 3 знаков для KG/L (BR-062); `unitCost` 0–1 000 000 с 4 знаками; `expiryDate` обязательна при `trackExpiry` (`EXPIRY_REQUIRED`), запрещена без него (`EXPIRY_NOT_ALLOWED`); `productionDate ≤ expiryDate`; товар активен (`PRODUCT_ARCHIVED`); до 200 строк. Ошибки — у полей `lines[i].quantity` и т. п. Проверка `expiryDate ≥ сегодня` (422 `EXPIRED_ON_RECEIPT`) и предупреждения выполняются при проведении. `purchaseOrderId` — после заказов поставщику (D-057).

`PostPurchaseRequest`: `{ "confirmZeroCost": false, "confirmSuspiciousExpiry": false }`, заголовок `Idempotency-Key` (UUID) обязателен (`IDEMPOTENCY_KEY_REQUIRED`). Ответ 200 — `PurchaseView` со статусом POSTED, номером, `businessDate` и партией у каждой строки (`batchId`, `batchNumber`). Повтор с тем же ключом и телом возвращает тот же документ с заголовком `Idempotent-Replayed: true`; тот же ключ с другим телом — 409 `IDEMPOTENCY_CONFLICT`. Предупреждения без подтверждения → 422 `CONFIRMATION_REQUIRED` с `params.warnings: [{ "line": 0, "code": "EXPIRY_SUSPICIOUS" | "ZERO_COST" }]` (D-057). Отмена `POST /purchases/{id}/cancel` тоже требует `Idempotency-Key`; не проведённый документ → 409 `DOCUMENT_NOT_POSTED`.

### 5.6. Склад (`inventory`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/stock` | A (разд.) | Остатки: `categoryId`, `filter=LOW|EXPIRING|EXPIRED`, `q` (FR-073). В R1 — `GET /products?lowStock=true` и поля `qtyOnHand`, `available` товара (D-057) |
| GET | `/stock/value` | O | Стоимость склада по средней: `totalValue`, `productCount`, `totalQty`, `asOf` (FR-076) |
| POST | `/stock/reconciliation` | O | Ручной запуск сверки: только чтение и запись результата (FR-075, D-058 п. 10) |
| GET | `/stock/reconciliation/latest` | O | Последний результат сверки; 204, если сверки ещё не было |
| GET | `/stock/as-of?date=` | O | Остатки на дату (FR-077) |
| GET | `/products/{id}/batches` | A (разд.) | Партии товара по возрастанию срока, без срока — в конце (FR-062); по умолчанию только с остатком, `all=true` — все; `unitCost` только OWNER; `expired` — срок истёк на бизнес-дату |
| GET | `/batches/{id}` | A (разд.) | |
| POST | `/batches/{id}/block`, `/unblock` | O | `{ "reason": "…" }` до 200 символов; заблокированная партия не входит в «доступно» (FR-063) |
| PUT | `/batches/{id}/markdown` | O | `{ "price": "45.00" }` < розничной (BR-084) |
| DELETE | `/batches/{id}/markdown` | O | Снять уценку |
| GET | `/movements` | A (разд.) | `productId`, `batchId`, `page`, `size` (≤ 100), новые сверху; STAFF — без `unitCost`, `costAmount`, `avgCostAfter` (FR-074). `type`, `from`, `to` и курсор — позже (D-057) |
| GET | `/write-offs` | P:stock.writeoff (разд.) | |
| POST | `/write-offs` | P:stock.writeoff | Проведение списания, `Idempotency-Key` |
| POST | `/write-offs/bulk-expired/preview` | O | Список истёкших партий и сумма |
| POST | `/write-offs/bulk-expired` | O | `{ "expectedBatchCount": 12 }`, 409 `BATCH_SET_CHANGED` (BR-106) |
| POST | `/write-offs/{id}/reverse` | O | Сторно (FR-125) |
| GET, POST | `/stock-counts` | P:stock.count | Список; создание `{ scopeType, categoryId?, productIds? }` |
| GET | `/stock-counts/{id}` | P:stock.count (разд.) | Строки с учётным остатком на момент ввода |
| PUT | `/stock-counts/{id}/lines` | P:stock.count | Ввод фактических количеств (пакетно) |
| POST | `/stock-counts/{id}/post` | P:stock.count | Проведение, `Idempotency-Key`; 409 `COUNT_STALE` с `params.lines`, повтор с `{ "confirmChanged": true }` (D-058 п. 4) |
| DELETE | `/stock-counts/{id}` | P:stock.count | Только DRAFT |
| POST | `/stock-adjustments` | P:stock.count | Быстрая корректировка одного товара, `Idempotency-Key`: `{ productId, countedQty, reason, comment?, expiryDate?, unitCost? }` (FR-086, D-058 п. 5) |

`CreateWriteOffRequest`:

```json
{ "lines": [ { "batchId": 901, "quantity": "3", "reason": "DAMAGED", "comment": "Помята упаковка" } ] }
```

Валидация: 1–200 строк; `reason` из списка BR-100 (кроме `RETURN_DAMAGED`); `comment` ≥ 3 символов для `OTHER`, `SHORTAGE`; `EXPIRED` только для истёкшей партии (422 `REASON_EXPIRED_NOT_EXPIRED`). STAFF получает ответ без `unitCost`, `costAmount`, `totalCost`.

### 5.7. Касса и продажи (`sales`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| POST | `/sales/quote` | A | Расчёт корзины без проведения: цены, распределение по партиям, скидки, уценка, предупреждения `EXPIRES_SOON` (истекает сегодня/завтра, FR-145) и `BELOW_COST` (только OWNER). Ничего не блокирует и не записывает |
| POST | `/sales` | A | **Проведение продажи**, `Idempotency-Key` |
| GET | `/sales` | A (разд.) | STAFF — только свои за сегодня (FR-099); OWNER — фильтры `from`, `to`, `cashierId`, `paymentMethod`, `number` |
| GET | `/sales/{id}` | A (разд.) | Детали с распределением по партиям; STAFF — только свой чек за сегодня, иначе 404 |
| GET | `/sales/my-summary` | A | Число и сумма своих чеков за сегодня (FR-158) |
| PUT | `/batches/{id}/markdown` | O | Уценка партии `{ price }`, строго ниже розничной (FR-064) |
| DELETE | `/batches/{id}/markdown` | O | Снять уценку |
| GET | `/products/favorites` | A | Товары-кнопки избранного кассы по порядку (D-046) |
| PUT | `/products/{id}/favorite` | O | `{ favorite, sortOrder? }`, до 24 товаров |

Чека для печати отдельным маршрутом нет: клиент строит его из `GET /sales/{id}` и `GET /store` (D-059 п. 3).

`SaleRequest`:

| Поле | Тип | Валидация |
|---|---|---|
| `lines` | array | 1–100 |
| `lines[].productId` | integer | активный товар магазина |
| `lines[].quantity` | quantity | > 0; PCS — целое; KG/L — до 0,001; ≤ 9 999 |
| `lines[].manualBatchId` | integer? | ручной выбор партии (BR-033); остаток строки — по FEFO |
| `lines[].discount` | `{ type: PERCENT|AMOUNT, value }`? | PERCENT 0–100; AMOUNT ≤ суммы строки |
| `lines[].clientUnitPrice` | money | цена, которую видел кассир; сверяется с сервером |
| `receiptDiscountPct` | percent? | 0–100 |
| `paymentMethod` | `CASH`/`CARD`/`TRANSFER` | обязательно (не нужно для quote) |
| `cashReceived` | money? | обязательно для CASH, ≥ итога |
| `clientTotal` | money | итог на экране кассира; расхождение → 409 `PRICE_CHANGED` |

Ответ (`SaleStaffView`): `id`, `number`, `postedAt`, `businessDate`, `cashier {id, fullName}`, `paymentMethod`, `grossAmount`, `discountAmount`, `totalAmount`, `receiptDiscountPct`, `cashReceived`, `changeAmount`, `lines[] { lineNo, productId, productName, unit, quantity, basePrice, grossAmount, markdownAmount, lineDiscountType, lineDiscountValue, lineDiscountAmount, receiptDiscountAmount, totalAmount, allocations[] { batchId, batchNumber, quantity, unitPrice, manual } }`.
`SaleOwnerView` добавляет `costAmount`, `grossProfit`, `lines[].unitCost`, `lines[].costAmount`, `lines[].belowCost`.

Коды ответа: 201 — продажа проведена; 201 с `Idempotent-Replayed: true` — повтор; 409 `STOCK_INSUFFICIENT` (`params.available`) / `EXPIRED_ONLY` / `PRICE_CHANGED` / `CONCURRENCY_RETRY` / `REQUEST_IN_PROGRESS` / `IDEMPOTENCY_CONFLICT`; 422 `DISCOUNT_LIMIT_EXCEEDED` / `DISCOUNT_EXCEEDS_AMOUNT` / `ZERO_TOTAL_NOT_ALLOWED` / `CASH_INSUFFICIENT` / `BATCH_BLOCKED` / `EXPIRED_BATCH` / `MARKDOWN_NOT_LOWER` / `FAVORITES_LIMIT`.

Пример 409 `PRICE_CHANGED`: `params.lines = [{ "line": 1, "productId": 101, "price": "85.00" }]`, `params.total = "425.00"`. Клиент обновляет корзину, показывает изменение и просит подтвердить оплату ещё раз (D-059 п. 2).

### 5.8. Возвраты (`returns`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/sales/{id}/returnable` | A | Что можно вернуть: строки, проданное, возвращённое, доступное, лимит годного (`saleableLimit`), окно (`windowDays`, `lastReturnDay`, `windowExpired`), прошлые возвраты |
| GET | `/sales/returnable?number=` | A | То же по номеру чека (D-061 п. 7) |
| POST | `/returns` | A | **Проведение возврата**, `Idempotency-Key`; STAFF — только продажи сегодняшнего дня |
| GET | `/returns` | A (разд.) | Страница `ReturnPage`; фильтры `from`, `to`, `saleId`; STAFF — только свои за сегодня |
| GET | `/returns/{id}` | A (разд.) | `ReturnOwnerView` / `ReturnStaffView` |

`CreateReturnRequest`:

```json
{ "saleId": 1501, "reasonComment": "Не подошёл размер упаковки",
  "lines": [ { "saleItemId": 7731, "quantity": "1", "condition": "SALEABLE" } ] }
```

Валидация: `quantity ≤ sold − returned` (422 `RETURN_QTY_EXCEEDED`, `params.available`); окно (422 `RETURN_WINDOW_EXPIRED`, `params.windowDays`, `params.lastDay`); STAFF и не сегодняшняя продажа → 403 `RETURN_REQUIRES_OWNER` (D-061 п. 5). Ответ 201 содержит `number`, `refundMethod` (= способ оплаты чека), `refundAmount`, `damagedWriteOff` (если был брак), строки с `forcedDamaged` и партиями; OWNER — дополнительно `unitCost`, `costAmount`. Повтор с тем же ключом — тот же ответ с заголовком `Idempotent-Replayed: true`.

### 5.9. Сроки годности и риск (`expiration`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/expiry/batches` | A (разд.) | Группы `EXPIRED`, `TODAY`, `CRITICAL`, `HIGH`, `MEDIUM` по порогам (FR-141); STAFF — без денег (FR-146) |
| GET | `/expiry/risk` | A (разд.) | Оценка риска по партиям с объяснением (FR-181–FR-185); фильтры `level`, `categoryId` |
| GET | `/expiry/risk/summary` | O | Сумма под риском по уровням (для панели) |
| GET | `/expiry/actions` | A (разд.) | Центр действий: рекомендуемые действия (FR-142); STAFF — «выложить вперёд» и количества |
| POST | `/expiry/actions` | O / P:stock.writeoff | Отметить выполненным: `{ batchId, action, linkedDocType?, linkedDocId? }` (FR-143) |
| GET | `/expiry/saved?from=&to=` | O | «Сохранено от просрочки» (FR-186), с формулой |
| POST | `/expiry/recalculate` | O | Пересчёт по запросу (FR-144), не чаще 1 раза в минуту |

`RiskBatch` (OWNER): `batchId`, `batchNumber`, `product {id, name, unit}`, `expiryDate`, `daysLeft`, `sellDays`, `qtyOnHand`, `expectedSold`, `riskQty`, `level`, `group`, `blocked`, `markedDown`, `dailyDemand`, `lowData`, `avgCost`, `price`, `valueAtCost`, `valueAtRetail`, `recommendedActions[]`, `explanation { code, params }` (коды `EXPIRED`, `BLOCKED`, `NO_SALES`, `AT_RISK`, `NO_RISK`). STAFF — без `avgCost`, `price`, `valueAtCost`, `valueAtRetail` и денег в `params` (D-062).

Уточнения Sprint 8 (D-062): `POST /expiry/actions` доступен всем ролям, право проверяется по действию (`MOVE_FRONT` — все, `WRITE_OFF` — `stock.writeoff`, `MARKDOWN` и `RETURN_TO_SUPPLIER` — OWNER); тело `{ batchId, action, linkedDocType?, linkedDocId?, comment? }`; 201 — новая отметка, 200 — уже была. Ошибки: 422 `EXPIRY_ACTION_LINK_INVALID`, 422 `EXPIRY_MARKDOWN_MISSING`, 429 `RATE_LIMITED` у `/expiry/recalculate`.

### 5.10. Пополнение (`replenishment`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/replenishment/recommendations` | O | Группы по поставщику, «Без поставщика» последней (FR-191, FR-193, AC-REPL-10); фильтры `supplierId` (0 — без поставщика), `urgentOnly`, `categoryId` |
| GET | `/replenishment/recommendations/{productId}` | O | Одна рекомендация с объяснением (FR-192), в том числе «не нужно» |
| GET | `/replenishment/summary` | O | Для панели: рекомендаций, срочных, поставок сегодня, просроченных заказов (FR-172, FR-174) |
| POST | `/replenishment/orders` | O | Черновик заказа из выбранных: `{ supplierId, expectedDate?, lines: [{ productId, quantity }] }` → 201 `{ orderId }`. Рекомендацию и объяснение для строки сервер считает сам (FR-194, FR-195); товару без поставщика выбранный поставщик записывается как предпочтительный |
| GET | `/products/{id}/replenishment` | O | Параметры пополнения товара и связи с поставщиками: свой срок, последняя цена и дата (FR-028, FR-044) |
| PUT | `/products/{id}/replenishment` | O | `{ preferredSupplierId?, safetyDays? (0–30), orderMultiple?, minOrderQty?, suppliers: [{ supplierId, leadTimeDays? (0–60) }] }`; пустое поле — значение магазина |

Рекомендации считаются при каждом запросе по текущим данным (D-063) и никогда не создают заказ сами (BR-178): `POST /replenishment/orders` — единственный путь, и он требует действия OWNER.

Объяснение (`explanation.code = REPLENISHMENT_EXPLANATION`), параметры: `D`, `periodDays`, `L`, `R`, `safetyDays`, `SS`, `ROP`, `T`, `stock`, `expiringBeforeDelivery`, `A`, `E`, `expected[]` (заказ, дата, количество, `overdueDays`, `counted`), `need`, `multiple`, `minOrder`, `cap`, `result`, `recommended`, `flags` (`URGENT`, `LOW_DATA`, `CAPPED_BY_SHELF_LIFE`, `MIN_ORDER_EXCEEDS_SHELF_LIFE`). Текст собирает клиент по шаблону.

### 5.11. Расходы (`expenses`)

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/expenses` | O | `from`, `to` (по умолчанию текущий месяц), `categoryId`, `page`, `size`; в ответе `items`, `total` и `byCategory` по всему фильтру (FR-164) |
| POST | `/expenses` | O | `{ expenseDate, categoryId, amount, paymentMethod: CASH|CARD|TRANSFER|OTHER, comment }`; сумма > 0 и ≤ 10 000 000 (`VALIDATION_AMOUNT`), дата не позже сегодня |
| PUT | `/expenses/{id}` | O | Те же поля и `version`; аудит старого и нового значения (FR-163) |
| DELETE | `/expenses/{id}` | O | Мягкое удаление + аудит; 204 |
| GET | `/expense-categories` | O | Стандартные (`system: true`), затем свои, включая архивные |
| POST | `/expense-categories` | O | `{ name }`; повтор без учёта регистра — `CATEGORY_NAME_TAKEN` |
| PUT | `/expense-categories/{id}` | O | `{ name?, active?, version }`; стандартную — 409 `EXPENSE_CATEGORY_SYSTEM` |
| DELETE | `/expense-categories/{id}` | O | Своя — в архив; стандартную — 409 `EXPENSE_CATEGORY_SYSTEM` |
| GET | `/recurring-expenses` | O | Шаблоны, действующие сверху; `lastGeneratedFor` — день последнего созданного расхода (FR-166) |
| POST | `/recurring-expenses` | O | `{ categoryId, amount, paymentMethod, dayOfMonth: 1–28, comment? }`; 201 |
| PUT | `/recurring-expenses/{id}` | O | Те же поля, `active` и `version` |
| DELETE | `/recurring-expenses/{id}` | O | Отключить шаблон (не удаляется); 204 |

Ночная задача 00:10 Asia/Bishkek создаёт по шаблону расход за день `dayOfMonth`; повтор в том же месяце невозможен (уникальный индекс). У расхода в списке — `recurringExpenseId` (D-064).

### 5.12. Отчёты, финансы, панель (`reporting`, `finance`)

Период у всех отчётов: `from`, `to` включительно по дню продажи Asia/Bishkek; без них — текущий месяц до сегодня; длиннее 366 дней — 400 `REPORT_PERIOD_TOO_LONG` (D-060).

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/reports/sales` | O | `groupBy=DAY|PRODUCT|CATEGORY|CASHIER|PAYMENT_METHOD` (по умолчанию `DAY`); `SalesReportResponse` (FR-151) |
| GET | `/reports/gross-profit` | O | Те же группировки и ответ: чистая выручка, себестоимость, прибыль, маржа (FR-152) |
| GET | `/reports/pnl` | O | Управленческий P&L (FR-153) |
| GET | `/reports/margin` | O | Товары и категории по прибыли, `topByProfit` и `topByRevenue` по 20 (FR-154) |
| GET | `/reports/discounts` | O | `groupBy=DAY|CASHIER`; скидки на строку, на чек, уценка (FR-107) |
| GET | `/reports/write-offs` | O | `groupBy=REASON|PRODUCT|CATEGORY`; отмены вычитаются (FR-126) |
| GET | `/reports/{name}/export?format=csv` | O | Экспорт (FR-155): те же параметры; UTF-8 с BOM, «;», десятичная запятая. XLSX — после R1 |
| GET | `/dashboard/owner` | O | Сегодня, тот же день прошлой недели, месяц до сегодня, выручка по дням (FR-171) |
| GET | `/dashboard/staff` | A | `expiry` (число партий по группам сроков), `lowStock` (первые 10, доступно ≤ точки заказа) и `lowStockTotal`, `ownSaleCount`, `ownRevenue` — сумма своих чеков за сегодня, других денег нет (FR-173, AC-DASH-03) |
| GET | `/audit-log` | O | Фильтры `from`, `to` (дни Asia/Bishkek), `userId`, `eventType` (из справочника, иначе 400 `VALIDATION_FORMAT`); `cursor`, `size` ≤ 100 (по умолчанию 50). Ответ `{ items: [{ id, createdAt, userId, userName, eventType, entityType, entityId, oldValue, newValue }], nextCursor }`, новые сверху (FR-212) |

`SalesReportRow`: `key` (дата, id товара, категории — `"0"` без категории, кассира или способ оплаты), `label`, `unit`, `saleCount`, `quantity` (только для товара), `grossSales`, `markdown`, `lineDiscounts`, `receiptDiscounts`, `discounts`, `salesRevenue`, `returns`, `netRevenue`, `averageCheck` (`null` без чеков), `costOfSales`, `grossProfit`, `grossMarginPct` (`null` при чистой выручке 0). `SalesReportResponse`: `from`, `to`, `groupBy`, `rows`, `totals`, `disclaimer`.

Каждый ответ отчёта содержит поле `disclaimer`: «Управленческий отчёт. Не является бухгалтерской или налоговой отчётностью» (FR-157); экспорт — ту же строку в первой строке файла.

`PnlResponse`:

```json
{ "from": "2026-11-01", "to": "2026-11-30",
  "grossSales": "...", "discounts": "...", "salesRevenue": "...", "returns": "...", "netRevenue": "...",
  "costOfSales": "...", "grossProfit": "...", "grossMarginPct": "...",
  "losses": { "writeOffs": "...", "stockCountNet": "...", "total": "..." },
  "expenses": { "total": "...", "byCategory": [ { "categoryId": 1, "name": "Аренда", "amount": "..." } ] },
  "operatingProfit": "...", "disclaimer": "..." }
```

Формулы — `ALGORITHMS.md`, раздел 9.

### 5.13. Служебные маршруты

| Метод | Путь | Доступ | Описание |
|---|---|---|---|
| GET | `/actuator/health` | только сеть Docker | Проверка здоровья для Compose и Nginx |
| GET | `/v3/api-docs`, `/swagger-ui.html` | только профиль `dev` | OpenAPI |

Сброс пароля OWNER оператором (FR-008, D-011) — **не HTTP-маршрут**, а команда CLI в контейнере backend (`java -jar app.jar --operator.reset-owner-password=<login>`) с записью в аудит. Так у неё нет поверхности атаки из интернета.

---

## 6. Сводка покрытия требований API

| Группа | Маршрутов | Связь |
|---|---|---|
| Аутентификация | 6 | M01 |
| Магазин и сотрудники | 11 | M02 |
| Каталог | 17 | M03, M04 |
| Поставщики | 7 | M05 |
| Закупки | 15 | M06 |
| Склад, списания, инвентаризация | 22 | M07, M08, M09, M13 |
| Касса | 6 | M10, M11, M14 |
| Возвраты | 4 | M12 |
| Сроки и риск | 7 | M15, M19 |
| Пополнение | 3 | M20 |
| Расходы | 6 групп | M17 |
| Отчёты, панель, аудит | 10 | M16, M18, M22 |

Тест матрицы прав (NFR-032) обходит **все** маршруты из OpenAPI для ролей OWNER, STAFF и STAFF с каждым делегированным правом и сравнивает коды с таблицами этого раздела.
