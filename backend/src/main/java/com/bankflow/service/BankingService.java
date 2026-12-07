package com.bankflow.service;

import com.bankflow.dto.Requests;
import com.bankflow.dto.Views;
import com.bankflow.enums.*;
import com.bankflow.exception.*;
import com.bankflow.model.*;
import com.bankflow.repository.BankingRepository;
import com.bankflow.util.Money;
import java.math.BigDecimal;
import java.time.*;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;

import static com.bankflow.dto.Views.decimal;
import static com.bankflow.util.Money.ZERO;

@Service
public class BankingService {
    private final BankingRepository repository;
    private final Clock clock;

    public BankingService(BankingRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public Views.Account create(Requests.AccountCreate request) {
        return repository.update(ledger -> {
            BigDecimal opening = Money.parse(request.openingDeposit(), true);
            if (opening.compareTo(ledger.settings().transactionLimit()) > 0) {
                throw new InvalidAmountException("Opening deposit exceeds the single transaction limit.");
            }
            String number;
            do {
                long digits = UUID.randomUUID().getLeastSignificantBits() & Long.MAX_VALUE;
                number = String.format(Locale.ROOT, "BF-%08d", digits % 100_000_000);
            } while (ledger.numberExists(number));
            Instant at = time(ledger);
            BankAccount account = open(ledger, UUID.randomUUID(), number, request.holderName().strip(),
                request.email().strip(), request.phone().strip(), request.type(), opening, at);
            return accountView(account, ledger);
        });
    }

    static BankAccount open(Ledger ledger, UUID id, String number, String name, String email, String phone,
            AccountType type, BigDecimal opening, Instant at) {
        BankAccount account = BankAccount.open(type, id, number, name, email, phone, opening, ledger.settings(), at);
        ledger.addAccount(account);
        ledger.record(account, TransactionType.OPENING_DEPOSIT, ZERO, opening, ZERO, "Opening deposit", at, null, null);
        return account;
    }

    public Views.Account edit(UUID id, Requests.AccountEdit request) {
        return repository.update(ledger -> {
            BankAccount account = ledger.account(id);
            account.edit(request.holderName().strip(), request.email().strip(), request.phone().strip(), time(ledger));
            return accountView(account, ledger);
        });
    }

    public Views.Account status(UUID id, AccountStatus status) {
        return repository.update(ledger -> {
            BankAccount account = ledger.account(id);
            account.changeStatus(status, time(ledger));
            return accountView(account, ledger);
        });
    }

    public Views.Closure close(UUID id, boolean withdrawRemaining) {
        return repository.update(ledger -> {
            BankAccount account = ledger.account(id);
            Instant at = time(ledger);
            BigDecimal before = account.balance();
            account.close(withdrawRemaining, at);
            Views.Entry withdrawal = null;
            if (before.signum() > 0) {
                Transaction row = ledger.record(account, TransactionType.CLOSING_WITHDRAWAL,
                    before, ZERO, before, "Withdrawal at account closure", at, null, null);
                withdrawal = Views.Entry.from(row);
            }
            return new Views.Closure(accountView(account, ledger), withdrawal);
        });
    }

    public Views.Entry operate(Requests.Operation request, boolean deposit) {
        return repository.update(ledger -> {
            BigDecimal amount = Money.transaction(request.amount(), ledger.settings().transactionLimit());
            BankAccount account = ledger.account(request.accountId());
            Transaction row = post(ledger, account, deposit ? TransactionType.DEPOSIT : TransactionType.WITHDRAWAL,
                amount, description(request.description()), time(ledger), null, null);
            return Views.Entry.from(row);
        });
    }

    public Views.Receipt transfer(String key, Requests.Transfer request) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) {
            throw new BankingException("INVALID_IDEMPOTENCY_KEY", 400, "Supply a valid Idempotency-Key of 8 to 128 characters.");
        }
        BigDecimal amount = Money.parse(request.amount(), false);
        String note = description(request.description());
        return repository.update(ledger -> {
            TransferRecord existing = ledger.transfer(key);
            if (existing != null) {
                if (!existing.matches(request.sourceId(), request.destinationId(), amount, note)) {
                    throw new IdempotencyConflictException("This retry key belongs to a different transfer.");
                }
                return receipt(ledger, existing);
            }
            Money.transaction(request.amount(), ledger.settings().transactionLimit());
            BankAccount sender = ledger.account(request.sourceId());
            BankAccount receiver = ledger.account(request.destinationId());
            TransferRecord result = transfer(ledger, key, sender, receiver, amount, note, time(ledger));
            return receipt(ledger, result);
        });
    }

    static TransferRecord transfer(Ledger ledger, String key, BankAccount sender, BankAccount receiver,
            BigDecimal amount, String note, Instant at) {
        validatePair(sender, receiver, amount, ledger.settings());
        String reference = "BF-TR-" + UUID.randomUUID();
        Transaction debit = post(ledger, sender, TransactionType.TRANSFER_OUT, amount, note, at, reference, null);
        Transaction credit = post(ledger, receiver, TransactionType.TRANSFER_IN, amount, note, at, reference, null);
        TransferRecord result = new TransferRecord(sender.id(), receiver.id(), amount, note, debit.id(), credit.id());
        ledger.rememberTransfer(key, result);
        return result;
    }

    private static void validatePair(BankAccount sender, BankAccount receiver, BigDecimal amount, BankingSettings settings) {
        if (sender.id().equals(receiver.id())) {
            throw new InvalidTransferException("Choose two different accounts for a transfer.");
        }
        receiver.requireActive();
        sender.validateWithdrawal(amount, settings);
    }

    public Views.Quote quote(Requests.Quote request) {
        Ledger ledger = new Ledger(repository.read());
        BigDecimal amount = Money.transaction(request.amount(), ledger.settings().transactionLimit());
        BankAccount account = ledger.account(request.accountId());
        String destinationAfter = null;
        if (request.kind() == Requests.OperationKind.TRANSFER) {
            if (request.destinationId() == null) {
                throw new InvalidTransferException("Choose a destination account.");
            }
            BankAccount receiver = ledger.account(request.destinationId());
            validatePair(account, receiver, amount, ledger.settings());
            destinationAfter = decimal(receiver.balance().add(amount));
        } else if (request.kind() == Requests.OperationKind.WITHDRAW) {
            account.validateWithdrawal(amount, ledger.settings());
        } else {
            account.requireActive();
        }
        BigDecimal after = request.kind() == Requests.OperationKind.DEPOSIT
            ? account.balance().add(amount) : account.balance().subtract(amount);
        return new Views.Quote(decimal(account.balance()), decimal(after), destinationAfter, decimal(amount));
    }

    public Views.Interest previewInterest(UUID id) {
        Ledger ledger = new Ledger(repository.read());
        return interest(ledger, ledger.account(id), time(ledger));
    }

    public Views.Entry creditInterest(UUID id) {
        return repository.update(ledger -> {
            BankAccount account = ledger.account(id);
            account.requireActive();
            Instant at = time(ledger);
            Views.Interest preview = interest(ledger, account, at);
            if (!preview.eligible()) {
                if (credited(ledger, account, preview.month())) {
                    throw new DuplicateInterestCreditException("Interest has already been credited for " + preview.month() + ".");
                }
                throw new BankingException("INELIGIBLE_INTEREST", 422, preview.reason());
            }
            Transaction row = post(ledger, account, TransactionType.INTEREST_CREDIT, new BigDecimal(preview.amount()),
                "Monthly savings interest · " + preview.month(), at, null, preview.month());
            return Views.Entry.from(row);
        });
    }

    public Views.Settings settings() {
        return Views.Settings.from(repository.read().settings());
    }

    public Views.Settings updateSettings(Requests.Settings request) {
        BankingSettings settings = new BankingSettings(Money.parse(request.savingsMinimum(), true),
            Money.parse(request.checkingMinimum(), true), Money.parse(request.savingsAnnualRate(), true),
            Money.parse(request.transactionLimit(), false), request.organizationName());
        return repository.update(ledger -> {
            ledger.settings(settings);
            return Views.Settings.from(settings);
        });
    }

    static Transaction post(Ledger ledger, BankAccount account, TransactionType type, BigDecimal amount, String note,
            Instant at, String transferReference, YearMonth month) {
        BigDecimal before = account.balance();
        boolean debit = type == TransactionType.WITHDRAWAL || type == TransactionType.TRANSFER_OUT;
        if (debit) {
            account.withdraw(amount, ledger.settings(), at);
        } else {
            account.deposit(amount, at);
        }
        return ledger.record(account, type, before, debit ? ZERO : amount, debit ? amount : ZERO,
            note, at, transferReference, month);
    }

    private Views.Interest interest(Ledger ledger, BankAccount account, Instant at) {
        YearMonth month = YearMonth.from(at.atZone(ZoneOffset.UTC));
        BigDecimal amount = account.calculateInterest(account.balance(), ledger.settings());
        String reason = null;
        if (account.status() != AccountStatus.ACTIVE) {
            reason = "Interest is available only for active savings accounts.";
        } else if (credited(ledger, account, month)) {
            reason = "Interest has already been credited this month.";
        } else if (amount.signum() == 0) {
            reason = "This account does not have a positive eligible interest amount.";
        }
        return new Views.Interest(account.id(), month, decimal(account.balance()),
            decimal(account.annualRate(ledger.settings())), decimal(reason == null ? amount : ZERO), reason == null, reason);
    }

    private static boolean credited(Ledger ledger, BankAccount account, YearMonth month) {
        return ledger.transactions().stream().anyMatch(row -> row.accountId().equals(account.id()) && month.equals(row.interestMonth()));
    }

    private Views.Receipt receipt(Ledger ledger, TransferRecord record) {
        Transaction debit = ledger.transaction(record.debitId());
        Transaction credit = ledger.transaction(record.creditId());
        return new Views.Receipt(Views.Entry.from(debit), Views.Entry.from(credit), debit.transferReference());
    }

    private Views.Account accountView(BankAccount account, Ledger ledger) {
        return Views.Account.from(account.snapshot(), ledger.settings());
    }

    private Instant time(Ledger ledger) {
        return ledger.effectiveTime(clock.instant());
    }

    private static String description(String value) {
        return value == null ? "" : value.strip();
    }
}
