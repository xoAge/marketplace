package io.github.xoage.marketplace.inventory.stock;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockRepository extends JpaRepository<Stock, UUID> {

    /** Атомарно: резервируем, только если хватает. 0 строк = нет товара или мало остатка*/
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE stock
               SET reserved = reserved + :qty, updated_at = now()
             WHERE product_id = :id AND total - reserved >= :qty
            """)
    int tryReserve(@Param("id") UUID id, @Param("qty") int qty);

    /** Upsert с условием: total нельзя опустить ниже reserved.*/
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            INSERT INTO stock (product_id, total, reserved, updated_at)
            VALUES (:id, :total, 0, now())
            ON CONFLICT (product_id) DO UPDATE
               SET total = EXCLUDED.total, updated_at = now()
             WHERE stock.reserved <= EXCLUDED.total
            """)
    int upsertTotal(@Param("id") UUID id, @Param("total") int total);

    /** 0 строк = нарушен инвариант (reserved < qty) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE stock
               SET reserved = reserved - :qty, updated_at = now()
             WHERE product_id = :id AND reserved >= :qty
            """)
    int tryRelease(@Param("id") UUID id, @Param("qty") int qty);

    /** Списать товар по подтверждённому резерву, уходит и из total, и из reserved. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            UPDATE stock
               SET total = total - :qty, reserved = reserved - :qty, updated_at = now()
             WHERE product_id = :id AND reserved >= :qty
            """)
    int tryCommit(@Param("id") UUID id, @Param("qty") int qty);

}