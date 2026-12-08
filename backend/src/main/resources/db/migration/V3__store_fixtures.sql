-- =====================================================================
--  Обстановка магазина: полки, холодильники, касса, свет, декор.
--  Каждый предмет даёт бонус к привлекательности и/или вместимости.
-- =====================================================================

CREATE TABLE store_fixture (
    id         BIGSERIAL PRIMARY KEY,
    store_id   BIGINT NOT NULL REFERENCES store (id) ON DELETE CASCADE,
    type       VARCHAR(32) NOT NULL,
    slot_index INTEGER NOT NULL,
    cost       NUMERIC(14,2) NOT NULL DEFAULT 0,
    game_day   INTEGER NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_store_fixture_slot UNIQUE (store_id, slot_index)
);

CREATE INDEX idx_store_fixture_store ON store_fixture (store_id);

-- Флаг «игрок находится внутри магазина» нужен, чтобы при перезагрузке
-- страницы вернуть его в тот же интерьер.
ALTER TABLE player ADD COLUMN inside_store_id BIGINT REFERENCES store (id) ON DELETE SET NULL;
