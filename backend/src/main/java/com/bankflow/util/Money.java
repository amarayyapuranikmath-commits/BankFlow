package com.bankflow.util;

import com.bankflow.exception.InvalidAmountException;
import java.math.BigDecimal;

public final class Money {
    public static final BigDecimal ZERO = new BigDecimal("0.00");
    public static final BigDecimal MAX_INPUT = new BigDecimal("999999999999.99");

    private Money() {}

    public static BigDecimal parse(String value, boolean allowZero) {
        if (value == null || !value.matches("[0-9]{1,12}(\\.[0-9]{1,2})?")) {
            throw new InvalidAmountException("Enter a numeric amount with up to two decimal places.");
        }
        return validate(new BigDecimal(value), allowZero);
    }

    public static BigDecimal validate(BigDecimal amount, boolean allowZero) {
        if (amount == null || amount.scale() > 2 || amount.signum() < 0 || (!allowZero && amount.signum() == 0)
                || amount.compareTo(MAX_INPUT) > 0) {
            throw new InvalidAmountException(allowZero
                ? "Enter a non-negative amount within the supported range."
                : "Enter a positive amount within the supported range and with up to two decimal places.");
        }
        return amount.setScale(2);
    }

    public static BigDecimal transaction(String value, BigDecimal limit) {
        BigDecimal amount = parse(value, false);
        if (amount.compareTo(limit) > 0) {
            throw new InvalidAmountException("Amount exceeds the single transaction limit of INR " + limit.toPlainString() + ".");
        }
        return amount;
    }
}
