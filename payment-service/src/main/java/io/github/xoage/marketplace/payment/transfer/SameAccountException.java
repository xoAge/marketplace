package io.github.xoage.marketplace.payment.transfer;

import io.github.xoage.marketplace.payment.common.ErrorCode;
import io.github.xoage.marketplace.payment.common.PaymentException;

public class SameAccountException extends PaymentException {
    public SameAccountException() {
        super(ErrorCode.SAME_ACCOUNT, "Счёт отправителя и получателя совпадают");
    }
}
