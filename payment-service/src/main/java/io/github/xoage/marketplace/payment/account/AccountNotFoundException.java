package io.github.xoage.marketplace.payment.account;

import io.github.xoage.marketplace.payment.common.ErrorCode;
import io.github.xoage.marketplace.payment.common.PaymentException;

import java.util.UUID;

public class AccountNotFoundException extends PaymentException {
    public AccountNotFoundException(UUID id) {
        super(ErrorCode.ACCOUNT_NOT_FOUND, "Счёт " + id + " не найден");
    }
}