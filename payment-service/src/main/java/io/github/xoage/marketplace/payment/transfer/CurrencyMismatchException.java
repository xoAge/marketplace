package io.github.xoage.marketplace.payment.transfer;

import io.github.xoage.marketplace.payment.common.ErrorCode;
import io.github.xoage.marketplace.payment.common.PaymentException;

public class CurrencyMismatchException extends PaymentException {
    public CurrencyMismatchException(String from, String to) {
        super(ErrorCode.CURRENCY_MISMATCH, "Валюты счетов не совпадают: " + from + " и " + to);
    }
}
