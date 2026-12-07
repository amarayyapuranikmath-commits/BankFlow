package com.bankflow.model;

import com.bankflow.enums.AccountStatus;
import com.bankflow.enums.TransactionType;
import com.bankflow.util.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

public record BankingState(int schemaVersion, List<AccountSnapshot> accounts, List<Transaction> transactions,
        BankingSettings settings, Map<String, TransferRecord> idempotency, long sequence) {

    public BankingState {
        accounts = List.copyOf(accounts);
        transactions = List.copyOf(transactions);
        settings = Objects.requireNonNull(settings);
        idempotency = Map.copyOf(idempotency);
    }

    public static BankingState empty() {
        return new BankingState(1, List.of(), List.of(), BankingSettings.defaults(), Map.of(), 0);
    }

    public void verify() {
        require(schemaVersion == 1 && sequence == transactions.size());
        Map<UUID, AccountSnapshot> accountIndex = new HashMap<>();
        Set<String> numbers = new HashSet<>();
        for (AccountSnapshot account : accounts) {
            require(accountIndex.put(account.id(), account) == null && numbers.add(account.number()));
            require(account.number().matches("BF-[0-9]{8}") && !account.holderName().isBlank());
            require(validMoney(account.balance()) && !account.updatedAt().isBefore(account.openedAt()));
            require(account.status() != AccountStatus.CLOSED || account.balance().signum() == 0);
            account.restore();
        }

        Map<UUID, BigDecimal> balances = new HashMap<>();
        Map<UUID, Transaction> byId = new HashMap<>();
        Set<String> references = new HashSet<>();
        Set<String> interestMonths = new HashSet<>();
        Set<UUID> withdrawnAtClosure = new HashSet<>();
        Map<String, List<Transaction>> transfers = new HashMap<>();
        Instant last = Instant.MIN;
        long expected = 0;
        for (Transaction item : transactions) {
            require(item.sequence() == ++expected && !item.occurredAt().isBefore(last));
            last = item.occurredAt();
            require(byId.put(item.id(), item) == null && references.add(item.reference()));
            AccountSnapshot account = accountIndex.get(item.accountId());
            require(account != null && account.number().equals(item.accountNumber()) && !item.holderName().isBlank());
            require(item.id() != null && item.reference() != null && item.description() != null);
            require(!item.occurredAt().isBefore(account.openedAt()) && !withdrawnAtClosure.contains(account.id()));
            require(validMoney(item.credit()) && validMoney(item.debit()) && validMoney(item.balanceBefore())
                && validMoney(item.balanceAfter()));
            boolean opening = item.type() == TransactionType.OPENING_DEPOSIT;
            require(opening == !balances.containsKey(account.id()));
            require(!opening || item.occurredAt().equals(account.openedAt()));
            boolean debit = switch (item.type()) {
                case WITHDRAWAL, TRANSFER_OUT, CLOSING_WITHDRAWAL -> true;
                default -> false;
            };
            require(debit ? item.debit().signum() > 0 && item.credit().signum() == 0
                : item.debit().signum() == 0 && (opening || item.credit().signum() > 0));
            BigDecimal before = balances.getOrDefault(account.id(), Money.ZERO);
            require(before.equals(item.balanceBefore()));
            require(before.add(item.credit()).subtract(item.debit()).equals(item.balanceAfter()));
            balances.put(account.id(), item.balanceAfter());
            if (item.type() == TransactionType.CLOSING_WITHDRAWAL) {
                require(account.status() == AccountStatus.CLOSED && item.balanceAfter().equals(Money.ZERO));
                withdrawnAtClosure.add(account.id());
            }
            boolean interest = item.type() == TransactionType.INTEREST_CREDIT;
            require(interest == (item.interestMonth() != null));
            if (interest) {
                require(account.type() == com.bankflow.enums.AccountType.SAVINGS);
                require(item.interestMonth().equals(java.time.YearMonth.from(item.occurredAt().atZone(java.time.ZoneOffset.UTC))));
                require(interestMonths.add(account.id() + "/" + item.interestMonth()));
            }
            boolean transfer = item.type() == TransactionType.TRANSFER_IN || item.type() == TransactionType.TRANSFER_OUT;
            require(transfer == (item.transferReference() != null));
            if (transfer) {
                transfers.computeIfAbsent(item.transferReference(), ignored -> new ArrayList<>()).add(item);
            }
        }
        for (AccountSnapshot account : accounts) {
            require(account.balance().equals(balances.get(account.id())));
        }
        for (var entry : idempotency.entrySet()) {
            TransferRecord request = entry.getValue();
            Transaction debit = byId.get(request.debitId());
            Transaction credit = byId.get(request.creditId());
            require(!entry.getKey().isBlank() && debit != null && credit != null);
            require(debit.transferReference() != null && debit.transferReference().equals(credit.transferReference()));
            List<Transaction> pair = transfers.remove(debit.transferReference());
            require(pair != null && pair.equals(List.of(debit, credit)));
            require(debit.type() == TransactionType.TRANSFER_OUT && credit.type() == TransactionType.TRANSFER_IN);
            require(debit.sequence() + 1 == credit.sequence() && debit.occurredAt().equals(credit.occurredAt()));
            require(!debit.accountId().equals(credit.accountId()));
            require(debit.accountId().equals(request.sourceId()) && credit.accountId().equals(request.destinationId()));
            require(debit.debit().equals(request.amount()) && credit.credit().equals(request.amount()));
            require(debit.description().equals(request.description()) && credit.description().equals(request.description()));
        }
        require(transfers.isEmpty());
    }

    private static boolean validMoney(BigDecimal value) {
        return value != null && value.scale() == 2 && value.signum() >= 0;
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new IllegalStateException("Banking snapshot failed reconciliation.");
        }
    }
}
