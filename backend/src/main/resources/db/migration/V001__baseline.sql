-- Sprint 0. Базовая миграция: расширения и комментарий к схеме.
-- Таблицы бизнес-модулей появляются в следующих миграциях (Sprint 1: store, app_user, audit_log, ...).
-- Выполняется под ролью grocery_owner. Применённые миграции не редактируются (CLAUDE.md, правило 10).

-- Поиск по части названия товара (NFR-003, DATABASE.md §1). pg_trgm — доверенное расширение,
-- владелец базы может создать его без прав суперпользователя.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

COMMENT ON SCHEMA public IS 'Grocery ERP: схема приложения, владелец grocery_owner';
