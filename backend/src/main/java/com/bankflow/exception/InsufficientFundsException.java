package com.bankflow.exception;

public class InsufficientFundsException extends BankingException {
    public InsufficientFundsException(String message) {
        super("INSUFFICIENT_FUNDS", 422, message);
    }

}
