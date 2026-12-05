-- Sprint 8: сроки годности, риск и центр действий (DATABASE.md §3, ALGORITHMS §10, D-062).
-- Сам риск не хранится: он считается по текущим остаткам при каждом запросе (план Sprint 8, вопрос 2).

-- Переход партии в CRITICAL или HIGH (BR-167): основа оценки «сохранено от просрочки». Только добавление.
CREATE TABLE batch_risk_event (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id           bigint        NOT NULL,
    batch_id           bigint        NOT NULL,
    level              text          NOT NULL,
    risk_qty           numeric(12,3) NOT NULL,
    unit_cost_at_event numeric(14,4) NOT NULL,
    event_date         date          NOT NULL,
    created_at         timestamptz   NOT NULL,
    CONSTRAINT uq_batch_risk_event UNIQUE (store_id, batch_id, level),
    CONSTRAINT fk_batch_risk_event_batch FOREIGN KEY (store_id, batch_id) REFERENCES batch (store_id, id),
    CONSTRAINT chk_batch_risk_event_level CHECK (level IN ('CRITICAL', 'HIGH')),
    CONSTRAINT chk_batch_risk_event_qty CHECK (risk_qty > 0 AND unit_cost_at_event >= 0)
);

CREATE INDEX ix_batch_risk_event_date ON batch_risk_event (store_id, event_date);

REVOKE UPDATE, DELETE, TRUNCATE ON TABLE batch_risk_event FROM ${appRole};

-- Отметка выполнения действия центра действий (FR-143). Одно действие одного вида на партию:
-- повторная отметка возвращает существующую.
CREATE TABLE expiry_action (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id        bigint      NOT NULL,
    batch_id        bigint      NOT NULL,
    action          text        NOT NULL,
    level_at_action text        NOT NULL,
    linked_doc_type text,
    linked_doc_id   bigint,
    comment         text,
    done_by         bigint      NOT NULL,
    done_at         timestamptz NOT NULL,
    CONSTRAINT uq_expiry_action UNIQUE (store_id, batch_id, action),
    CONSTRAINT fk_expiry_action_batch FOREIGN KEY (store_id, batch_id) REFERENCES batch (store_id, id),
    CONSTRAINT fk_expiry_action_user FOREIGN KEY (store_id, done_by) REFERENCES app_user (store_id, id),
    CONSTRAINT chk_expiry_action CHECK (action IN ('MARKDOWN', 'MOVE_FRONT', 'RETURN_TO_SUPPLIER', 'WRITE_OFF')),
    CONSTRAINT chk_expiry_action_level CHECK (level_at_action IN ('EXPIRED', 'CRITICAL', 'HIGH', 'MEDIUM', 'LOW')),
    CONSTRAINT chk_expiry_action_link CHECK ((linked_doc_type IS NULL) = (linked_doc_id IS NULL)
                                             AND (linked_doc_type IS NULL OR linked_doc_type = 'WRITE_OFF')),
    CONSTRAINT chk_expiry_action_comment CHECK (comment IS NULL OR char_length(comment) <= 500)
);

CREATE INDEX ix_expiry_action_store_date ON expiry_action (store_id, done_at DESC);
