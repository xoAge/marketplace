package io.github.xoage.marketplace.inventory.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Ошибка валидации"),
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "Товар не найден"),
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Резерв не найден"),
    // 422, как INSUFFICIENT_FUNDS в payment: запрос корректен, но данных не хватает
    INSUFFICIENT_STOCK(HttpStatus.valueOf(422), "Недостаточно товара"),
    // 409: конфликт с текущим состоянием ресурса
    STOCK_BELOW_RESERVED(HttpStatus.CONFLICT, "Остаток ниже зарезервированного"),
    ORDER_ALREADY_RESERVED(HttpStatus.CONFLICT, "Заказ уже зарезервирован с другим составом"),
    INVALID_RESERVATION_STATE(HttpStatus.CONFLICT, "Недопустимое состояние резерва"),
    RESERVATION_EXPIRED(HttpStatus.CONFLICT, "Срок резерва истёк"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Внутренняя ошибка сервера");

    private final HttpStatus status;
    private final String title;

    ErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }
}
