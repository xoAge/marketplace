package io.github.xoage.marketplace.payment.idempotency;

import io.github.xoage.marketplace.payment.common.ErrorCode;
import io.github.xoage.marketplace.payment.common.PaymentException;

public class IdempotencyException extends PaymentException {

    private IdempotencyException(ErrorCode code, String message) {
        super(code, message);
    }

    public static IdempotencyException required() {
        return new IdempotencyException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED,
                "Передайте заголовок Idempotency-Key");
    }

    public static IdempotencyException tooLong() {
        return new IdempotencyException(ErrorCode.VALIDATION_FAILED,
                "Idempotency-Key длиннее 128 символов");
    }

    public static IdempotencyException reused(String key) {
        return new IdempotencyException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                "Ключ " + key + " уже использован с другим телом запроса");
    }
}
