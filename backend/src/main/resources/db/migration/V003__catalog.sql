-- Sprint 2. Каталог: категории, товары, штрихкоды, история цен (DATABASE.md §3.3).
-- pg_trgm уже создано в V001. Права grocery_app выдаются по умолчанию (R__grants.sql);
-- product_price_history — только добавление (отзыв UPDATE/DELETE здесь и в R__grants.sql).

-- ---------------------------------------------------------------- category
CREATE TABLE category (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id    bigint      NOT NULL REFERENCES store (id),
    parent_id   bigint,
    name        text        NOT NULL,
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL,
    updated_at  timestamptz NOT NULL,
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT uq_category_store_id UNIQUE (store_id, id),
    -- DIR-009: родитель всегда из того же магазина
    CONSTRAINT fk_category_parent FOREIGN KEY (store_id, parent_id) REFERENCES category (store_id, id),
    CONSTRAINT chk_category_name_length CHECK (char_length(name) BETWEEN 1 AND 80),
    CONSTRAINT chk_category_not_self_parent CHECK (parent_id IS NULL OR parent_id <> id)
);

-- Имя уникально среди активных соседей без учёта регистра (D-056: архивная категория не занимает имя)
CREATE UNIQUE INDEX uq_category_sibling_name
    ON category (store_id, COALESCE(parent_id, 0), lower(name)) WHERE active;

-- ---------------------------------------------------------------- product
CREATE TABLE product (
    id                    bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id              bigint        NOT NULL REFERENCES store (id),
    code                  integer       NOT NULL,
    name                  text          NOT NULL,
    -- Для поиска: нижний регистр и «ё» → «е» (D-056)
    search_name           text          NOT NULL,  -- lower + «ё»→«е», заполняет приложение (D-056)
    category_id           bigint,
    unit                  text          NOT NULL,
    retail_price          numeric(14,2) NOT NULL,
    track_expiry          boolean       NOT NULL DEFAULT true,
    shelf_life_days       smallint,
    -- Внешний ключ на поставщика появится вместе с таблицей supplier (Sprint 3)
    preferred_supplier_id bigint,
    safety_days           smallint,
    order_multiple        numeric(12,3),
    min_order_qty         numeric(12,3),
    -- Первое движение склада блокирует смену единицы (FR-030); выставляет модуль inventory
    has_movements         boolean       NOT NULL DEFAULT false,
    active                boolean       NOT NULL DEFAULT true,
    created_at            timestamptz   NOT NULL,
    created_by            bigint,
    updated_at            timestamptz   NOT NULL,
    updated_by            bigint,
    version               bigint        NOT NULL DEFAULT 0,
    CONSTRAINT uq_product_store_id UNIQUE (store_id, id),
    CONSTRAINT uq_product_store_code UNIQUE (store_id, code),
    CONSTRAINT fk_product_category FOREIGN KEY (store_id, category_id) REFERENCES category (store_id, id),
    CONSTRAINT chk_product_code CHECK (code > 0),
    CONSTRAINT chk_product_name_length CHECK (char_length(name) BETWEEN 1 AND 200),
    CONSTRAINT chk_product_unit CHECK (unit IN ('PCS', 'KG', 'L')),
    -- BR-074 и AC-CAT-02: цена больше нуля и не больше 1 000 000,00
    CONSTRAINT chk_product_price CHECK (retail_price > 0 AND retail_price <= 1000000),
    CONSTRAINT chk_product_shelf_life CHECK (shelf_life_days IS NULL OR shelf_life_days BETWEEN 1 AND 3650),
    CONSTRAINT chk_product_shelf_life_tracked CHECK (track_expiry OR shelf_life_days IS NULL),
    CONSTRAINT chk_product_safety_days CHECK (safety_days IS NULL OR safety_days BETWEEN 0 AND 30),
    CONSTRAINT chk_product_order_multiple CHECK (order_multiple IS NULL OR order_multiple > 0),
    CONSTRAINT chk_product_min_order CHECK (min_order_qty IS NULL OR min_order_qty >= 0)
);

CREATE INDEX ix_product_search ON product USING gin (search_name gin_trgm_ops);
CREATE INDEX ix_product_store_category ON product (store_id, category_id) WHERE active;
CREATE INDEX ix_product_store_active ON product (store_id, active);

-- ---------------------------------------------------------------- product_barcode
CREATE TABLE product_barcode (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id       bigint      NOT NULL,
    product_id     bigint      NOT NULL,
    barcode        text        NOT NULL,
    -- Копия product.active: штрихкод уникален только среди активных товаров (FR-034)
    product_active boolean     NOT NULL DEFAULT true,
    created_at     timestamptz NOT NULL,
    CONSTRAINT fk_product_barcode_product FOREIGN KEY (store_id, product_id) REFERENCES product (store_id, id),
    CONSTRAINT uq_product_barcode_per_product UNIQUE (product_id, barcode),
    CONSTRAINT chk_product_barcode_format CHECK (barcode ~ '^[!-~]{1,32}$')
);

CREATE UNIQUE INDEX uq_product_barcode_active ON product_barcode (store_id, barcode) WHERE product_active;
CREATE INDEX ix_product_barcode_product ON product_barcode (product_id);

-- ---------------------------------------------------------------- product_price_history
CREATE TABLE product_price_history (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id    bigint        NOT NULL,
    product_id  bigint        NOT NULL,
    old_price   numeric(14,2),
    new_price   numeric(14,2) NOT NULL,
    changed_by  bigint        NOT NULL,
    changed_at  timestamptz   NOT NULL,
    CONSTRAINT fk_price_history_product FOREIGN KEY (store_id, product_id) REFERENCES product (store_id, id),
    CONSTRAINT fk_price_history_user FOREIGN KEY (store_id, changed_by) REFERENCES app_user (store_id, id)
);

CREATE INDEX ix_price_history_product_time ON product_price_history (store_id, product_id, changed_at DESC);

COMMENT ON TABLE product_price_history IS 'История розничных цен (FR-029): только добавление';

REVOKE UPDATE, DELETE, TRUNCATE ON product_price_history FROM ${appRole};
