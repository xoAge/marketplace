CREATE TABLE accounts (
    id          UUID          PRIMARY KEY,
    owner_id    VARCHAR(64)   NOT NULL,          -- позже: sub из Keycloak
    type        VARCHAR(16)   NOT NULL,          -- WALLET | SYSTEM
    currency    VARCHAR(3)    NOT NULL,
    balance     NUMERIC(19,2) NOT NULL DEFAULT 0, -- денормализованный кэш
    version     BIGINT        NOT NULL DEFAULT 0, -- для @Version
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT ck_accounts_type     CHECK (type IN ('WALLET', 'SYSTEM')),
    CONSTRAINT ck_accounts_currency CHECK (currency ~ '^[A-Z]{3}$'),
    -- у кошелька баланс не может быть отрицательным, у системного счёта может
    CONSTRAINT ck_accounts_balance  CHECK (type = 'SYSTEM' OR balance >= 0)
);

CREATE INDEX ix_accounts_owner ON accounts (owner_id);