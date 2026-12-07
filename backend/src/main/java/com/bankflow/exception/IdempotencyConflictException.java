package com.bankflow.exception;

public class IdempotencyConflictException extends BankingException {
    public IdempotencyConflictException(String message) {
        super("IDEMPOTENCY_CONFLICT", 409, message);
    }

}
