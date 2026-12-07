package com.bankflow.exception;

public class MinimumBalanceViolationException extends BankingException {
    public MinimumBalanceViolationException(String message) {
        super("MINIMUM_BALANCE", 422, message);
    }

}
