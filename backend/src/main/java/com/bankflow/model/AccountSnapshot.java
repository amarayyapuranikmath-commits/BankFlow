package com.bankflow.model;

import com.bankflow.enums.AccountStatus;
import com.bankflow.enums.AccountType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AccountSnapshot(UUID id, String number, String holderName, String email, String phone,
        AccountType type, BigDecimal balance, AccountStatus status, Instant openedAt, Instant updatedAt) {

    public BankAccount restore() {
        return switch (type) {
            case SAVINGS -> new SavingsAccount(this);
            case CHECKING -> new CheckingAccount(this);
        };
    }
}
