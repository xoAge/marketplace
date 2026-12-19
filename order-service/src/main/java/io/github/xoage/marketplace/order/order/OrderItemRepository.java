package io.github.xoage.marketplace.order.order;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderItemRepository extends JpaRepository<OrderItem, OrderItemId> {

    List<OrderItem> findByIdOrderId(UUID orderId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO order_items (order_id, product_id, quantity, unit_price)
            VALUES (:orderId, :productId, :quantity, :unitPrice)
            """)
    int insert(@Param("orderId") UUID orderId,
               @Param("productId") UUID productId,
               @Param("quantity") int quantity,
               @Param("unitPrice") BigDecimal unitPrice);
}
