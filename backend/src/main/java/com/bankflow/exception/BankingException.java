package com.bankflow.exception;

public class BankingException extends RuntimeException {
    private final String code;
    private final int status;

    public BankingException(String code, int status, String message) {
        this(code, status, message, null);
    }

    public BankingException(String code, int status, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.status = status;
    }

    public String code() { return code; }
    public int status() { return status; }
}
