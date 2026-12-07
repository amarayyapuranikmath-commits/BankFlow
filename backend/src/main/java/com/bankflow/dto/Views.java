package com.bankflow.dto;

import com.bankflow.enums.*;
import com.bankflow.model.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.UUID;

public final class Views {
    private Views() {}

    public record Account(UUID id, String number, String holderName, String email, String phone, AccountType type,
        String balance, AccountStatus status, Instant openedAt, Instant updatedAt, String minimumBalance,
        String annualRate) {
        public static Account from(AccountSnapshot row, BankingSettings settings) {
            BankAccount account = row.restore();
            return new Account(row.id(), row.number(), row.holderName(), row.email(), row.phone(), row.type(),
                decimal(row.balance()), row.status(), row.openedAt(), row.updatedAt(),
                decimal(account.minimum(settings)), decimal(account.annualRate(settings)));
        }
    }

    public record Entry(UUID id, String reference, String transferReference, UUID accountId, String accountNumber,
        String holderName, TransactionType type, String credit, String debit, String balanceBefore,
        String balanceAfter, String description, Instant occurredAt, long sequence, YearMonth interestMonth) {
        public static Entry from(Transaction row) {
            return new Entry(row.id(), row.reference(), row.transferReference(), row.accountId(), row.accountNumber(),
                row.holderName(), row.type(), decimal(row.credit()), decimal(row.debit()), decimal(row.balanceBefore()),
                decimal(row.balanceAfter()), row.description(), row.occurredAt(), row.sequence(), row.interestMonth());
        }
    }

    public record Page<T>(List<T> items, int page, int size, long total, long totalPages) {}
    public record Receipt(Entry debit, Entry credit, String transferReference) {}
    public record Closure(Account account, Entry withdrawal) {}
    public record Quote(String balanceBefore, String balanceAfter, String destinationBalanceAfter, String amount) {}
    public record Interest(UUID accountId, YearMonth month, String balance, String annualRate, String amount,
        boolean eligible, String reason) {}
    public record Settings(String savingsMinimum, String checkingMinimum, String savingsAnnualRate,
        String transactionLimit, String organizationName) {
        public static Settings from(BankingSettings settings) {
            return new Settings(decimal(settings.savingsMinimum()), decimal(settings.checkingMinimum()),
                decimal(settings.savingsAnnualRate()), decimal(settings.transactionLimit()), settings.organizationName());
        }
    }
    public record Activity(LocalDate date, String deposits, String withdrawals) {}
    public record Dashboard(long totalAccounts, long activeAccounts, long savingsAccounts, long checkingAccounts,
        String totalBalances, String deposits, String withdrawals, String transfers, List<Entry> recent,
        List<Activity> activity, LocalDate start, LocalDate end) {}
    public record Statement(Account account, String organizationName, LocalDate start, LocalDate end,
        Instant generatedAt, String openingBalance, String credits, String debits, String closingBalance,
        List<Entry> transactions) {}

    public static String decimal(BigDecimal value) {
        return value.toPlainString();
    }
}
