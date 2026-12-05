-- Sprint 9: заказы поставщику, связь товар–поставщик (DATABASE.md §3.4–3.5, FR-044, FR-057–060, BR-131, BR-150–153).
-- Рекомендации пополнения не хранятся: они считаются при каждом запросе (план Sprint 9, как риск в D-062).

ALTER TABLE document_sequence DROP CONSTRAINT chk_document_sequence_kind;
ALTER TABLE document_sequence ADD CONSTRAINT chk_document_sequence_kind
    CHECK (kind IN ('PURCHASE', 'BATCH', 'WRITE_OFF', 'STOCK_COUNT', 'PRODUCT_IMPORT', 'SALE', 'RETURN',
                    'PURCHASE_ORDER'));

-- ---------------------------------------------------------------- product_supplier
-- Пара товар–поставщик: свой срок поставки (BR-131) и последняя закупочная цена (обновляется при проведении приёмки).
CREATE TABLE product_supplier (
    store_id            bigint        NOT NULL,
    product_id          bigint        NOT NULL,
    supplier_id         bigint        NOT NULL,
    lead_time_days      smallint,
    last_purchase_price numeric(14,4),
    last_purchase_at    timestamptz,
    PRIMARY KEY (store_id, product_id, supplier_id),
    CONSTRAINT fk_product_supplier_product FOREIGN KEY (store_id, product_id) REFERENCES product (store_id, id),
    CONSTRAINT fk_product_supplier_supplier FOREIGN KEY (store_id, supplier_id) REFERENCES supplier (store_id, id),
    CONSTRAINT chk_product_supplier_lead CHECK (lead_time_days IS NULL OR lead_time_days BETWEEN 0 AND 60),
    CONSTRAINT chk_product_supplier_price CHECK (last_purchase_price IS NULL OR last_purchase_price >= 0)
);

CREATE INDEX ix_product_supplier_last ON product_supplier (store_id, product_id, last_purchase_at DESC NULLS LAST);

-- Пары по уже проведённым приёмкам: последняя цена и дата каждой пары
INSERT INTO product_supplier (store_id, product_id, supplier_id, last_purchase_price, last_purchase_at)
SELECT DISTINCT ON (p.store_id, pi.product_id, p.supplier_id)
       p.store_id, pi.product_id, p.supplier_id, pi.unit_cost, p.posted_at
FROM purchase p
JOIN purchase_item pi ON pi.purchase_id = p.id AND pi.store_id = p.store_id
WHERE p.status = 'POSTED' AND p.supplier_id IS NOT NULL
ORDER BY p.store_id, pi.product_id, p.supplier_id, p.posted_at DESC, pi.line_no DESC;

-- ---------------------------------------------------------------- purchase_order
CREATE TABLE purchase_order (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id      bigint      NOT NULL REFERENCES store (id),
    number        bigint      NOT NULL,
    supplier_id   bigint      NOT NULL,
    status        text        NOT NULL DEFAULT 'DRAFT',
    expected_date date,
    comment       text,
    created_at    timestamptz NOT NULL,
    created_by    bigint      NOT NULL,
    updated_at    timestamptz NOT NULL,
    ordered_at    timestamptz,
    ordered_by    bigint,
    closed_at     timestamptz,
    closed_by     bigint,
    version       bigint      NOT NULL DEFAULT 0,
    CONSTRAINT uq_purchase_order_store_id UNIQUE (store_id, id),
    CONSTRAINT uq_purchase_order_number UNIQUE (store_id, number),
    CONSTRAINT fk_purchase_order_supplier FOREIGN KEY (store_id, supplier_id) REFERENCES supplier (store_id, id),
    CONSTRAINT fk_purchase_order_created_by FOREIGN KEY (store_id, created_by) REFERENCES app_user (store_id, id),
    CONSTRAINT chk_purchase_order_status
        CHECK (status IN ('DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED')),
    CONSTRAINT chk_purchase_order_expected CHECK (status = 'DRAFT' OR status = 'CANCELLED' OR expected_date IS NOT NULL),
    CONSTRAINT chk_purchase_order_ordered CHECK (status IN ('DRAFT', 'CANCELLED')
        OR (ordered_at IS NOT NULL AND ordered_by IS NOT NULL)),
    CONSTRAINT chk_purchase_order_comment CHECK (comment IS NULL OR char_length(comment) <= 500)
);

CREATE INDEX ix_purchase_order_open ON purchase_order (store_id, status, expected_date)
    WHERE status IN ('ORDERED', 'PARTIALLY_RECEIVED');
CREATE INDEX ix_purchase_order_list ON purchase_order (store_id, created_at DESC);

CREATE TABLE purchase_order_item (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id          bigint        NOT NULL,
    purchase_order_id bigint        NOT NULL,
    line_no           smallint      NOT NULL,
    product_id        bigint        NOT NULL,
    ordered_qty       numeric(12,3) NOT NULL,
    received_qty      numeric(12,3) NOT NULL DEFAULT 0,
    cancelled_qty     numeric(12,3) NOT NULL DEFAULT 0,
    recommended_qty   numeric(12,3),
    explanation       jsonb,
    CONSTRAINT uq_purchase_order_item_store_id UNIQUE (store_id, id),
    CONSTRAINT uq_purchase_order_item_line UNIQUE (purchase_order_id, line_no),
    CONSTRAINT uq_purchase_order_item_product UNIQUE (purchase_order_id, product_id),
    CONSTRAINT fk_purchase_order_item_order FOREIGN KEY (store_id, purchase_order_id)
        REFERENCES purchase_order (store_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_purchase_order_item_product FOREIGN KEY (store_id, product_id) REFERENCES product (store_id, id),
    CONSTRAINT chk_purchase_order_item_qty CHECK (ordered_qty > 0 AND received_qty >= 0 AND cancelled_qty >= 0),
    -- Принятое может превысить заказанное (поставщик привёз больше), отменяется только непринятый остаток
    CONSTRAINT chk_purchase_order_item_cancel CHECK (cancelled_qty <= GREATEST(ordered_qty - received_qty, 0)),
    CONSTRAINT chk_purchase_order_item_rec CHECK (recommended_qty IS NULL OR recommended_qty >= 0)
);

CREATE INDEX ix_purchase_order_item_order ON purchase_order_item (purchase_order_id);
CREATE INDEX ix_purchase_order_item_product ON purchase_order_item (store_id, product_id);

-- ---------------------------------------------------------------- приёмка по заказу (FR-058)
ALTER TABLE purchase ADD COLUMN purchase_order_id bigint;
ALTER TABLE purchase ADD CONSTRAINT fk_purchase_order
    FOREIGN KEY (store_id, purchase_order_id) REFERENCES purchase_order (store_id, id);
CREATE INDEX ix_purchase_purchase_order ON purchase (store_id, purchase_order_id) WHERE purchase_order_id IS NOT NULL;

ALTER TABLE purchase_item ADD COLUMN purchase_order_item_id bigint;
ALTER TABLE purchase_item ADD CONSTRAINT fk_purchase_item_order_item
    FOREIGN KEY (store_id, purchase_order_item_id) REFERENCES purchase_order_item (store_id, id);
