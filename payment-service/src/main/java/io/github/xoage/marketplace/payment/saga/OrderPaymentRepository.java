package io.github.xoage.marketplace.payment.saga;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderPaymentRepository extends JpaRepository<OrderPayment, UUID> {

    Optional<OrderPayment> findByOrderId(UUID orderId);

    /** 0 строк = платёж по этому заказу уже есть. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO order_payments
                (id, order_id, customer_account_id, amount, currency, status, failure_code, created_at, updated_at)
            VALUES (:id, :orderId, :customerAccountId, :amount, :currency, :status, :failureCode, :now, :now)
            ON CONFLICT (order_id) DO NOTHING
            """)
    int insertIfAbsent(@Param("id") UUID id,
                       @Param("orderId") UUID orderId,
                       @Param("customerAccountId") UUID customerAccountId,
                       @Param("amount") BigDecimal amount,
                       @Param("currency") String currency,
                       @Param("status") String status,
                       @Param("failureCode") String failureCode,
                       @Param("now") Instant now);

    /** Guard: вернуть можно только списанный платёж. 0 строк = делать нечего или уже сделано. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE order_payments
            SET status = 'REFUNDED', updated_at = :now
            WHERE order_id = :orderId AND status = 'CHARGED'
            """)
    int markRefunded(@Param("orderId") UUID orderId, @Param("now") Instant now);
}
