package io.github.xoage.marketplace.inventory.messaging;

public final class MessageType {

    // order -> inventory
    public static final String RESERVE_STOCK = "RESERVE_STOCK";
    public static final String CONFIRM_STOCK = "CONFIRM_STOCK";
    public static final String RELEASE_STOCK = "RELEASE_STOCK";
    // inventory -> order
    public static final String STOCK_RESERVED = "STOCK_RESERVED";
    public static final String STOCK_REJECTED = "STOCK_REJECTED";
    public static final String STOCK_CONFIRMED = "STOCK_CONFIRMED";
    public static final String STOCK_CONFIRM_FAILED = "STOCK_CONFIRM_FAILED";
    public static final String STOCK_RELEASED = "STOCK_RELEASED";
    public static final String STOCK_EXPIRED = "STOCK_EXPIRED";
    // order -> payment
    public static final String CHARGE_PAYMENT = "CHARGE_PAYMENT";
    public static final String REFUND_PAYMENT = "REFUND_PAYMENT";
    // payment -> order
    public static final String PAYMENT_CHARGED = "PAYMENT_CHARGED";
    public static final String PAYMENT_FAILED = "PAYMENT_FAILED";
    public static final String PAYMENT_REFUNDED = "PAYMENT_REFUNDED";

    private MessageType() {
    }
}