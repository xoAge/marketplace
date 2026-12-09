package io.github.xoage.marketplace.payment.transfer;

import io.github.xoage.marketplace.payment.idempotency.IdempotencyException;
import io.github.xoage.marketplace.payment.idempotency.IdempotencyService.Result;
import io.github.xoage.marketplace.payment.transfer.dto.TopupRequest;
import io.github.xoage.marketplace.payment.transfer.dto.TransferRequest;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class TransferController {

    private static final String KEY_HEADER = "Idempotency-Key";

    private final TransferFacade facade;

    public TransferController(TransferFacade facade) {
        this.facade = facade;
    }

    @PostMapping("/accounts/{accountId}/topups")
    public ResponseEntity<String> topup(@PathVariable UUID accountId,
                                        @RequestHeader(name = KEY_HEADER, required = false) String key,
                                        @Valid @RequestBody TopupRequest request) {
        return toResponse(facade.topup(requireKey(key), accountId, request.amount()));
    }

    @PostMapping("/transfers")
    public ResponseEntity<String> transfer(@RequestHeader(name = KEY_HEADER, required = false) String key,
                                           @Valid @RequestBody TransferRequest request) {
        return toResponse(facade.transfer(requireKey(key), request.fromAccountId(),
                request.toAccountId(), request.amount(), request.reference()));
    }

    private static String requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw IdempotencyException.required();
        }
        if (key.length() > 128) {
            throw IdempotencyException.tooLong();
        }
        return key;
    }

    /** Тело уже готовая JSON-строка: одинаково и для первого запроса, и для повтора.*/
    private static ResponseEntity<String> toResponse(Result result) {
        ResponseEntity.BodyBuilder builder = ResponseEntity
                .status(result.status())
                .contentType(MediaType.APPLICATION_JSON);
        if (result.replayed()) {
            builder.header("Idempotent-Replayed", "true");
        }
        return builder.body(result.body());
    }
}