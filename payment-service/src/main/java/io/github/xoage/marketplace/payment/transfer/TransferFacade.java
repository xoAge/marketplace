package io.github.xoage.marketplace.payment.transfer;

import io.github.xoage.marketplace.payment.idempotency.IdempotencyService;
import io.github.xoage.marketplace.payment.idempotency.IdempotencyService.Result;
import io.github.xoage.marketplace.payment.idempotency.RequestHasher;
import io.github.xoage.marketplace.payment.transfer.dto.TransferResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/** Граница транзакции для идемпотентных операций: ключ и перевод фиксируются вместе */
@Service
public class TransferFacade {

    private static final String SCOPE_TOPUP = "POST /topups";
    private static final String SCOPE_TRANSFER = "POST /transfers";

    private final IdempotencyService idempotency;
    private final TransferService transfers;

    public TransferFacade(IdempotencyService idempotency, TransferService transfers) {
        this.idempotency = idempotency;
        this.transfers = transfers;
    }

    @Transactional
    public Result topup(String key, UUID accountId, BigDecimal amount) {
        return idempotency.execute(SCOPE_TOPUP, key, RequestHasher.topup(accountId, amount), 201,
                () -> TransferResponse.from(transfers.topup(accountId, amount)));
    }

    @Transactional
    public Result transfer(String key, UUID from, UUID to, BigDecimal amount, String reference) {
        return idempotency.execute(SCOPE_TRANSFER, key, RequestHasher.transfer(from, to, amount, reference), 201,
                () -> TransferResponse.from(transfers.transfer(from, to, amount, reference)));
    }
}
