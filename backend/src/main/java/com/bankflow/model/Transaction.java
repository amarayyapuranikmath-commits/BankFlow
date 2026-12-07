package com.bankflow.model;

import com.bankflow.enums.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.UUID;

public record Transaction(UUID id, String reference, String transferReference, UUID accountId,
        String accountNumber, String holderName, TransactionType type, BigDecimal credit, BigDecimal debit,
        BigDecimal balanceBefore, BigDecimal balanceAfter, String description, Instant occurredAt,
        long sequence, YearMonth interestMonth) {
    public static final Comparator<Transaction> CHRONOLOGICAL =
        Comparator.comparing(Transaction::occurredAt).thenComparingLong(Transaction::sequence);
}
