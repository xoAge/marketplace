CREATE TABLE idempotency_keys (
    scope           VARCHAR(128) NOT NULL,   -- чей ключ и к какой операции, напр. 'POST /transfers'
    idem_key        VARCHAR(128) NOT NULL,   -- значение заголовка Idempotency-Key
    request_hash    VARCHAR(64)  NOT NULL,   -- SHA-256 тела запроса
    status          VARCHAR(16)  NOT NULL,   -- IN_PROGRESS | COMPLETED
    response_status INT,                     -- HTTP-статус сохранённого ответа
    response_body   TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    completed_at    TIMESTAMPTZ,

    PRIMARY KEY (scope, idem_key),
    CONSTRAINT ck_idem_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED'))
);

CREATE INDEX ix_idem_created_at ON idempotency_keys (created_at); -- для очистки по TTL
