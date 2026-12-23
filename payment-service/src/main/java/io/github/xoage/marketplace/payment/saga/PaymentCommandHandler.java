package io.github.xoage.marketplace.payment.saga;

import io.github.xoage.marketplace.payment.account.AccountNotFoundException;
import io.github.xoage.marketplace.payment.account.InsufficientFundsException;
import io.github.xoage.marketplace.payment.messaging.MessageType;
import io.github.xoage.marketplace.payment.messaging.Messages;
import io.github.xoage.marketplace.payment.messaging.Topics;
import io.github.xoage.marketplace.payment.outbox.OutboxWriter;
import io.github.xoage.marketplace.payment.transfer.CurrencyMismatchException;
import io.github.xoage.marketplace.payment.transfer.ForbiddenAccountTypeException;
import io.github.xoage.marketplace.payment.transfer.SameAccountException;
import io.github.xoage.marketplace.payment.transfer.TransferService;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Без @Transactional: границами транзакций управляет TransactionTemplate. */
@Component
public class PaymentCommandHandler {

    private record Reply(String type, Object payload) {
    }

    private final TransferService transfers;
    private final OrderPaymentRepository payments;
    private final OutboxWriter outbox;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final UUID merchantAccountId;

    public PaymentCommandHandler(TransferService transfers,
                                 OrderPaymentRepository payments,
                                 OutboxWriter outbox,
                                 TransactionTemplate tx,
                                 Clock clock,
                                 @Value("${payment.saga.merchant-account-id}") UUID merchantAccountId) {
        this.transfers = transfers;
        this.payments = payments;
        this.outbox = outbox;
        this.tx = tx;
        this.clock = clock;
        this.merchantAccountId = merchantAccountId;
    }

    public void charge(Messages.ChargePayment cmd) {
        try {
            tx.executeWithoutResult(s -> write(cmd.orderId(), doCharge(cmd)));
        } catch (RuntimeException e) {
            String code = businessCode(e);
            if (code == null) {
                throw e; // не бизнес-отказ: пусть уйдёт в обработчик ошибок Kafka
            }
            tx.executeWithoutResult(s -> write(cmd.orderId(), recordFailure(cmd, code)));
        }
    }

    public void refund(Messages.RefundPayment cmd) {
        tx.executeWithoutResult(s -> write(cmd.orderId(), doRefund(cmd.orderId())));
    }

    private Reply doCharge(Messages.ChargePayment cmd) {
        UUID orderId = cmd.orderId();
        BigDecimal amount = cmd.amount().setScale(2);
        UUID paymentId = UUID.randomUUID();

        if (payments.insertIfAbsent(paymentId, orderId, cmd.customerId(), amount, cmd.currency(),
                PaymentStatus.CHARGED.name(), null, clock.instant()) == 0) {
            return replay(orderId);
        }
        transfers.transfer(cmd.customerId(), merchantAccountId, amount, "order:" + orderId);
        return new Reply(MessageType.PAYMENT_CHARGED, new Messages.PaymentCharged(orderId, paymentId));
    }

    /** Повтор команды: отвечаем так же, как в первый раз, деньги второй раз не трогаем. */
    private Reply replay(UUID orderId) {
        OrderPayment existing = payments.findByOrderId(orderId).orElseThrow(() ->
                new IllegalStateException("Платёж заказа %s не найден после конфликта".formatted(orderId)));
        return switch (existing.getStatus()) {
            case CHARGED -> new Reply(MessageType.PAYMENT_CHARGED,
                    new Messages.PaymentCharged(orderId, existing.getId()));
            case FAILED -> new Reply(MessageType.PAYMENT_FAILED,
                    new Messages.PaymentFailed(orderId, existing.getFailureCode()));
            case REFUNDED -> new Reply(MessageType.PAYMENT_FAILED,
                    new Messages.PaymentFailed(orderId, "PAYMENT_ALREADY_REFUNDED"));
        };
    }

    private Reply recordFailure(Messages.ChargePayment cmd, String code) {
        payments.insertIfAbsent(UUID.randomUUID(), cmd.orderId(), cmd.customerId(),
                cmd.amount().setScale(2), cmd.currency(), PaymentStatus.FAILED.name(), code, clock.instant());
        return replay(cmd.orderId());
    }

    private Reply doRefund(UUID orderId) {
        if (payments.markRefunded(orderId, clock.instant()) == 1) {
            OrderPayment p = payments.findByOrderId(orderId).orElseThrow();
            transfers.transfer(merchantAccountId, p.getCustomerAccountId(), p.getAmount(), "refund:" + orderId);
        }
        // Нет платежа, он FAILED или уже REFUNDED: цель «денег у продавца нет» достигнута.
        return new Reply(MessageType.PAYMENT_REFUNDED, new Messages.PaymentRefunded(orderId));
    }

    private static String businessCode(RuntimeException e) {
        if (e instanceof InsufficientFundsException) return "INSUFFICIENT_FUNDS";
        if (e instanceof AccountNotFoundException) return "ACCOUNT_NOT_FOUND";
        if (e instanceof CurrencyMismatchException) return "CURRENCY_MISMATCH";
        if (e instanceof ForbiddenAccountTypeException) return "FORBIDDEN_ACCOUNT_TYPE";
        if (e instanceof SameAccountException) return "SAME_ACCOUNT";
        return null;
    }

    private void write(UUID orderId, Reply reply) {
        outbox.write(Topics.PAYMENT_EVENTS, reply.type(), orderId, reply.payload());
    }
}

