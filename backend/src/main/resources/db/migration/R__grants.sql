-- Права ролей базы данных (DATABASE.md §6). Повторяемая миграция: применяется заново при изменении файла.
-- ${appRole}      — backend: только DML на рабочие таблицы, без DDL.
-- ${readonlyRole} — только чтение (диагностика оператором; роль резервного копирования входит в неё).
--
-- Таблицы только для добавления (audit_log, stock_movement, product_price_history, idempotency_key,
-- batch_risk_event) получат REVOKE UPDATE, DELETE в миграциях, которые их создают.

GRANT USAGE ON SCHEMA public TO ${appRole}, ${readonlyRole};

-- Таблицы и последовательности, которые создаст владелец в будущих миграциях
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${appRole};
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO ${appRole};
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO ${readonlyRole};

-- Уже существующие объекты
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ${appRole};
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO ${appRole};
GRANT SELECT ON ALL TABLES IN SCHEMA public TO ${readonlyRole};

-- История миграций — только для Flyway
REVOKE ALL ON TABLE flyway_schema_history FROM ${appRole};
