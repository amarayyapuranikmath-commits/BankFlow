package com.bankflow.exception;

public class InactiveAccountException extends BankingException {
    public InactiveAccountException(String message) {
        super("INACTIVE_ACCOUNT", 422, message);
    }

}
