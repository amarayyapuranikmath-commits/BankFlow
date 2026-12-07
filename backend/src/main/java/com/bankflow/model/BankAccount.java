package com.bankflow.model;

import com.bankflow.enums.AccountStatus;
import com.bankflow.enums.AccountType;
import com.bankflow.exception.*;
import com.bankflow.util.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public abstract class BankAccount {
    private final UUID id;
    private final String number;
    private String holderName;
    private String email;
    private String phone;
    private BigDecimal balance;
    private AccountStatus status;
    private final Instant openedAt;
    private Instant updatedAt;

    protected BankAccount(AccountSnapshot data) {
        id = Objects.requireNonNull(data.id());
        number = Objects.requireNonNull(data.number());
        holderName = Objects.requireNonNull(data.holderName());
        email = Objects.requireNonNull(data.email());
        phone = Objects.requireNonNull(data.phone());
        balance = Objects.requireNonNull(data.balance());
        status = Objects.requireNonNull(data.status());
        openedAt = Objects.requireNonNull(data.openedAt());
        updatedAt = Objects.requireNonNull(data.updatedAt());
    }

    public static BankAccount open(AccountType type, UUID id, String number, String holderName, String email,
            String phone, BigDecimal opening, BankingSettings settings, Instant now) {
        BankAccount account = new AccountSnapshot(id, number, holderName, email, phone, type,
            Money.validate(opening, true), AccountStatus.ACTIVE, now, now).restore();
        account.requireMinimum(account.balance, settings);
        return account;
    }

    public UUID id() { return id; }
    public String number() { return number; }
    public String holderName() { return holderName; }
    public BigDecimal balance() { return balance; }
    public AccountStatus status() { return status; }
    public Instant openedAt() { return openedAt; }

    public abstract AccountType type();
    public abstract BigDecimal minimum(BankingSettings settings);
    public abstract BigDecimal annualRate(BankingSettings settings);
    public abstract BigDecimal calculateInterest(BigDecimal applicableBalance, BankingSettings settings);
    public abstract void validateWithdrawal(BigDecimal amount, BankingSettings settings);

    public final AccountSnapshot snapshot() {
        return new AccountSnapshot(id, number, holderName, email, phone, type(), balance, status, openedAt, updatedAt);
    }

    public final void requireActive() {
        requireOpen();
        if (status != AccountStatus.ACTIVE) {
            throw new InactiveAccountException("Activate the account before making this transaction.");
        }
    }

    private void requireOpen() {
        if (status == AccountStatus.CLOSED) {
            throw new AccountClosedException("This account is closed.");
        }
    }

    public final void requireMinimum(BigDecimal remaining, BankingSettings settings) {
        if (remaining.compareTo(minimum(settings)) < 0) {
            throw new MinimumBalanceViolationException("The " + type().name().toLowerCase(java.util.Locale.ROOT)
                + " account must retain at least INR " + minimum(settings).toPlainString() + ".");
        }
    }

    protected final BigDecimal validateAvailable(BigDecimal amount) {
        requireActive();
        BigDecimal remaining = balance.subtract(Money.validate(amount, false));
        if (remaining.signum() < 0) {
            throw new InsufficientFundsException("The account has insufficient funds for this transaction.");
        }
        return remaining;
    }

    public final void deposit(BigDecimal amount, Instant at) {
        requireActive();
        balance = balance.add(Money.validate(amount, false));
        updatedAt = at;
    }

    public final void withdraw(BigDecimal amount, BankingSettings settings, Instant at) {
        validateWithdrawal(amount, settings);
        balance = balance.subtract(amount);
        updatedAt = at;
    }

    public final void edit(String name, String email, String phone, Instant at) {
        requireOpen();
        holderName = name;
        this.email = email;
        this.phone = phone;
        updatedAt = at;
    }

    public final void changeStatus(AccountStatus status, Instant at) {
        requireOpen();
        if (status == AccountStatus.CLOSED) {
            throw new BankingException("USE_CLOSE_OPERATION", 409, "Use the account closure operation.");
        }
        this.status = Objects.requireNonNull(status);
        updatedAt = at;
    }

    public final void close(boolean withdrawRemaining, Instant at) {
        requireOpen();
        if (balance.signum() != 0) {
            if (!withdrawRemaining) {
                throw new BankingException("NONZERO_BALANCE", 422, "Confirm withdrawal of the remaining balance to close this account.");
            }
            requireActive();
        }
        balance = Money.ZERO;
        status = AccountStatus.CLOSED;
        updatedAt = at;
    }
}
