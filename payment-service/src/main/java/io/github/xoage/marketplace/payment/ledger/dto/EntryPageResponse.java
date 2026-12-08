package io.github.xoage.marketplace.payment.ledger.dto;

import java.util.List;

/** null - записей больше нет. */
public record EntryPageResponse(List<LedgerEntryResponse> items, Long nextBefore) { }