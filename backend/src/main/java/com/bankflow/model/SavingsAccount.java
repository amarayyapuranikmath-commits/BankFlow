package com.bankflow.model;

import com.bankflow.enums.AccountType;
import com.bankflow.util.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;

public final class SavingsAccount extends BankAccount {
    SavingsAccount(AccountSnapshot data) { super(data); }

    @Override public AccountType type() { return AccountType.SAVINGS; }
    @Override public BigDecimal minimum(BankingSettings settings) { return settings.savingsMinimum(); }
    @Override public BigDecimal annualRate(BankingSettings settings) { return settings.savingsAnnualRate(); }

    @Override
    public BigDecimal calculateInterest(BigDecimal applicableBalance, BankingSettings settings) {
        if (applicableBalance.signum() < 0) {
            throw new com.bankflow.exception.InvalidAmountException("Eligible balance cannot be negative.");
        }
        if (applicableBalance.compareTo(minimum(settings)) < 0) {
            return Money.ZERO;
        }
        return applicableBalance.multiply(annualRate(settings)).divide(new BigDecimal("1200"), 2, RoundingMode.HALF_UP);
    }

    @Override
    public void validateWithdrawal(BigDecimal amount, BankingSettings settings) {
        requireMinimum(validateAvailable(amount), settings);
    }
}
