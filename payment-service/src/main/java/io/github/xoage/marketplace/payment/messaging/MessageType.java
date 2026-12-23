package io.github.xoage.marketplace.payment.messaging;

public final class MessageType {

    public static final String CHARGE_PAYMENT = "CHARGE_PAYMENT";
    public static final String REFUND_PAYMENT = "REFUND_PAYMENT";
    public static final String PAYMENT_CHARGED = "PAYMENT_CHARGED";
    public static final String PAYMENT_FAILED = "PAYMENT_FAILED";
    public static final String PAYMENT_REFUNDED = "PAYMENT_REFUNDED";

    private MessageType() {
    }
}
