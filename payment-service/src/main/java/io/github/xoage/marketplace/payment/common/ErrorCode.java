package io.github.xoage.marketplace.payment.common;

public enum ErrorCode {
    VALIDATION_FAILED(400, "Ошибка валидации"),
    IDEMPOTENCY_KEY_REQUIRED(400, "Не передан заголовок Idempotency-Key"),
    SAME_ACCOUNT(400, "Перевод на тот же счёт невозможен"),
    ACCOUNT_NOT_FOUND(404, "Счёт не найден"),
    INSUFFICIENT_FUNDS(422, "Недостаточно средств"),
    CURRENCY_MISMATCH(422, "Валюты счетов не совпадают"),
    IDEMPOTENCY_KEY_REUSED(422, "Ключ идемпотентности уже использован с другим запросом"),
    FORBIDDEN_ACCOUNT_TYPE(422, "Операция недопустима для этого типа счёта"),
    INTERNAL_ERROR(500, "Внутренняя ошибка сервера");

    private final int status;
    private final String title;

    ErrorCode(int status, String title) {
        this.status = status;
        this.title = title;
    }

    public int status() { return status; }
    public String title() { return title; }

    /** INSUFFICIENT_FUNDS -> urn:problem:insufficient-funds */
    public String typeUri() {
        return "urn:problem:" + name().toLowerCase().replace('_', '-');
    }
}
