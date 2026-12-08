package io.github.xoage.marketplace.payment.transfer;

import io.github.xoage.marketplace.payment.common.ErrorCode;
import io.github.xoage.marketplace.payment.common.PaymentException;

public class ForbiddenAccountTypeException extends PaymentException {
    public ForbiddenAccountTypeException(String message) {
        super(ErrorCode.FORBIDDEN_ACCOUNT_TYPE, message);
    }
}
