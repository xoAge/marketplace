package io.github.xoage.marketplace.inventory.reservation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, UUID> {

    Optional<Reservation> findByOrderId(UUID orderId);

    /** 0 строк = заказ уже есть. Если конкурент ещё не закоммитился, ждём его на уникальном индексе. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO reservations (id, order_id, status, expires_at, created_at, updated_at)
            VALUES (:id, :orderId, 'RESERVED', :expiresAt, :now, :now)
            ON CONFLICT (order_id) DO NOTHING
            """)
    int insertIfAbsent(@Param("id") UUID id, @Param("orderId") UUID orderId,
                       @Param("expiresAt") Instant expiresAt, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO reservation_items (reservation_id, product_id, quantity)
            VALUES (:reservationId, :productId, :quantity)
            """)
    int insertItem(@Param("reservationId") UUID reservationId,
                   @Param("productId") UUID productId, @Param("quantity") int quantity);

    /** Guard: переход возможен только из RESERVED и только пока TTL не истёк. 0 строк = переход невозможен. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE reservations
               SET status = 'CONFIRMED', updated_at = :now
             WHERE id = :id AND status = 'RESERVED' AND expires_at > :now
            """)
    int markConfirmed(@Param("id") UUID id, @Param("now") Instant now);

    /** Освободить можно и просроченный, но ещё не снятый резерв, поэтому времени в условии нет.*/
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE reservations
               SET status = 'RELEASED', updated_at = :now
             WHERE id = :id AND status = 'RESERVED'
            """)
    int markReleased(@Param("id") UUID id, @Param("now") Instant now);

    /** Кандидаты на снятие. EXPIRED*/
    @Query(nativeQuery = true, value = """
            SELECT id FROM reservations
             WHERE status = 'RESERVED' AND expires_at <= :now
             ORDER BY expires_at
             LIMIT :limit
            """)
    List<UUID> findExpiredIds(@Param("now") Instant now, @Param("limit") int limit);

    /** Пусто = строку держит другая транзакция или она уже не просрочена и не RESERVED.*/
    @Query(nativeQuery = true, value = """
            SELECT id FROM reservations
             WHERE id = :id AND status = 'RESERVED' AND expires_at <= :now
             FOR UPDATE SKIP LOCKED
            """)
    List<UUID> lockExpired(@Param("id") UUID id, @Param("now") Instant now);

    /** markConfirmed: просроченный RESERVED уходит в EXPIRED. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE reservations
               SET status = 'EXPIRED', updated_at = :now
             WHERE id = :id AND status = 'RESERVED' AND expires_at <= :now
            """)
    int markExpired(@Param("id") UUID id, @Param("now") Instant now);


}
