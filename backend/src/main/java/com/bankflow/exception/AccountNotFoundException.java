package com.bankflow.exception;

public class AccountNotFoundException extends BankingException {
    public AccountNotFoundException(String message) {
        super("ACCOUNT_NOT_FOUND", 404, message);
    }

}
