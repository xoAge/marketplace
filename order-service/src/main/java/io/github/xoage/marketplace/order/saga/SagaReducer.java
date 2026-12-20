package io.github.xoage.marketplace.order.saga;

import static io.github.xoage.marketplace.order.order.OrderStatus.*;

import io.github.xoage.marketplace.order.messaging.MessageType;
import io.github.xoage.marketplace.order.messaging.Messages;
import io.github.xoage.marketplace.order.messaging.Topics;
import io.github.xoage.marketplace.order.order.Order;
import io.github.xoage.marketplace.order.order.OrderStatus;
import java.util.List;

public class SagaReducer {

    public record Command(String topic, String type, Object payload) {
    }

    /** next == null: состояние не меняется. */
    public record Decision(OrderStatus next, List<Command> commands) {

        static final Decision IGNORE = new Decision(null, List.of());

        static Decision to(OrderStatus next, Command... commands) {
            return new Decision(next, List.of(commands));
        }

        public boolean isIgnored() {
            return next == null && commands.isEmpty();
        }
    }

    public Decision decide(Order order, String messageType) {
        OrderStatus s = order.getStatus();
        return switch (messageType) {
            case MessageType.STOCK_RESERVED -> s == NEW
                    ? Decision.to(STOCK_RESERVED, charge(order))
                    : Decision.IGNORE;
            case MessageType.STOCK_REJECTED -> s == NEW
                    ? Decision.to(REJECTED)
                    : Decision.IGNORE;
            case MessageType.PAYMENT_CHARGED -> switch (s) {
                case STOCK_RESERVED -> Decision.to(PAID, confirm(order));
                case CANCELLING, CANCELLED -> new Decision(null, List.of(refund(order)));
                default -> Decision.IGNORE;
            };
            case MessageType.PAYMENT_FAILED -> s == STOCK_RESERVED
                    ? Decision.to(CANCELLING, release(order))
                    : Decision.IGNORE;
            case MessageType.STOCK_CONFIRMED -> s == PAID
                    ? Decision.to(CONFIRMED)
                    : Decision.IGNORE;
            case MessageType.STOCK_CONFIRM_FAILED -> s == PAID
                    ? Decision.to(CANCELLING, refund(order))
                    : Decision.IGNORE;
            case MessageType.STOCK_RELEASED, MessageType.PAYMENT_REFUNDED -> s == CANCELLING
                    ? Decision.to(CANCELLED)
                    : Decision.IGNORE;
            case MessageType.STOCK_EXPIRED -> s == STOCK_RESERVED
                    ? Decision.to(CANCELLED)
                    : Decision.IGNORE;
            default -> Decision.IGNORE;
        };
    }

    private Command charge(Order o) {
        return new Command(Topics.PAYMENT_COMMANDS, MessageType.CHARGE_PAYMENT,
                new Messages.ChargePayment(o.getId(), o.getCustomerId(), o.getTotalAmount(), o.getCurrency()));
    }

    private Command confirm(Order o) {
        return new Command(Topics.INVENTORY_COMMANDS, MessageType.CONFIRM_STOCK,
                new Messages.ConfirmStock(o.getId()));
    }

    private Command release(Order o) {
        return new Command(Topics.INVENTORY_COMMANDS, MessageType.RELEASE_STOCK,
                new Messages.ReleaseStock(o.getId()));
    }

    private Command refund(Order o) {
        return new Command(Topics.PAYMENT_COMMANDS, MessageType.REFUND_PAYMENT,
                new Messages.RefundPayment(o.getId()));
    }
}
