package com.bankflow.exception;

public class AccountClosedException extends BankingException {
    public AccountClosedException(String message) {
        super("ACCOUNT_CLOSED", 409, message);
    }

}
