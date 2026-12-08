CREATE TABLE transfers (
    id              UUID          PRIMARY KEY,
    type            VARCHAR(16)   NOT NULL,        -- TOPUP | TRANSFER
    from_account_id UUID          NOT NULL REFERENCES accounts (id),
    to_account_id   UUID          NOT NULL REFERENCES accounts (id),
    amount          NUMERIC(19,2) NOT NULL,
    currency        VARCHAR(3)    NOT NULL,
    reference       VARCHAR(128),                  -- напр. orderId
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT ck_transfers_type     CHECK (type IN ('TOPUP', 'TRANSFER')),
    CONSTRAINT ck_transfers_amount   CHECK (amount > 0),
    CONSTRAINT ck_transfers_distinct CHECK (from_account_id <> to_account_id)
);

CREATE TABLE ledger_entries (
    id            BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transfer_id   UUID          NOT NULL REFERENCES transfers (id),
    account_id    UUID          NOT NULL REFERENCES accounts (id),
    direction     VARCHAR(6)    NOT NULL,          -- DEBIT | CREDIT
    amount        NUMERIC(19,2) NOT NULL,
    balance_after NUMERIC(19,2) NOT NULL,          -- баланс счёта сразу после проводки
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT ck_entries_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_entries_amount    CHECK (amount > 0),
    -- в одном переводе ровно одна дебетовая и одна кредитовая проводка
    CONSTRAINT uq_entries_transfer_direction UNIQUE (transfer_id, direction)
);

-- история счёта: WHERE account_id = ? ORDER BY id DESC
CREATE INDEX ix_entries_account_id ON ledger_entries (account_id, id DESC);

-- журнал неизменяем: UPDATE и DELETE запрещены
CREATE FUNCTION forbid_ledger_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_append_only
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION forbid_ledger_mutation();