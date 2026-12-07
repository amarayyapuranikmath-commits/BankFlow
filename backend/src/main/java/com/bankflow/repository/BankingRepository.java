package com.bankflow.repository;

import com.bankflow.model.BankingState;
import com.bankflow.model.Ledger;
import java.util.function.Function;

public interface BankingRepository {
    BankingState read();
    <T> T update(Function<Ledger, T> operation);
}
