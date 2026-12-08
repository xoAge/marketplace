package io.github.xoage.marketplace.payment.account.dto;

import io.github.xoage.marketplace.payment.account.Account;

import java.time.Instant;
import java.util.UUID;

public record AccountResponse(
        UUID id,
        String ownerId,
        String currency,
        String balance,      // строка, чтобы не терять точность у клиентов
        Instant createdAt
) {
    public static AccountResponse from(Account a) {
        return new AccountResponse(
                a.getId(),
                a.getOwnerId(),
                a.getCurrency(),
                a.getBalance().setScale(2).toPlainString(),
                a.getCreatedAt());
    }
}