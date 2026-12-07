package com.bankflow.model;

import com.bankflow.enums.AccountType;
import com.bankflow.util.Money;
import java.math.BigDecimal;

public final class CheckingAccount extends BankAccount {
    CheckingAccount(AccountSnapshot data) { super(data); }

    @Override public AccountType type() { return AccountType.CHECKING; }
    @Override public BigDecimal minimum(BankingSettings settings) { return settings.checkingMinimum(); }
    @Override public BigDecimal annualRate(BankingSettings settings) { return Money.ZERO; }

    @Override
    public BigDecimal calculateInterest(BigDecimal applicableBalance, BankingSettings settings) {
        return Money.ZERO;
    }

    @Override
    public void validateWithdrawal(BigDecimal amount, BankingSettings settings) {
        requireMinimum(validateAvailable(amount), settings);
    }
}
