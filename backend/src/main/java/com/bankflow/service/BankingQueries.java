package com.bankflow.service;

import com.bankflow.dto.Views;
import com.bankflow.enums.*;
import com.bankflow.exception.*;
import com.bankflow.model.*;
import com.bankflow.repository.BankingRepository;
import com.bankflow.util.Money;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import org.springframework.stereotype.Service;

import static com.bankflow.dto.Views.decimal;

@Service
public class BankingQueries {
    private final BankingRepository repository;
    private final Clock clock;

    public BankingQueries(BankingRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public Views.Account account(UUID id) {
        BankingState state = repository.read();
        return Views.Account.from(findAccount(state, id), state.settings());
    }

    public Views.Page<Views.Account> accounts(String search, AccountType type, AccountStatus status,
            String sort, int page, int size) {
        BankingState state = repository.read();
        String query = lower(search.strip());
        Comparator<AccountSnapshot> order = switch (sort) {
            case "newest" -> Comparator.comparing(AccountSnapshot::openedAt).reversed();
            case "oldest" -> Comparator.comparing(AccountSnapshot::openedAt);
            case "name" -> Comparator.comparing(AccountSnapshot::holderName, String.CASE_INSENSITIVE_ORDER);
            case "balance" -> Comparator.comparing(AccountSnapshot::balance).reversed();
            default -> throw invalid("Unsupported account sort.");
        };
        List<AccountSnapshot> items = state.accounts().stream()
            .filter(item -> type == null || item.type() == type)
            .filter(item -> status == null || item.status() == status)
            .filter(item -> lower(item.holderName()).contains(query) || lower(item.number()).contains(query))
            .sorted(order.thenComparing(AccountSnapshot::number)).toList();
        return page(items, page, size, item -> Views.Account.from(item, state.settings()));
    }

    public Views.Entry transaction(UUID id) {
        BankingState state = repository.read();
        Transaction transaction = state.transactions().stream().filter(item -> item.id().equals(id)).findFirst()
            .orElseThrow(() -> new TransactionNotFoundException("The selected transaction was not found."));
        return Views.Entry.from(transaction);
    }

    public Views.Page<Views.Entry> transactions(UUID account, TransactionType type, LocalDate start, LocalDate end,
            String search, String sort, int page, int size) {
        BankingState state = repository.read();
        if (account != null) {
            findAccount(state, account);
        }
        checkRange(start, end);
        Comparator<Transaction> order = switch (sort) {
            case "oldest" -> Transaction.CHRONOLOGICAL;
            case "newest" -> Transaction.CHRONOLOGICAL.reversed();
            default -> throw invalid("Unsupported transaction sort.");
        };
        String query = lower(search.strip());
        List<Transaction> items = state.transactions().stream()
            .filter(item -> account == null || item.accountId().equals(account))
            .filter(item -> type == null || item.type() == type)
            .filter(item -> within(date(item.occurredAt()), start, end))
            .filter(item -> lower(item.reference()).contains(query)
                || item.transferReference() != null && lower(item.transferReference()).contains(query))
            .sorted(order).toList();
        return page(items, page, size, Views.Entry::from);
    }

    public Views.Dashboard dashboard(LocalDate start, LocalDate end) {
        LocalDate through = end == null ? LocalDate.now(clock.withZone(ZoneOffset.UTC)) : end;
        LocalDate from = start == null ? through.minusDays(29) : start;
        checkRange(from, through);
        long days = ChronoUnit.DAYS.between(from, through) + 1;
        if (days > 366) {
            throw invalid("Choose a dashboard period of up to 366 days.");
        }
        BankingState state = repository.read();
        List<Transaction> period = state.transactions().stream()
            .filter(item -> within(date(item.occurredAt()), from, through)).toList();
        Map<LocalDate, Totals> buckets = new HashMap<>();
        Totals all = new Totals();
        for (Transaction item : period) {
            all.add(item);
            buckets.computeIfAbsent(date(item.occurredAt()), ignored -> new Totals()).add(item);
        }
        List<Views.Activity> activity = new ArrayList<>();
        for (int offset = 0; offset < days; offset++) {
            LocalDate date = from.plusDays(offset);
            Totals total = buckets.getOrDefault(date, new Totals());
            activity.add(new Views.Activity(date, decimal(total.deposits), decimal(total.withdrawals)));
        }
        long active = state.accounts().stream().filter(a -> a.status() == AccountStatus.ACTIVE).count();
        long savings = state.accounts().stream().filter(a -> a.type() == AccountType.SAVINGS).count();
        BigDecimal balance = state.accounts().stream().map(AccountSnapshot::balance).reduce(Money.ZERO, BigDecimal::add);
        List<Views.Entry> recent = state.transactions().stream().sorted(Transaction.CHRONOLOGICAL.reversed())
            .limit(6).map(Views.Entry::from).toList();
        return new Views.Dashboard(state.accounts().size(), active, savings, state.accounts().size() - savings,
            decimal(balance), decimal(all.deposits), decimal(all.withdrawals), decimal(all.transfers), recent,
            activity, from, through);
    }

    public Views.Statement statement(UUID id, LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw invalid("Choose a start date and end date for the statement.");
        }
        checkRange(start, end);
        BankingState state = repository.read();
        AccountSnapshot account = findAccount(state, id);
        List<Transaction> history = state.transactions().stream().filter(item -> item.accountId().equals(id))
            .sorted(Transaction.CHRONOLOGICAL).toList();
        BigDecimal opening = Money.ZERO;
        BigDecimal credits = Money.ZERO;
        BigDecimal debits = Money.ZERO;
        BigDecimal closing = Money.ZERO;
        List<Views.Entry> rows = new ArrayList<>();
        for (Transaction item : history) {
            LocalDate date = date(item.occurredAt());
            if (date.isBefore(start)) {
                opening = item.balanceAfter();
                closing = opening;
            } else if (!date.isAfter(end)) {
                credits = credits.add(item.credit());
                debits = debits.add(item.debit());
                closing = item.balanceAfter();
                rows.add(Views.Entry.from(item));
            }
        }
        if (!opening.add(credits).subtract(debits).equals(closing)) {
            throw new DataPersistenceException("The account statement could not be reconciled.");
        }
        return new Views.Statement(Views.Account.from(account, state.settings()), state.settings().organizationName(),
            start, end, clock.instant(), decimal(opening), decimal(credits), decimal(debits), decimal(closing), List.copyOf(rows));
    }

    private static AccountSnapshot findAccount(BankingState state, UUID id) {
        return state.accounts().stream().filter(item -> item.id().equals(id)).findFirst()
            .orElseThrow(() -> new AccountNotFoundException("The selected account was not found."));
    }

    private static <T, R> Views.Page<R> page(List<T> items, int page, int size, Function<T, R> mapper) {
        if (page < 0 || size < 1 || size > 100) {
            throw invalid("Use a page of zero or greater and a page size between 1 and 100.");
        }
        int from = (int) Math.min((long) page * size, items.size());
        int end = (int) Math.min((long) from + size, items.size());
        return new Views.Page<>(items.subList(from, end).stream().map(mapper).toList(),
            page, size, items.size(), (items.size() + (long) size - 1) / size);
    }

    private static String lower(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    private static LocalDate date(Instant at) {
        return at.atZone(ZoneOffset.UTC).toLocalDate();
    }

    private static boolean within(LocalDate date, LocalDate start, LocalDate end) {
        return (start == null || !date.isBefore(start)) && (end == null || !date.isAfter(end));
    }

    private static void checkRange(LocalDate start, LocalDate end) {
        if (start != null && end != null && end.isBefore(start)) {
            throw invalid("End date must be on or after the start date.");
        }
    }

    private static BankingException invalid(String message) {
        return new BankingException("INVALID_QUERY", 400, message);
    }

    private static class Totals {
        private BigDecimal deposits = Money.ZERO;
        private BigDecimal withdrawals = Money.ZERO;
        private BigDecimal transfers = Money.ZERO;

        void add(Transaction entry) {
            switch (entry.type()) {
                case OPENING_DEPOSIT, DEPOSIT -> deposits = deposits.add(entry.credit());
                case WITHDRAWAL, CLOSING_WITHDRAWAL -> withdrawals = withdrawals.add(entry.debit());
                case TRANSFER_OUT -> transfers = transfers.add(entry.debit());
                default -> { }
            }
        }
    }
}
