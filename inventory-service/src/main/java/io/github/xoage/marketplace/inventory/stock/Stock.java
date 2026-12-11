package io.github.xoage.marketplace.inventory.stock;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "stock")
public class Stock {

    @Id
    @Column(name = "product_id")
    private UUID productId;

    @Column(name = "total")
    private int total;

    @Column(name = "reserved")
    private int reserved;

    @Column(name = "updated_at")
    private Instant updatedAt;

    protected Stock() {
    }

    public UUID getProductId() { return productId; }
    public int getTotal() { return total; }
    public int getReserved() { return reserved; }
    public Instant getUpdatedAt() { return updatedAt; }

    public int available() {
        return total - reserved;
    }
}
