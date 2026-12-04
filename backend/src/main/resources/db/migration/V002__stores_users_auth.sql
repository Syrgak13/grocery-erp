-- Sprint 1. Магазин, пользователи, refresh-токены и журнал аудита (DATABASE.md §3.1, §3.2, §3.11).
-- Выполняется под ролью grocery_owner. Права grocery_app выдаются по умолчанию (R__grants.sql),
-- журнал аудита — только INSERT и SELECT (DATABASE.md §6, AC-AUD-02).

-- ---------------------------------------------------------------- store
CREATE TABLE store (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        text        NOT NULL,
    address     text,
    phone       text,
    currency    char(3)     NOT NULL DEFAULT 'KGS',
    time_zone   text        NOT NULL DEFAULT 'Asia/Bishkek',
    status      text        NOT NULL DEFAULT 'ACTIVE',
    created_at  timestamptz NOT NULL,
    CONSTRAINT chk_store_name_length CHECK (char_length(name) BETWEEN 1 AND 120),
    CONSTRAINT chk_store_address_length CHECK (address IS NULL OR char_length(address) <= 300),
    CONSTRAINT chk_store_phone_length CHECK (phone IS NULL OR char_length(phone) <= 30),
    -- FR-012: валюта и часовой пояс фиксированы
    CONSTRAINT chk_store_currency CHECK (currency = 'KGS'),
    CONSTRAINT chk_store_time_zone CHECK (time_zone = 'Asia/Bishkek'),
    CONSTRAINT chk_store_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

COMMENT ON TABLE store IS 'Магазин — арендатор системы (BR-120)';

-- ---------------------------------------------------------------- store_settings
CREATE TABLE store_settings (
    store_id                  bigint       PRIMARY KEY REFERENCES store (id),
    block_on_expiry_day       boolean      NOT NULL DEFAULT false,
    expiry_t1_days            smallint     NOT NULL DEFAULT 3,
    expiry_t2_days            smallint     NOT NULL DEFAULT 7,
    expiry_t3_days            smallint     NOT NULL DEFAULT 14,
    risk_window_days          smallint     NOT NULL DEFAULT 28,
    staff_discount_limit_pct  numeric(5,2) NOT NULL DEFAULT 10.00,
    return_window_days        smallint     NOT NULL DEFAULT 14,
    default_lead_time_days    smallint     NOT NULL DEFAULT 2,
    default_order_cycle_days  smallint     NOT NULL DEFAULT 7,
    default_safety_days       smallint     NOT NULL DEFAULT 2,
    overdue_order_ignore_days smallint     NOT NULL DEFAULT 14,
    version                   bigint       NOT NULL DEFAULT 0,
    updated_at                timestamptz  NOT NULL,
    updated_by                bigint,
    CONSTRAINT chk_settings_expiry_thresholds
        CHECK (1 <= expiry_t1_days AND expiry_t1_days < expiry_t2_days
               AND expiry_t2_days < expiry_t3_days AND expiry_t3_days <= 60),
    CONSTRAINT chk_settings_risk_window CHECK (risk_window_days BETWEEN 7 AND 90),
    CONSTRAINT chk_settings_discount_limit CHECK (staff_discount_limit_pct BETWEEN 0 AND 50),
    CONSTRAINT chk_settings_return_window CHECK (return_window_days BETWEEN 0 AND 30),
    CONSTRAINT chk_settings_lead_time CHECK (default_lead_time_days BETWEEN 0 AND 60),
    CONSTRAINT chk_settings_order_cycle CHECK (default_order_cycle_days BETWEEN 1 AND 30),
    CONSTRAINT chk_settings_safety_days CHECK (default_safety_days BETWEEN 0 AND 30),
    CONSTRAINT chk_settings_overdue_ignore CHECK (overdue_order_ignore_days BETWEEN 1 AND 60)
);

COMMENT ON TABLE store_settings IS 'Настройки магазина 1:1 (FR-011); version — оптимистическая блокировка';

-- ---------------------------------------------------------------- app_user
CREATE TABLE app_user (
    id                   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id             bigint      NOT NULL REFERENCES store (id),
    login                text        NOT NULL,
    full_name            text        NOT NULL,
    password_hash        text        NOT NULL,
    role                 text        NOT NULL,
    active               boolean     NOT NULL DEFAULT true,
    token_version        integer     NOT NULL DEFAULT 0,
    must_change_password boolean     NOT NULL DEFAULT false,
    failed_login_count   smallint    NOT NULL DEFAULT 0,
    failure_window_started_at timestamptz,
    locked_until         timestamptz,
    last_login_at        timestamptz,
    created_at           timestamptz NOT NULL,
    created_by           bigint,
    updated_at           timestamptz NOT NULL,
    updated_by           bigint,
    version              bigint      NOT NULL DEFAULT 0,
    CONSTRAINT uq_app_user_store_id UNIQUE (store_id, id),
    -- BR-123: логин уникален во всей системе; хранится в нижнем регистре
    CONSTRAINT uq_app_user_login UNIQUE (login),
    CONSTRAINT chk_app_user_login_lower CHECK (login = lower(login)),
    CONSTRAINT chk_app_user_login_format CHECK (login ~ '^[a-z0-9._-]{3,40}$'),
    CONSTRAINT chk_app_user_full_name_length CHECK (char_length(full_name) BETWEEN 1 AND 100),
    CONSTRAINT chk_app_user_role CHECK (role IN ('OWNER', 'STAFF')),
    CONSTRAINT chk_app_user_failed_count CHECK (failed_login_count >= 0),
    CONSTRAINT chk_app_user_hash_format CHECK (password_hash LIKE '$argon2id$%')
);

-- FR-016: подсчёт активных учётных записей магазина
CREATE INDEX ix_app_user_store_active ON app_user (store_id) WHERE active;

COMMENT ON COLUMN app_user.token_version IS 'Увеличивается при деактивации, смене/сбросе пароля, выходе везде (FR-006)';
COMMENT ON COLUMN app_user.failure_window_started_at IS 'Начало серии неудачных входов: 5 неудач за 15 минут → блокировка (FR-003)';

-- ---------------------------------------------------------------- user_permission
CREATE TABLE user_permission (
    store_id    bigint      NOT NULL,
    user_id     bigint      NOT NULL,
    permission  text        NOT NULL,
    granted_by  bigint      NOT NULL,
    granted_at  timestamptz NOT NULL,
    PRIMARY KEY (store_id, user_id, permission),
    -- DIR-009: право и пользователь всегда из одного магазина
    CONSTRAINT fk_user_permission_user FOREIGN KEY (store_id, user_id) REFERENCES app_user (store_id, id),
    CONSTRAINT fk_user_permission_granted_by FOREIGN KEY (store_id, granted_by) REFERENCES app_user (store_id, id),
    CONSTRAINT chk_user_permission_code
        CHECK (permission IN ('purchase.receive', 'stock.count', 'stock.writeoff'))
);

-- ---------------------------------------------------------------- refresh_token
CREATE TABLE refresh_token (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id           bigint      NOT NULL REFERENCES app_user (id),
    family_id         uuid        NOT NULL,
    token_hash        bytea       NOT NULL,
    -- token_version пользователя на момент выдачи: смена версии делает цепочку недействительной
    token_version     integer     NOT NULL,
    issued_at         timestamptz NOT NULL,
    last_used_at      timestamptz NOT NULL,
    family_expires_at timestamptz NOT NULL,
    replaced_by_id    bigint REFERENCES refresh_token (id),
    revoked_at        timestamptz,
    revoke_reason     text,
    user_agent        text,
    ip                inet,
    CONSTRAINT uq_refresh_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_refresh_token_hash_length CHECK (octet_length(token_hash) = 32),
    CONSTRAINT chk_refresh_token_revoke_reason
        CHECK (revoke_reason IS NULL OR revoke_reason IN ('LOGOUT', 'ROTATED', 'REUSE_DETECTED', 'USER_CHANGED')),
    CONSTRAINT chk_refresh_token_revoked_pair CHECK ((revoked_at IS NULL) = (revoke_reason IS NULL)),
    CONSTRAINT chk_refresh_token_user_agent_length CHECK (user_agent IS NULL OR char_length(user_agent) <= 300)
);

CREATE INDEX ix_refresh_token_user_active ON refresh_token (user_id) WHERE revoked_at IS NULL;
CREATE INDEX ix_refresh_token_family ON refresh_token (family_id);

COMMENT ON TABLE refresh_token IS 'Только SHA-256 токена; сам токен хранится лишь в cookie браузера (SECURITY §2.3)';

-- ---------------------------------------------------------------- audit_log
CREATE TABLE audit_log (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id     bigint REFERENCES store (id),
    user_id      bigint REFERENCES app_user (id),
    event_type   text        NOT NULL,
    entity_type  text,
    entity_id    bigint,
    old_value    jsonb,
    new_value    jsonb,
    ip           inet,
    request_id   uuid,
    created_at   timestamptz NOT NULL,
    CONSTRAINT chk_audit_event_type_format CHECK (event_type ~ '^[A-Z][A-Z_]{1,63}$')
);

CREATE INDEX ix_audit_store_time ON audit_log (store_id, created_at DESC);
CREATE INDEX ix_audit_store_user_time ON audit_log (store_id, user_id, created_at DESC);
CREATE INDEX ix_audit_store_event_time ON audit_log (store_id, event_type, created_at DESC);

COMMENT ON TABLE audit_log IS 'Журнал аудита (FR-211–FR-214): только добавление, без паролей, хешей и токенов';

-- Права по умолчанию дали grocery_app полный DML; журнал — только INSERT и SELECT (AC-AUD-02, NFR-036)
REVOKE UPDATE, DELETE, TRUNCATE ON audit_log FROM ${appRole};
