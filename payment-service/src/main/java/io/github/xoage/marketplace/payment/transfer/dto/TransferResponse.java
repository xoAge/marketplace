package io.github.xoage.marketplace.payment.transfer.dto;

import io.github.xoage.marketplace.payment.transfer.Transfer;
import io.github.xoage.marketplace.payment.transfer.TransferType;

import java.time.Instant;
import java.util.UUID;

public record TransferResponse(UUID transferId, TransferType type, UUID fromAccountId, UUID toAccountId,
                               String amount, String currency, String reference, Instant createdAt) {
    public static TransferResponse from(Transfer t) {
        return new TransferResponse(t.getId(), t.getType(), t.getFromAccountId(), t.getToAccountId(),
                t.getAmount().setScale(2).toPlainString(), t.getCurrency(), t.getReference(), t.getCreatedAt());
    }
}
