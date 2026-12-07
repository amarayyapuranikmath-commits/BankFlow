package com.bankflow.model;

import com.bankflow.enums.TransactionType;
import com.bankflow.exception.AccountNotFoundException;
import com.bankflow.exception.DuplicateAccountException;
import com.bankflow.exception.TransactionNotFoundException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.*;

public final class Ledger {
    private final Map<UUID, BankAccount> accounts = new LinkedHashMap<>();
    private final List<Transaction> transactions;
    private final Map<String, TransferRecord> idempotency;
    private BankingSettings settings;

    public Ledger(BankingState state) {
        state.accounts().forEach(account -> accounts.put(account.id(), account.restore()));
        transactions = new ArrayList<>(state.transactions());
        idempotency = new HashMap<>(state.idempotency());
        settings = state.settings();
    }

    public BankAccount account(UUID id) {
        BankAccount account = accounts.get(id);
        if (account == null) {
            throw new AccountNotFoundException("The selected account was not found.");
        }
        return account;
    }

    public Transaction transaction(UUID id) {
        return transactions.stream().filter(item -> item.id().equals(id)).findFirst()
            .orElseThrow(() -> new TransactionNotFoundException("The selected transaction was not found."));
    }

    public void addAccount(BankAccount account) {
        if (accounts.containsKey(account.id()) || numberExists(account.number())) {
            throw new DuplicateAccountException("The account number is already assigned.");
        }
        accounts.put(account.id(), account);
    }

    public boolean numberExists(String number) {
        return accounts.values().stream().anyMatch(account -> account.number().equals(number));
    }

    public BankingSettings settings() { return settings; }
    public void settings(BankingSettings settings) { this.settings = settings; }
    public List<Transaction> transactions() { return Collections.unmodifiableList(transactions); }
    public TransferRecord transfer(String key) { return idempotency.get(key); }
    public void rememberTransfer(String key, TransferRecord record) { idempotency.put(key, record); }

    public Instant effectiveTime(Instant requested) {
        if (transactions.isEmpty()) {
            return requested;
        }
        Instant latest = transactions.get(transactions.size() - 1).occurredAt();
        return requested.isBefore(latest) ? latest : requested;
    }

    public Transaction record(BankAccount account, TransactionType type, BigDecimal before, BigDecimal credit,
            BigDecimal debit, String note, Instant at, String transferReference, YearMonth interestMonth) {
        long sequence = transactions.size() + 1L;
        Transaction entry = new Transaction(UUID.randomUUID(), "BF-TX-" + String.format(Locale.ROOT, "%08d", sequence),
            transferReference, account.id(), account.number(), account.holderName(), type, credit, debit, before, account.balance(),
            note, at, sequence, interestMonth);
        transactions.add(entry);
        return entry;
    }

    public BankingState snapshot() {
        return new BankingState(1, accounts.values().stream().map(BankAccount::snapshot).toList(),
            transactions, settings, idempotency, transactions.size());
    }
}
