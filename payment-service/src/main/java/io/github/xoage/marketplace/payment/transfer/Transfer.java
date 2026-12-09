package io.github.xoage.marketplace.payment.transfer;

import jakarta.persistence.*;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "transfers")
public class Transfer implements Persistable<UUID> {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TransferType type;

    @Column(name = "from_account_id", nullable = false)
    private UUID fromAccountId;

    @Column(name = "to_account_id", nullable = false)
    private UUID toAccountId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 128)
    private String reference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Transient
    private boolean isNew = true;

    protected Transfer() { }

    public static Transfer create(TransferType type, UUID from, UUID to,
                                  BigDecimal amount, String currency, String reference) {
        Transfer t = new Transfer();
        t.id = UUID.randomUUID();
        t.type = type;
        t.fromAccountId = from;
        t.toAccountId = to;
        t.amount = amount;
        t.currency = currency;
        t.reference = reference;
        t.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return t;
    }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return isNew; }

    @PostLoad @PostPersist
    void markNotNew() { this.isNew = false; }

    public TransferType getType() { return type; }
    public UUID getFromAccountId() { return fromAccountId; }
    public UUID getToAccountId() { return toAccountId; }
    public BigDecimal getAmount() { return amount; }
    public String getCurrency() { return currency; }
    public String getReference() { return reference; }
    public Instant getCreatedAt() { return createdAt; }
}