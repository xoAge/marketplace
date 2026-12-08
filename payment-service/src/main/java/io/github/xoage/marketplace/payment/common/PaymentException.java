package io.github.xoage.marketplace.payment.common;

/** Базовое доменное исключение. Для всех ошибок. */
public abstract class PaymentException extends RuntimeException {

    private final ErrorCode code;

    protected PaymentException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() { return code; }
}
