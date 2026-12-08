package io.github.xoage.marketplace.payment.account;

import java.util.UUID;

public final class SystemAccounts {
    /** Системный счёт, создан миграцией V4. */
    public static final UUID EXTERNAL_WORLD_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private SystemAccounts() { }
}