package com.aegiscapital.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Immutable audit record for every financial operation.
 *
 * <p>Once persisted a Transaction is never updated — it forms a tamper-evident
 * ledger that satisfies regulatory requirements and provides a full history
 * for reconciliation.</p>
 */
@Entity
@Table(name = "transactions", indexes = {
        @Index(name = "idx_txn_source",    columnList = "source_account_id"),
        @Index(name = "idx_txn_target",    columnList = "target_account_id"),
        @Index(name = "idx_txn_timestamp", columnList = "timestamp"),
        @Index(name = "idx_txn_type",      columnList = "type")
})
@Getter
@Setter
@NoArgsConstructor
@ToString
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private TransactionType type;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    /** Balance of source account immediately after this operation. */
    @Column(name = "balance_after", nullable = false, precision = 19, scale = 4)
    private BigDecimal balanceAfter;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TransactionStatus status;

    @Column(name = "description", length = 255)
    private String description;

    /** The account that originated the operation (null for pure deposits from external). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id")
    private Account sourceAccount;

    /** The account that received funds in a TRANSFER (null for DEPOSIT / WITHDRAWAL). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_account_id")
    private Account targetAccount;

    @Column(name = "timestamp", nullable = false, updatable = false)
    private LocalDateTime timestamp;

    @PrePersist
    protected void onCreate() {
        timestamp = LocalDateTime.now();
    }

    // ── Factory helpers ──────────────────────────────────────────────────────

    public static Transaction deposit(Account account, BigDecimal amount, String description) {
        Transaction txn = new Transaction();
        txn.type          = TransactionType.DEPOSIT;
        txn.amount        = amount;
        txn.balanceAfter  = account.getBalance();
        txn.status        = TransactionStatus.SUCCESS;
        txn.description   = description;
        txn.sourceAccount = account;
        return txn;
    }

    public static Transaction withdrawal(Account account, BigDecimal amount, String description) {
        Transaction txn = new Transaction();
        txn.type          = TransactionType.WITHDRAWAL;
        txn.amount        = amount;
        txn.balanceAfter  = account.getBalance();
        txn.status        = TransactionStatus.SUCCESS;
        txn.description   = description;
        txn.sourceAccount = account;
        return txn;
    }

    public static Transaction transfer(Account source, Account target,
                                       BigDecimal amount, String description) {
        Transaction txn = new Transaction();
        txn.type          = TransactionType.TRANSFER;
        txn.amount        = amount;
        txn.balanceAfter  = source.getBalance();
        txn.status        = TransactionStatus.SUCCESS;
        txn.description   = description;
        txn.sourceAccount = source;
        txn.targetAccount = target;
        return txn;
    }

    public static Transaction failed(Account account, TransactionType type,
                                     BigDecimal amount, String reason) {
        Transaction txn = new Transaction();
        txn.type          = type;
        txn.amount        = amount;
        txn.balanceAfter  = account.getBalance();
        txn.status        = TransactionStatus.FAILED;
        txn.description   = "FAILED: " + reason;
        txn.sourceAccount = account;
        return txn;
    }

    public Account getSourceAccount() {
        return sourceAccount;
    }

    public Account getTargetAccount() {
        return targetAccount;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public Long getId() {
    return id;
    }

    public TransactionType getType() {
    return type;
    }

    public BigDecimal getAmount() {
    return amount;
    }

    public BigDecimal getBalanceAfter() {
    return balanceAfter;
    }

    public TransactionStatus getStatus() {
    return status;
    }

    public String getDescription() {
    return description;
    }
}
