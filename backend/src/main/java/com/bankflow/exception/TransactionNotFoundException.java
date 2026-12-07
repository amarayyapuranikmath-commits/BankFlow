package com.bankflow.exception;

public class TransactionNotFoundException extends BankingException {
    public TransactionNotFoundException(String message) {
        super("TRANSACTION_NOT_FOUND", 404, message);
    }

}
