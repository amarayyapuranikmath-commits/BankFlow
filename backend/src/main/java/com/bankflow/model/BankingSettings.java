package com.bankflow.model;

import com.bankflow.exception.BankingException;
import com.bankflow.util.Money;
import java.math.BigDecimal;

public record BankingSettings(BigDecimal savingsMinimum, BigDecimal checkingMinimum,
        BigDecimal savingsAnnualRate, BigDecimal transactionLimit, String organizationName) {
    public BankingSettings {
        savingsMinimum = Money.validate(savingsMinimum, true);
        checkingMinimum = Money.validate(checkingMinimum, true);
        transactionLimit = Money.validate(transactionLimit, false);
        if (savingsAnnualRate == null || savingsAnnualRate.scale() > 2 || savingsAnnualRate.signum() < 0
                || savingsAnnualRate.compareTo(new BigDecimal("100")) > 0) {
            throw new BankingException("INVALID_RATE", 400, "Annual interest must be between 0% and 100% with up to two decimal places.");
        }
        savingsAnnualRate = savingsAnnualRate.setScale(2);
        if (organizationName == null || organizationName.isBlank() || organizationName.strip().length() > 80) {
            throw new BankingException("INVALID_ORGANIZATION", 400, "Enter an organization name of up to 80 characters.");
        }
        if (savingsMinimum.compareTo(transactionLimit) > 0 || checkingMinimum.compareTo(transactionLimit) > 0) {
            throw new BankingException("INVALID_POLICY", 422, "Minimum balances must fit within the opening deposit limit.");
        }
        organizationName = organizationName.strip();
    }

    public static BankingSettings defaults() {
        return new BankingSettings(new BigDecimal("500.00"), new BigDecimal("1000.00"),
            new BigDecimal("4.00"), new BigDecimal("1000000.00"), "BankFlow");
    }
}
