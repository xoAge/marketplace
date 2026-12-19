package io.github.xoage.marketplace.order.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO orders (id, customer_id, status, total_amount, currency, created_at, updated_at)
            VALUES (:id, :customerId, 'NEW', :totalAmount, :currency, :now, :now)
            """)
    int insertNew(@Param("id") UUID id,
                  @Param("customerId") UUID customerId,
                  @Param("totalAmount") BigDecimal totalAmount,
                  @Param("currency") String currency,
                  @Param("now") Instant now);

    /** Guard-переход. 0 строк значит, что заказ уже не в статусе from */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE orders SET status = :to, updated_at = :now
            WHERE id = :id AND status = :from
            """)
    int transition(@Param("id") UUID id,
                   @Param("from") String from,
                   @Param("to") String to,
                   @Param("now") Instant now);
}
