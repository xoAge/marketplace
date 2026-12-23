CREATE TABLE outbox (
    id           UUID PRIMARY KEY,
    aggregate_id UUID         NOT NULL,
    topic        VARCHAR(100) NOT NULL,
    message_key  VARCHAR(100) NOT NULL,
    type         VARCHAR(100) NOT NULL,
    payload      TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    published_at TIMESTAMPTZ
);

CREATE INDEX idx_outbox_unpublished ON outbox (created_at)
    WHERE published_at IS NULL;

CREATE TABLE order_payments (
    id                  UUID PRIMARY KEY,
    order_id            UUID           NOT NULL UNIQUE,
    customer_account_id UUID           NOT NULL,
    amount              NUMERIC(19, 2) NOT NULL,
    currency            VARCHAR(3)     NOT NULL,
    status              VARCHAR(16)    NOT NULL,
    failure_code        VARCHAR(64),
    created_at          TIMESTAMPTZ    NOT NULL,
    updated_at          TIMESTAMPTZ    NOT NULL,
    CONSTRAINT chk_order_payments_status CHECK (status IN ('CHARGED', 'FAILED', 'REFUNDED')),
    CONSTRAINT chk_order_payments_amount CHECK (amount >= 0)
);
