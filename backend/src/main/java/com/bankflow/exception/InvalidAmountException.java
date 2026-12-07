package com.bankflow.exception;

public class InvalidAmountException extends BankingException {
    public InvalidAmountException(String message) {
        super("INVALID_AMOUNT", 400, message);
    }

}
