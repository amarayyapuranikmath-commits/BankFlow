package com.bankflow.exception;

public class InvalidTransferException extends BankingException {
    public InvalidTransferException(String message) {
        super("INVALID_TRANSFER", 422, message);
    }

}
