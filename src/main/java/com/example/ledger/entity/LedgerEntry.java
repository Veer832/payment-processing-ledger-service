package com.example.ledger.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ledger_entries")
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String paymentReference;

    @Column(nullable = false)
    private String accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EntryType entryType;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private Instant recordedAt = Instant.now();

    public LedgerEntry() {}

    public LedgerEntry(String paymentReference, String accountId, EntryType entryType, BigDecimal amount) {
        this.paymentReference = paymentReference;
        this.accountId = accountId;
        this.entryType = entryType;
        this.amount = amount;
    }

    public Long getId() { return id; }
    public String getPaymentReference() { return paymentReference; }
    public String getAccountId() { return accountId; }
    public EntryType getEntryType() { return entryType; }
    public BigDecimal getAmount() { return amount; }
    public Instant getRecordedAt() { return recordedAt; }
}
