CREATE TABLE stock (
    product_id  UUID        PRIMARY KEY,
    total       INTEGER     NOT NULL,
    reserved    INTEGER     NOT NULL DEFAULT 0,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_stock_total_non_negative CHECK (total >= 0),
    CONSTRAINT ck_stock_reserved_range     CHECK (reserved >= 0 AND reserved <= total)
);

CREATE TABLE reservations (
    id          UUID        PRIMARY KEY,
    order_id    UUID        NOT NULL,
    status      VARCHAR(16) NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_reservations_order_id UNIQUE (order_id),
    CONSTRAINT ck_reservations_status
        CHECK (status IN ('RESERVED', 'CONFIRMED', 'RELEASED', 'EXPIRED'))
);

-- частичный индекс для выборки просроченных резервов
CREATE INDEX idx_reservations_expiry ON reservations (expires_at) WHERE status = 'RESERVED';

CREATE TABLE reservation_items (
    reservation_id UUID    NOT NULL REFERENCES reservations (id),
    product_id     UUID    NOT NULL REFERENCES stock (product_id),
    quantity       INTEGER NOT NULL,
    PRIMARY KEY (reservation_id, product_id),
    CONSTRAINT ck_reservation_items_quantity CHECK (quantity > 0)
);
