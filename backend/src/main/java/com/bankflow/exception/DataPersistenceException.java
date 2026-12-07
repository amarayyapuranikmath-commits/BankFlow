package com.bankflow.exception;

public class DataPersistenceException extends BankingException {
    public DataPersistenceException(String message) {
        super("DATA_PERSISTENCE", 503, message);
    }

    public DataPersistenceException(String message, Throwable cause) {
        super("DATA_PERSISTENCE", 503, message, cause);
    }
}
