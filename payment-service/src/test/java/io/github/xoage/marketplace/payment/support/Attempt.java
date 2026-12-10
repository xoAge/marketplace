package io.github.xoage.marketplace.payment.support;

import io.github.xoage.marketplace.payment.common.ErrorCode;
import io.github.xoage.marketplace.payment.common.PaymentException;

/** Результат одной параллельной попытки: либо значение, либо исключение. */
public record Attempt<T>(T value, Throwable error) {

    public boolean ok() {
        return error == null;
    }

    /** Код нашей доменной ошибки. Для любых других исключений null тест это заметит. */
    public ErrorCode code() {
        return error instanceof PaymentException pe ? pe.getCode() : null;
    }
}

