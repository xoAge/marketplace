package io.github.xoage.marketplace.payment.transfer;

import io.github.xoage.marketplace.payment.transfer.dto.*;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class TransferController {

    private final TransferService service;

    public TransferController(TransferService service) {
        this.service = service;
    }

    @PostMapping("/accounts/{accountId}/topups")
    public ResponseEntity<TransferResponse> topup(@PathVariable UUID accountId,
                                                  @Valid @RequestBody TopupRequest request) {
        Transfer t = service.topup(accountId, request.amount());
        return ResponseEntity.status(201).body(TransferResponse.from(t));
    }

    @PostMapping("/transfers")
    public ResponseEntity<TransferResponse> transfer(@Valid @RequestBody TransferRequest request) {
        Transfer t = service.transfer(request.fromAccountId(), request.toAccountId(),
                request.amount(), request.reference());
        return ResponseEntity.status(201).body(TransferResponse.from(t));
    }
}