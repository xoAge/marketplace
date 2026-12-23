package io.github.xoage.marketplace.payment.outbox;

import io.github.xoage.marketplace.order.outbox.OutboxMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxRepository extends JpaRepository<OutboxMessage, UUID> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO outbox (id, aggregate_id, topic, message_key, type, payload, created_at)
            VALUES (:id, :aggregateId, :topic, :key, :type, :payload, :now)
            """)
    int insert(@Param("id") UUID id,
               @Param("aggregateId") UUID aggregateId,
               @Param("topic") String topic,
               @Param("key") String key,
               @Param("type") String type,
               @Param("payload") String payload,
               @Param("now") Instant now);

    /** Блокирует пачку неотправленных строк.*/
    @Query(nativeQuery = true, value = """
            SELECT * FROM outbox
            WHERE published_at IS NULL
            ORDER BY created_at, id
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """)
    List<OutboxMessage> lockBatch(@Param("limit") int limit);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE outbox SET published_at = :now
            WHERE id = :id AND published_at IS NULL
            """)
    int markPublished(@Param("id") UUID id, @Param("now") Instant now);
}
