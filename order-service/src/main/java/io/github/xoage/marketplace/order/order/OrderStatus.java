package io.github.xoage.marketplace.order.order;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum OrderStatus {
    NEW, STOCK_RESERVED, PAID, CONFIRMED, CANCELLING, CANCELLED, REJECTED;

    private static final Map<OrderStatus, Set<OrderStatus>> TRANSITIONS = Map.of(
            NEW,            EnumSet.of(STOCK_RESERVED, REJECTED),
            STOCK_RESERVED, EnumSet.of(PAID, CANCELLING, CANCELLED),
            PAID,           EnumSet.of(CONFIRMED, CANCELLING),
            CANCELLING,     EnumSet.of(CANCELLED),
            CONFIRMED,      EnumSet.noneOf(OrderStatus.class),
            CANCELLED,      EnumSet.noneOf(OrderStatus.class),
            REJECTED,       EnumSet.noneOf(OrderStatus.class)
    );

    public boolean canTransitionTo(OrderStatus next) {
        return TRANSITIONS.get(this).contains(next);
    }

    public boolean isTerminal() {
        return TRANSITIONS.get(this).isEmpty();
    }
}
