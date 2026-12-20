package io.github.xoage.marketplace.order.saga;

import io.github.xoage.marketplace.order.order.Order;
import io.github.xoage.marketplace.order.order.OrderStatus;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.UUID;

final class OrderFixtures {

    static Order order(OrderStatus status) {
        try {
            Constructor<Order> c = Order.class.getDeclaredConstructor();
            c.setAccessible(true);
            Order o = c.newInstance();
            set(o, "id", UUID.randomUUID());
            set(o, "customerId", UUID.randomUUID());
            set(o, "status", status);
            set(o, "totalAmount", new BigDecimal("100.00"));
            set(o, "currency", "RUB");
            return o;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void set(Object target, String name, Object value) throws ReflectiveOperationException {
        Field f = Order.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private OrderFixtures() {
    }
}
