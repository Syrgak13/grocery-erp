-- Sprint 3. Поставщики, приёмка, минимальный склад (DATABASE.md §3.4–3.6, §3.11; D-050, D-057).
-- Права grocery_app выдаются по умолчанию (R__grants.sql); stock_movement и idempotency_key — только
-- добавление (отзыв UPDATE/DELETE здесь и в R__grants.sql).

-- ---------------------------------------------------------------- supplier
CREATE TABLE supplier (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id         bigint      NOT NULL REFERENCES store (id),
    name             text        NOT NULL,
    contact_person   text,
    phone            text,
    note             text,
    lead_time_days   smallint,
    order_cycle_days smallint,
    active           boolean     NOT NULL DEFAULT true,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    version          bigint      NOT NULL DEFAULT 0,
    CONSTRAINT uq_supplier_store_id UNIQUE (store_id, id),
    CONSTRAINT chk_supplier_name_length CHECK (char_length(name) BETWEEN 1 AND 120),
    CONSTRAINT chk_supplier_contact_length CHECK (contact_person IS NULL OR char_length(contact_person) <= 120),
    CONSTRAINT chk_supplier_phone_length CHECK (phone IS NULL OR char_length(phone) <= 40),
    CONSTRAINT chk_supplier_note_length CHECK (note IS NULL OR char_length(note) <= 1000),
    CONSTRAINT chk_supplier_lead_time CHECK (lead_time_days IS NULL OR lead_time_days BETWEEN 0 AND 60),
    CONSTRAINT chk_supplier_order_cycle CHECK (order_cycle_days IS NULL OR order_cycle_days BETWEEN 1 AND 30)
);

-- Повтор названия разрешён (AC-SUP-01: только предупреждение), поэтому индекс не уникальный
CREATE INDEX ix_supplier_store_name ON supplier (store_id, lower(name));

ALTER TABLE product
    ADD CONSTRAINT fk_product_preferred_supplier
        FOREIGN KEY (store_id, preferred_supplier_id) REFERENCES supplier (store_id, id);

-- ---------------------------------------------------------------- document_sequence
-- Номера документов и партий по порядку внутри магазина. Строка блокируется до конца транзакции
-- (INSERT ... ON CONFLICT DO UPDATE ... RETURNING), поэтому номера без повторов и без дыр.
CREATE TABLE document_sequence (
    store_id   bigint NOT NULL REFERENCES store (id),
    kind       text   NOT NULL,
    last_value bigint NOT NULL,
    PRIMARY KEY (store_id, kind),
    CONSTRAINT chk_document_sequence_kind CHECK (kind IN ('PURCHASE', 'BATCH'))
);

-- ---------------------------------------------------------------- purchase
CREATE TABLE purchase (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id       bigint        NOT NULL REFERENCES store (id),
    number         bigint,
    supplier_id    bigint,
    invoice_number text,
    invoice_date   date,
    status         text          NOT NULL DEFAULT 'DRAFT',
    total_amount   numeric(14,2),
    business_date  date,
    created_at     timestamptz   NOT NULL,
    created_by     bigint        NOT NULL,
    updated_at     timestamptz   NOT NULL,
    posted_at      timestamptz,
    posted_by      bigint,
    cancelled_at   timestamptz,
    cancelled_by   bigint,
    version        bigint        NOT NULL DEFAULT 0,
    CONSTRAINT uq_purchase_store_id UNIQUE (store_id, id),
    CONSTRAINT uq_purchase_number UNIQUE (store_id, number),
    CONSTRAINT fk_purchase_supplier FOREIGN KEY (store_id, supplier_id) REFERENCES supplier (store_id, id),
    CONSTRAINT fk_purchase_created_by FOREIGN KEY (store_id, created_by) REFERENCES app_user (store_id, id),
    CONSTRAINT chk_purchase_status CHECK (status IN ('DRAFT', 'POSTED', 'CANCELLED')),
    CONSTRAINT chk_purchase_invoice_number CHECK (invoice_number IS NULL OR char_length(invoice_number) <= 50),
    -- Проведённый документ имеет номер, сумму, дату и автора проведения
    CONSTRAINT chk_purchase_posted CHECK (status = 'DRAFT'
        OR (number IS NOT NULL AND total_amount IS NOT NULL AND business_date IS NOT NULL
            AND posted_at IS NOT NULL AND posted_by IS NOT NULL)),
    CONSTRAINT chk_purchase_cancelled CHECK (status <> 'CANCELLED' OR (cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL))
);

CREATE INDEX ix_purchase_store_status ON purchase (store_id, status, created_at DESC);
CREATE INDEX ix_purchase_store_author ON purchase (store_id, created_by, created_at DESC);

CREATE TABLE purchase_item (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id        bigint        NOT NULL,
    purchase_id     bigint        NOT NULL,
    line_no         smallint      NOT NULL,
    product_id      bigint        NOT NULL,
    quantity        numeric(12,3) NOT NULL,
    unit_cost       numeric(14,4) NOT NULL,
    line_amount     numeric(14,2) NOT NULL,
    expiry_date     date,
    production_date date,
    batch_id        bigint,
    product_name    text          NOT NULL,
    unit            text          NOT NULL,
    CONSTRAINT uq_purchase_item_line UNIQUE (purchase_id, line_no),
    CONSTRAINT fk_purchase_item_purchase FOREIGN KEY (store_id, purchase_id)
        REFERENCES purchase (store_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_purchase_item_product FOREIGN KEY (store_id, product_id) REFERENCES product (store_id, id),
    CONSTRAINT chk_purchase_item_qty CHECK (quantity > 0),
    CONSTRAINT chk_purchase_item_cost CHECK (unit_cost >= 0 AND unit_cost <= 1000000),
    CONSTRAINT chk_purchase_item_dates CHECK (production_date IS NULL OR expiry_date IS NULL OR production_date <= expiry_date)
);

CREATE INDEX ix_purchase_item_purchase ON purchase_item (purchase_id);

-- ---------------------------------------------------------------- product_stock
CREATE TABLE product_stock (
    store_id            bigint        NOT NULL,
    product_id          bigint        NOT NULL,
    qty_on_hand         numeric(12,3) NOT NULL DEFAULT 0,
    avg_cost            numeric(14,4),
    last_purchase_price numeric(14,4),
    first_receipt_date  date,
    updated_at          timestamptz   NOT NULL,
    PRIMARY KEY (store_id, product_id),
    CONSTRAINT fk_product_stock_product FOREIGN KEY (store_id, product_id) REFERENCES product (store_id, id),
    CONSTRAINT chk_product_stock_qty CHECK (qty_on_hand >= 0),
    CONSTRAINT chk_product_stock_avg CHECK (avg_cost IS NULL OR avg_cost >= 0)
);

-- ---------------------------------------------------------------- batch
CREATE TABLE batch (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id        bigint        NOT NULL,
    number          bigint        NOT NULL,
    product_id      bigint        NOT NULL,
    source_type     text          NOT NULL,
    source_id       bigint        NOT NULL,
    received_at     timestamptz   NOT NULL,
    expiry_date     date,
    production_date date,
    initial_qty     numeric(12,3) NOT NULL,
    qty_on_hand     numeric(12,3) NOT NULL,
    unit_cost       numeric(14,4) NOT NULL,
    status          text          NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT uq_batch_store_id UNIQUE (store_id, id),
    CONSTRAINT uq_batch_number UNIQUE (store_id, number),
    CONSTRAINT fk_batch_product FOREIGN KEY (store_id, product_id) REFERENCES product (store_id, id),
    CONSTRAINT chk_batch_source CHECK (source_type IN ('PURCHASE', 'STOCK_COUNT', 'OPENING_BALANCE')),
    CONSTRAINT chk_batch_initial CHECK (initial_qty > 0),
    CONSTRAINT chk_batch_qty CHECK (qty_on_hand >= 0),
    CONSTRAINT chk_batch_cost CHECK (unit_cost >= 0),
    CONSTRAINT chk_batch_status CHECK (status IN ('ACTIVE', 'BLOCKED', 'DEPLETED'))
);

-- FEFO (ALGORITHMS §3) и список партий товара по сроку
CREATE INDEX ix_batch_fefo ON batch (store_id, product_id, expiry_date NULLS LAST, received_at, id)
    WHERE qty_on_hand > 0 AND status = 'ACTIVE';
CREATE INDEX ix_batch_expiry ON batch (store_id, expiry_date) WHERE qty_on_hand > 0;
CREATE INDEX ix_batch_product ON batch (store_id, product_id);

ALTER TABLE purchase_item
    ADD CONSTRAINT fk_purchase_item_batch FOREIGN KEY (store_id, batch_id) REFERENCES batch (store_id, id);

-- ---------------------------------------------------------------- stock_movement
CREATE TABLE stock_movement (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id          bigint        NOT NULL,
    product_id        bigint        NOT NULL,
    batch_id          bigint        NOT NULL,
    type              text          NOT NULL,
    qty_delta         numeric(12,3) NOT NULL,
    unit_cost         numeric(14,4) NOT NULL,
    cost_amount       numeric(14,2) NOT NULL,
    avg_cost_after    numeric(14,4) NOT NULL,
    qty_after_product numeric(12,3) NOT NULL,
    doc_type          text          NOT NULL,
    doc_id            bigint        NOT NULL,
    doc_line_id       bigint,
    business_date     date          NOT NULL,
    created_at        timestamptz   NOT NULL,
    created_by        bigint        NOT NULL,
    CONSTRAINT fk_movement_product FOREIGN KEY (store_id, product_id) REFERENCES product (store_id, id),
    CONSTRAINT fk_movement_batch FOREIGN KEY (store_id, batch_id) REFERENCES batch (store_id, id),
    CONSTRAINT fk_movement_user FOREIGN KEY (store_id, created_by) REFERENCES app_user (store_id, id),
    CONSTRAINT chk_movement_type CHECK (type IN ('RECEIPT', 'RECEIPT_REVERSAL', 'SALE', 'CUSTOMER_RETURN',
        'WRITE_OFF', 'WRITE_OFF_REVERSAL', 'ADJUSTMENT_PLUS', 'ADJUSTMENT_MINUS')),
    -- Знак количества согласован с типом (ALGORITHMS §4.1)
    CONSTRAINT chk_movement_sign CHECK (
        (type IN ('RECEIPT', 'CUSTOMER_RETURN', 'WRITE_OFF_REVERSAL', 'ADJUSTMENT_PLUS') AND qty_delta > 0)
        OR (type IN ('RECEIPT_REVERSAL', 'SALE', 'WRITE_OFF', 'ADJUSTMENT_MINUS') AND qty_delta < 0)),
    CONSTRAINT chk_movement_cost CHECK (unit_cost >= 0 AND avg_cost_after >= 0 AND qty_after_product >= 0)
);

CREATE INDEX ix_movement_product_time ON stock_movement (store_id, product_id, created_at);
CREATE INDEX ix_movement_batch ON stock_movement (store_id, batch_id);
CREATE INDEX ix_movement_date_type ON stock_movement (store_id, business_date, type);
CREATE INDEX ix_movement_doc ON stock_movement (store_id, doc_type, doc_id);

COMMENT ON TABLE stock_movement IS 'Журнал движений запасов (FR-071): только добавление';
REVOKE UPDATE, DELETE, TRUNCATE ON stock_movement FROM ${appRole};

-- ---------------------------------------------------------------- idempotency_key
CREATE TABLE idempotency_key (
    store_id      bigint      NOT NULL REFERENCES store (id),
    key           uuid        NOT NULL,
    operation     text        NOT NULL,
    request_hash  bytea       NOT NULL,
    document_type text        NOT NULL,
    document_id   bigint      NOT NULL,
    created_by    bigint      NOT NULL,
    created_at    timestamptz NOT NULL,
    PRIMARY KEY (store_id, key),
    CONSTRAINT chk_idempotency_operation CHECK (operation IN ('SALE', 'RETURN', 'PURCHASE_POST', 'PURCHASE_CANCEL',
        'WRITE_OFF', 'WRITE_OFF_REVERSAL', 'STOCK_COUNT_POST'))
);

COMMENT ON TABLE idempotency_key IS 'Ключи идемпотентности проведения документов (BR-050–BR-054): только добавление';
REVOKE UPDATE, DELETE, TRUNCATE ON idempotency_key FROM ${appRole};
