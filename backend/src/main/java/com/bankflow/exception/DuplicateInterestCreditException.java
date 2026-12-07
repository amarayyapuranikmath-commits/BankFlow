package com.bankflow.exception;

public class DuplicateInterestCreditException extends BankingException {
    public DuplicateInterestCreditException(String message) {
        super("DUPLICATE_INTEREST_CREDIT", 409, message);
    }

}
