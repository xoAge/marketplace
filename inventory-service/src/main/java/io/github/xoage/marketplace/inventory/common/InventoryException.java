package io.github.xoage.marketplace.inventory.common;

public class InventoryException extends RuntimeException {

    private final ErrorCode code;

    public InventoryException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}