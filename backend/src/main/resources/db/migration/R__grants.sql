-- Права ролей базы данных (DATABASE.md §6). Повторяемая миграция: применяется заново при изменении файла.
-- ${appRole}      — backend: только DML на рабочие таблицы, без DDL.
-- ${readonlyRole} — только чтение (диагностика оператором; роль резервного копирования входит в неё).
--
-- Таблицы только для добавления (audit_log, stock_movement, product_price_history, idempotency_key,
-- batch_risk_event) получают REVOKE UPDATE, DELETE в миграциях, которые их создают, и ещё раз в конце
-- этого файла: повторяемая миграция выполняется после версионных и иначе вернула бы эти права.

GRANT USAGE ON SCHEMA public TO ${appRole}, ${readonlyRole};

-- Таблицы и последовательности, которые создаст владелец в будущих миграциях
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${appRole};
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO ${appRole};
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON TABLES TO ${readonlyRole};
-- pg_dump читает состояние последовательностей (резервная копия под grocery_backup, Sprint 10, D-064)
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT ON SEQUENCES TO ${readonlyRole};

-- Уже существующие объекты
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO ${appRole};
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO ${appRole};
GRANT SELECT ON ALL TABLES IN SCHEMA public TO ${readonlyRole};
GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO ${readonlyRole};

-- История миграций — только для Flyway
REVOKE ALL ON TABLE flyway_schema_history FROM ${appRole};

-- Журналы только для добавления (DATABASE.md §6, AC-AUD-02): снять права, выданные строкой «ON ALL TABLES» выше
DO $$
DECLARE
    append_only text;
BEGIN
    FOREACH append_only IN ARRAY ARRAY['audit_log', 'stock_movement', 'product_price_history',
                                       'idempotency_key', 'batch_risk_event']
    LOOP
        IF to_regclass('public.' || append_only) IS NOT NULL THEN
            EXECUTE format('REVOKE UPDATE, DELETE, TRUNCATE ON TABLE public.%I FROM ${appRole}', append_only);
        END IF;
    END LOOP;
END
$$;
