package io.github.xoage.marketplace.payment.account;

import io.github.xoage.marketplace.payment.common.ErrorCode;
import io.github.xoage.marketplace.payment.common.PaymentException;

import java.math.BigDecimal;
import java.util.UUID;

public class InsufficientFundsException extends PaymentException {
    public InsufficientFundsException(UUID accountId, BigDecimal available, BigDecimal required) {
        super(ErrorCode.INSUFFICIENT_FUNDS,
                "На счёте " + accountId + " доступно " + available.toPlainString()
                        + ", требуется " + required.toPlainString());
    }
}