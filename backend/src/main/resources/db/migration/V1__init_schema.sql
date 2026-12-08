-- =====================================================================
--  "От ларька до торговой сети" - базовая схема
--  PostgreSQL 17 / Flyway
-- =====================================================================

CREATE TABLE district (
    id                     BIGSERIAL PRIMARY KEY,
    code                   VARCHAR(32)  NOT NULL UNIQUE,
    name                   VARCHAR(80)  NOT NULL,
    description            VARCHAR(400),
    min_x                  NUMERIC(10,2) NOT NULL,
    max_x                  NUMERIC(10,2) NOT NULL,
    min_z                  NUMERIC(10,2) NOT NULL,
    max_z                  NUMERIC(10,2) NOT NULL,
    wealth_index           NUMERIC(6,3)  NOT NULL DEFAULT 1.000,
    foot_traffic           NUMERIC(8,3)  NOT NULL DEFAULT 100.000,
    rent_multiplier        NUMERIC(6,3)  NOT NULL DEFAULT 1.000,
    opening_cost_multiplier NUMERIC(6,3) NOT NULL DEFAULT 1.000,
    price_sensitivity      NUMERIC(6,3)  NOT NULL DEFAULT 1.000,
    preference_profile     VARCHAR(120)  NOT NULL DEFAULT 'FOOD,DRINKS',
    color_hex              VARCHAR(9)    NOT NULL DEFAULT '#7aa2f7'
);

CREATE TABLE product_category (
    id           BIGSERIAL PRIMARY KEY,
    code         VARCHAR(32) NOT NULL UNIQUE,
    name         VARCHAR(80) NOT NULL,
    base_demand  NUMERIC(6,3) NOT NULL DEFAULT 1.000,
    icon         VARCHAR(16)
);

CREATE TABLE product (
    id               BIGSERIAL PRIMARY KEY,
    sku              VARCHAR(32)  NOT NULL UNIQUE,
    name             VARCHAR(120) NOT NULL,
    category_id      BIGINT       NOT NULL REFERENCES product_category (id),
    unit             VARCHAR(16)  NOT NULL DEFAULT 'шт',
    purchase_price   NUMERIC(12,2) NOT NULL,
    retail_price     NUMERIC(12,2) NOT NULL,
    base_demand      NUMERIC(6,3)  NOT NULL DEFAULT 1.000,
    price_elasticity NUMERIC(6,3)  NOT NULL DEFAULT 1.500,
    active           BOOLEAN       NOT NULL DEFAULT TRUE,
    CONSTRAINT product_price_positive CHECK (purchase_price >= 0 AND retail_price >= 0)
);
CREATE INDEX idx_product_category ON product (category_id);

CREATE TABLE supplier (
    id             BIGSERIAL PRIMARY KEY,
    code           VARCHAR(32)  NOT NULL UNIQUE,
    name           VARCHAR(120) NOT NULL,
    description    VARCHAR(400),
    district_id    BIGINT REFERENCES district (id),
    markup         NUMERIC(6,3)  NOT NULL DEFAULT 1.000,
    delivery_fee   NUMERIC(12,2) NOT NULL DEFAULT 0,
    min_order_value NUMERIC(12,2) NOT NULL DEFAULT 0,
    lead_time_hours INTEGER      NOT NULL DEFAULT 12,
    reliability    NUMERIC(6,3)  NOT NULL DEFAULT 0.950
);

CREATE TABLE supplier_offer (
    id          BIGSERIAL PRIMARY KEY,
    supplier_id BIGINT NOT NULL REFERENCES supplier (id) ON DELETE CASCADE,
    product_id  BIGINT NOT NULL REFERENCES product (id) ON DELETE CASCADE,
    unit_price  NUMERIC(12,2) NOT NULL,
    min_quantity INTEGER NOT NULL DEFAULT 1,
    available   BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_supplier_offer UNIQUE (supplier_id, product_id)
);
CREATE INDEX idx_supplier_offer_product ON supplier_offer (product_id);

CREATE TABLE player (
    id                 BIGSERIAL PRIMARY KEY,
    name               VARCHAR(64) NOT NULL UNIQUE,
    balance            NUMERIC(14,2) NOT NULL DEFAULT 0,
    level              INTEGER NOT NULL DEFAULT 1,
    experience         INTEGER NOT NULL DEFAULT 0,
    game_day           INTEGER NOT NULL DEFAULT 1,
    current_district_id BIGINT REFERENCES district (id),
    position_x         NUMERIC(10,2) NOT NULL DEFAULT 0,
    position_y         NUMERIC(10,2) NOT NULL DEFAULT 0,
    position_z         NUMERIC(10,2) NOT NULL DEFAULT 0,
    camera_yaw         NUMERIC(10,4) NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_played_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    version            BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT player_balance_non_negative CHECK (balance >= 0)
);

CREATE TABLE game_progress (
    id               BIGSERIAL PRIMARY KEY,
    player_id        BIGINT NOT NULL UNIQUE REFERENCES player (id) ON DELETE CASCADE,
    level            INTEGER NOT NULL DEFAULT 1,
    experience       INTEGER NOT NULL DEFAULT 0,
    total_revenue    NUMERIC(16,2) NOT NULL DEFAULT 0,
    total_profit     NUMERIC(16,2) NOT NULL DEFAULT 0,
    total_sales_count INTEGER NOT NULL DEFAULT 0,
    stores_opened    INTEGER NOT NULL DEFAULT 0,
    upgrades_bought  INTEGER NOT NULL DEFAULT 0,
    unlocked_features VARCHAR(255) NOT NULL DEFAULT 'BASIC',
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE city_building (
    id          BIGSERIAL PRIMARY KEY,
    district_id BIGINT NOT NULL REFERENCES district (id),
    type        VARCHAR(32) NOT NULL,
    name        VARCHAR(120),
    x           NUMERIC(10,2) NOT NULL,
    z           NUMERIC(10,2) NOT NULL,
    width       NUMERIC(10,2) NOT NULL,
    depth       NUMERIC(10,2) NOT NULL,
    height      NUMERIC(10,2) NOT NULL,
    rotation    NUMERIC(10,4) NOT NULL DEFAULT 0,
    color       VARCHAR(9),
    interactive BOOLEAN NOT NULL DEFAULT FALSE,
    supplier_id BIGINT REFERENCES supplier (id),
    business_slot BOOLEAN NOT NULL DEFAULT FALSE,
    slot_price  NUMERIC(14,2)
);
CREATE INDEX idx_city_building_district ON city_building (district_id);
CREATE INDEX idx_city_building_type ON city_building (type);

CREATE TABLE store (
    id                 BIGSERIAL PRIMARY KEY,
    player_id          BIGINT NOT NULL REFERENCES player (id) ON DELETE CASCADE,
    district_id        BIGINT NOT NULL REFERENCES district (id),
    building_id        BIGINT UNIQUE REFERENCES city_building (id),
    name               VARCHAR(120) NOT NULL,
    level              INTEGER NOT NULL DEFAULT 1,
    status             VARCHAR(16) NOT NULL DEFAULT 'OPEN',
    rent               NUMERIC(12,2) NOT NULL DEFAULT 0,
    warehouse_capacity INTEGER NOT NULL DEFAULT 300,
    attractiveness     NUMERIC(6,3) NOT NULL DEFAULT 1.000,
    opening_cost       NUMERIC(14,2) NOT NULL DEFAULT 0,
    opened_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    game_day_opened    INTEGER NOT NULL DEFAULT 1,
    version            BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_store_player ON store (player_id);
CREATE INDEX idx_store_district ON store (district_id);

CREATE TABLE warehouse (
    id         BIGSERIAL PRIMARY KEY,
    store_id   BIGINT NOT NULL UNIQUE REFERENCES store (id) ON DELETE CASCADE,
    capacity   INTEGER NOT NULL DEFAULT 300,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE warehouse_item (
    id             BIGSERIAL PRIMARY KEY,
    warehouse_id   BIGINT NOT NULL REFERENCES warehouse (id) ON DELETE CASCADE,
    product_id     BIGINT NOT NULL REFERENCES product (id),
    quantity       INTEGER NOT NULL DEFAULT 0,
    min_stock      INTEGER NOT NULL DEFAULT 0,
    max_stock      INTEGER NOT NULL DEFAULT 60,
    avg_cost       NUMERIC(12,4) NOT NULL DEFAULT 0,
    last_restock_at TIMESTAMPTZ,
    version        BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_warehouse_item UNIQUE (warehouse_id, product_id),
    CONSTRAINT warehouse_item_quantity_non_negative CHECK (quantity >= 0)
);
CREATE INDEX idx_warehouse_item_product ON warehouse_item (product_id);

CREATE TABLE store_product (
    id                BIGSERIAL PRIMARY KEY,
    store_id          BIGINT NOT NULL REFERENCES store (id) ON DELETE CASCADE,
    product_id        BIGINT NOT NULL REFERENCES product (id),
    selling_price     NUMERIC(12,2) NOT NULL,
    active            BOOLEAN NOT NULL DEFAULT TRUE,
    demand_multiplier NUMERIC(8,4) NOT NULL DEFAULT 1.0000,
    total_sold        INTEGER NOT NULL DEFAULT 0,
    last_sold_day     INTEGER,
    CONSTRAINT uk_store_product UNIQUE (store_id, product_id)
);
CREATE INDEX idx_store_product_store ON store_product (store_id);

CREATE TABLE automation_settings (
    id               BIGSERIAL PRIMARY KEY,
    store_id         BIGINT NOT NULL UNIQUE REFERENCES store (id) ON DELETE CASCADE,
    enabled          BOOLEAN NOT NULL DEFAULT FALSE,
    budget_limit     NUMERIC(14,2) NOT NULL DEFAULT 0,
    order_multiplier NUMERIC(6,3) NOT NULL DEFAULT 1.500,
    auto_transfer    BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE sale (
    id           BIGSERIAL PRIMARY KEY,
    store_id     BIGINT NOT NULL REFERENCES store (id) ON DELETE CASCADE,
    player_id    BIGINT NOT NULL REFERENCES player (id) ON DELETE CASCADE,
    game_day     INTEGER NOT NULL,
    occurred_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    gross_amount NUMERIC(14,2) NOT NULL,
    cost_amount  NUMERIC(14,4) NOT NULL,
    profit       NUMERIC(14,4) NOT NULL,
    items_count  INTEGER NOT NULL DEFAULT 0,
    customers    INTEGER NOT NULL DEFAULT 0,
    source       VARCHAR(16) NOT NULL DEFAULT 'AUTO'
);
CREATE INDEX idx_sale_store_day ON sale (store_id, game_day);
CREATE INDEX idx_sale_player_time ON sale (player_id, occurred_at DESC);

CREATE TABLE sale_item (
    id         BIGSERIAL PRIMARY KEY,
    sale_id    BIGINT NOT NULL REFERENCES sale (id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES product (id),
    quantity   INTEGER NOT NULL,
    unit_price NUMERIC(12,2) NOT NULL,
    unit_cost  NUMERIC(12,4) NOT NULL,
    line_total NUMERIC(14,2) NOT NULL,
    line_cost  NUMERIC(14,4) NOT NULL,
    CONSTRAINT sale_item_quantity_positive CHECK (quantity > 0)
);
CREATE INDEX idx_sale_item_sale ON sale_item (sale_id);
CREATE INDEX idx_sale_item_product ON sale_item (product_id);

CREATE TABLE supply (
    id           BIGSERIAL PRIMARY KEY,
    store_id     BIGINT NOT NULL REFERENCES store (id) ON DELETE CASCADE,
    supplier_id  BIGINT NOT NULL REFERENCES supplier (id),
    player_id    BIGINT NOT NULL REFERENCES player (id) ON DELETE CASCADE,
    status       VARCHAR(16) NOT NULL DEFAULT 'ORDERED',
    game_day     INTEGER NOT NULL,
    ordered_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    delivered_at TIMESTAMPTZ,
    goods_cost   NUMERIC(14,2) NOT NULL DEFAULT 0,
    delivery_fee NUMERIC(12,2) NOT NULL DEFAULT 0,
    total_cost   NUMERIC(14,2) NOT NULL DEFAULT 0,
    source       VARCHAR(16) NOT NULL DEFAULT 'MANUAL'
);
CREATE INDEX idx_supply_store ON supply (store_id, ordered_at DESC);

CREATE TABLE supply_item (
    id         BIGSERIAL PRIMARY KEY,
    supply_id  BIGINT NOT NULL REFERENCES supply (id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES product (id),
    quantity   INTEGER NOT NULL,
    unit_cost  NUMERIC(12,4) NOT NULL,
    line_total NUMERIC(14,2) NOT NULL,
    CONSTRAINT supply_item_quantity_positive CHECK (quantity > 0)
);
CREATE INDEX idx_supply_item_supply ON supply_item (supply_id);

CREATE TABLE financial_transaction (
    id             BIGSERIAL PRIMARY KEY,
    player_id      BIGINT NOT NULL REFERENCES player (id) ON DELETE CASCADE,
    store_id       BIGINT REFERENCES store (id) ON DELETE SET NULL,
    type           VARCHAR(32) NOT NULL,
    amount         NUMERIC(14,2) NOT NULL,
    balance_after  NUMERIC(14,2) NOT NULL,
    reference_type VARCHAR(32),
    reference_id   BIGINT,
    description    VARCHAR(255),
    game_day       INTEGER NOT NULL,
    occurred_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT financial_transaction_balance_non_negative CHECK (balance_after >= 0)
);
CREATE INDEX idx_fin_player_time ON financial_transaction (player_id, occurred_at DESC);
CREATE INDEX idx_fin_store ON financial_transaction (store_id, game_day);

CREATE TABLE demand_history (
    id           BIGSERIAL PRIMARY KEY,
    store_id     BIGINT NOT NULL REFERENCES store (id) ON DELETE CASCADE,
    product_id   BIGINT NOT NULL REFERENCES product (id),
    district_id  BIGINT NOT NULL REFERENCES district (id),
    game_day     INTEGER NOT NULL,
    units_sold   INTEGER NOT NULL DEFAULT 0,
    units_missed INTEGER NOT NULL DEFAULT 0,
    revenue      NUMERIC(14,2) NOT NULL DEFAULT 0,
    avg_price    NUMERIC(12,2) NOT NULL DEFAULT 0,
    demand_index NUMERIC(8,4) NOT NULL DEFAULT 1.0000,
    CONSTRAINT uk_demand_history UNIQUE (store_id, product_id, game_day)
);
CREATE INDEX idx_demand_history_store_day ON demand_history (store_id, game_day);

CREATE TABLE customer_activity (
    id          BIGSERIAL PRIMARY KEY,
    store_id    BIGINT NOT NULL REFERENCES store (id) ON DELETE CASCADE,
    district_id BIGINT NOT NULL REFERENCES district (id),
    game_day    INTEGER NOT NULL,
    visitors    INTEGER NOT NULL DEFAULT 0,
    buyers      INTEGER NOT NULL DEFAULT 0,
    conversion  NUMERIC(6,4) NOT NULL DEFAULT 0,
    CONSTRAINT uk_customer_activity UNIQUE (store_id, game_day)
);

CREATE TABLE store_upgrade (
    id         BIGSERIAL PRIMARY KEY,
    store_id   BIGINT NOT NULL REFERENCES store (id) ON DELETE CASCADE,
    type       VARCHAR(32) NOT NULL,
    level_from INTEGER NOT NULL,
    level_to   INTEGER NOT NULL,
    cost       NUMERIC(14,2) NOT NULL,
    game_day   INTEGER NOT NULL,
    applied_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_store_upgrade_store ON store_upgrade (store_id);

CREATE TABLE notification (
    id         BIGSERIAL PRIMARY KEY,
    player_id  BIGINT NOT NULL REFERENCES player (id) ON DELETE CASCADE,
    store_id   BIGINT REFERENCES store (id) ON DELETE CASCADE,
    severity   VARCHAR(16) NOT NULL DEFAULT 'INFO',
    type       VARCHAR(32) NOT NULL,
    message    VARCHAR(400) NOT NULL,
    game_day   INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    is_read    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_notification_player ON notification (player_id, created_at DESC);
