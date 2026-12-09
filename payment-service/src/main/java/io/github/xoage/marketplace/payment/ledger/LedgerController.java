package io.github.xoage.marketplace.payment.ledger;

import io.github.xoage.marketplace.payment.ledger.dto.EntryPageResponse;
import io.github.xoage.marketplace.payment.ledger.dto.LedgerEntryResponse;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounts/{accountId}/entries")
public class LedgerController {

    private final LedgerService service;

    public LedgerController(LedgerService service) {
        this.service = service;
    }

    @GetMapping
    public EntryPageResponse history(@PathVariable UUID accountId,
                                     @RequestParam(required = false) Integer limit,
                                     @RequestParam(required = false) Long before) {
        LedgerService.Page page = service.history(accountId, limit, before);
        return new EntryPageResponse(
                page.items().stream().map(LedgerEntryResponse::from).toList(),
                page.nextBefore());
    }
}