package com.bankflow.service;

import com.bankflow.enums.*;
import com.bankflow.model.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

public final class DemoData {
    private DemoData() {}

    public static BankingState create(Instant now) {
        Ledger ledger = new Ledger(BankingState.empty());
        List<BankAccount> accounts = new ArrayList<>();
        String[] names = {"Anika Varma", "Rohan Desai", "Mira Nair", "Kabir Sen", "Isha Kulkarni",
            "Dev Malhotra", "Tara Shah", "Arjun Mehta", "Nila Rao", "Sameer Bhat", "Leena Iyer",
            "Vihaan Joshi", "Avni Sethi", "Neil George", "Rhea Krishnan", "Ayaan Kapoor",
            "Kavya Menon", "Ishan Roy"};
        Instant base = now.truncatedTo(ChronoUnit.DAYS).minus(65, ChronoUnit.DAYS);
        for (int i = 0; i < names.length; i++) {
            String number = String.format(Locale.ROOT, "BF-%08d", 24000001 + i);
            AccountType type = i % 3 == 1 ? AccountType.CHECKING : AccountType.SAVINGS;
            BigDecimal opening = BigDecimal.valueOf(7800L + (i * 6587L) % 48000L).setScale(2);
            accounts.add(BankingService.open(ledger, UUID.nameUUIDFromBytes(number.getBytes(StandardCharsets.UTF_8)),
                number, names[i], names[i].toLowerCase(Locale.ROOT).replace(' ', '.') + "@example.invalid",
                String.format(Locale.ROOT, "000-555-%04d", i + 1), type, opening, base.plus(i * 2L, ChronoUnit.DAYS)));
        }
        Instant previous = YearMonth.from(now.atOffset(ZoneOffset.UTC)).minusMonths(1).atEndOfMonth()
            .atTime(9, 0).toInstant(ZoneOffset.UTC);
        String[] deposits = {"Monthly savings", "Cash deposit", "Project proceeds", "Household savings"};
        String[] withdrawals = {"Cash withdrawal", "Office supplies", "Household expenses"};
        for (int day = 26; day >= 1; day--) {
            Instant at = now.truncatedTo(ChronoUnit.DAYS).minus(day, ChronoUnit.DAYS).plus(10, ChronoUnit.HOURS);
            if (previous != null && !at.isBefore(previous)) {
                for (int index : List.of(0, 3, 6, 9, 12, 15)) {
                    BankAccount account = accounts.get(index);
                    BankingService.post(ledger, account, TransactionType.INTEREST_CREDIT,
                        account.calculateInterest(account.balance(), ledger.settings()), "Monthly savings interest",
                        previous, null, YearMonth.from(previous.atOffset(ZoneOffset.UTC)));
                }
                previous = null;
            }
            int i = (day * 5) % names.length;
            BigDecimal credit = BigDecimal.valueOf(850L + (day * 217L) % 6800L).setScale(2);
            BigDecimal debit = BigDecimal.valueOf(300L + (day * 173L) % 2900L).setScale(2);
            if (day % 4 != 0) {
                BankingService.post(ledger, accounts.get(i), TransactionType.DEPOSIT, credit,
                    deposits[day % deposits.length], at, null, null);
            }
            if (day % 5 != 0) {
                BankingService.post(ledger, accounts.get((i + 2) % names.length), TransactionType.WITHDRAWAL,
                    debit, withdrawals[day % withdrawals.length], at.plusSeconds(900), null, null);
            }
            if (day % 3 == 0) {
                BankingService.transfer(ledger, "demo-transfer-" + day, accounts.get(i),
                    accounts.get((i + 1) % names.length), new BigDecimal("1250.00"), "Internal allocation",
                    at.plusSeconds(1800));
            }
        }
        for (int i : List.of(5, 10, 16)) {
            accounts.get(i).changeStatus(AccountStatus.INACTIVE, now);
        }
        BankingState state = ledger.snapshot();
        state.verify();
        return state;
    }
}
