package io.github.xoage.marketplace.payment.ledger;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Связей @ManyToOne нет намеренно
    @Column(name = "transfer_id", nullable = false)
    private UUID transferId;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 6)
    private Direction direction;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerEntry() { }

    public static LedgerEntry of(UUID transferId, UUID accountId, Direction direction,
                                 BigDecimal amount, BigDecimal balanceAfter) {
        LedgerEntry e = new LedgerEntry();
        e.transferId = transferId;
        e.accountId = accountId;
        e.direction = direction;
        e.amount = amount;
        e.balanceAfter = balanceAfter;
        e.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return e;
    }

    public Long getId() { return id; }
    public UUID getTransferId() { return transferId; }
    public UUID getAccountId() { return accountId; }
    public Direction getDirection() { return direction; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
    public Instant getCreatedAt() { return createdAt; }
}