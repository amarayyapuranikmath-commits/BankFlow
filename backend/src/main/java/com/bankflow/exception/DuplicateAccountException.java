package com.bankflow.exception;

public class DuplicateAccountException extends BankingException {
    public DuplicateAccountException(String message) {
        super("DUPLICATE_ACCOUNT", 409, message);
    }

}
