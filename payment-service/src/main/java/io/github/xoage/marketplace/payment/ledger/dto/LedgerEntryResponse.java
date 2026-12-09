package io.github.xoage.marketplace.payment.ledger.dto;

import io.github.xoage.marketplace.payment.ledger.Direction;
import io.github.xoage.marketplace.payment.ledger.LedgerEntry;

import java.time.Instant;
import java.util.UUID;

public record LedgerEntryResponse(Long id, UUID transferId, Direction direction,
                                  String amount, String balanceAfter, Instant createdAt) {
    public static LedgerEntryResponse from(LedgerEntry e) {
        return new LedgerEntryResponse(e.getId(), e.getTransferId(), e.getDirection(),
                e.getAmount().setScale(2).toPlainString(),
                e.getBalanceAfter().setScale(2).toPlainString(),
                e.getCreatedAt());
    }
}