package com.bankflow.repository.file;

import com.bankflow.dto.Requests;
import com.bankflow.dto.Views;
import com.bankflow.enums.*;
import com.bankflow.exception.*;
import com.bankflow.model.*;
import com.bankflow.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BankingTests {
    @TempDir Path directory;
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final Instant at = Instant.parse("2026-01-15T09:00:00Z");
    private final Clock clock = mock(Clock.class);
    private FileBankingRepository store;
    private BankingService banking;
    private BankingQueries queries;
    private UUID savings;
    private UUID checking;

    @BeforeEach
    void start() {
        when(clock.instant()).thenReturn(at);
        when(clock.withZone(ZoneOffset.UTC)).thenReturn(clock);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        openStore();
        savings = create(AccountType.SAVINGS, "12000.00");
        checking = create(AccountType.CHECKING, "5000.00");
    }

    @AfterEach
    void close() {
        store.close();
    }

    private void openStore() {
        store = new FileBankingRepository(mapper, directory, BankingState::empty);
        banking = new BankingService(store, clock);
        queries = new BankingQueries(store, clock);
    }

    private UUID create(AccountType type, String amount) {
        return banking.create(new Requests.AccountCreate("Demo Holder", "holder@example.invalid",
            "000-555-0001", type, amount)).id();
    }

    private Views.Entry post(UUID id, String amount, boolean deposit) {
        return banking.operate(new Requests.Operation(id, amount, "Test entry"), deposit);
    }

    private Requests.Transfer transfer(UUID sender, UUID receiver, String amount) {
        return new Requests.Transfer(sender, receiver, amount, "Test transfer");
    }

    @Test
    void firstRunAndOpeningDepositReconcile() throws Exception {
        assertTrue(Files.isRegularFile(directory.resolve("banking-state.json")));
        assertEquals(2, store.read().transactions().size());
        assertEquals(TransactionType.OPENING_DEPOSIT, store.read().transactions().get(0).type());
        assertEquals(new BigDecimal("12000.00"), store.read().transactions().get(0).credit());
        assertThrows(MinimumBalanceViolationException.class, () -> create(AccountType.SAVINGS, "499.99"));
        assertThrows(MinimumBalanceViolationException.class, () -> create(AccountType.CHECKING, "999.99"));
        store.read().verify();
    }

    @Test
    void modelsApplyPolymorphicRulesAndEncapsulateBalances() {
        BankAccount first = store.read().accounts().get(0).restore();
        BankAccount second = store.read().accounts().get(1).restore();
        assertInstanceOf(SavingsAccount.class, first);
        assertInstanceOf(CheckingAccount.class, second);
        assertEquals(new BigDecimal("40.00"), first.calculateInterest(first.balance(), BankingSettings.defaults()));
        assertEquals(new BigDecimal("0.00"), second.calculateInterest(second.balance(), BankingSettings.defaults()));
        assertThrows(NoSuchMethodException.class, () -> BankAccount.class.getMethod("setBalance", BigDecimal.class));
        first.deposit(new BigDecimal("25.00"), at);
        assertEquals("12000.00", queries.account(savings).balance());
        assertThrows(MinimumBalanceViolationException.class, () -> post(checking, "4000.01", false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-3", "0", "NaN", "1e4", "0.001", "1.000", "1000000.01"})
    void invalidAmountsDoNotModifyState(String amount) {
        BankingState before = store.read();
        assertThrows(InvalidAmountException.class, () -> post(savings, amount, true));
        assertThrows(InvalidAmountException.class, () -> post(savings, amount, false));
        assertEquals(before, store.read());
    }

    @Test
    void verifiesDepositAndWithdrawalHistory() {
        assertEquals("12001.10", post(savings, "1.10", true).balanceAfter());
        Views.Entry debit = post(savings, "5.09", false);
        assertEquals("11996.01", debit.balanceAfter());
        assertEquals("5.09", debit.debit());
        assertEquals("12001.10", debit.balanceBefore());
        assertThrows(AccountNotFoundException.class, () -> post(UUID.randomUUID(), "10", true));
        assertThrows(InsufficientFundsException.class, () -> post(savings, "12000", false));
        assertThrows(MinimumBalanceViolationException.class, () -> post(savings, "11500", false));
        banking.status(savings, AccountStatus.INACTIVE);
        assertThrows(InactiveAccountException.class, () -> post(savings, "1", true));
        assertThrows(InactiveAccountException.class, () -> post(savings, "1", false));
        assertEquals("11996.01", queries.account(savings).balance());
    }

    @Test
    void transferCommitsAndReplaysAfterRestartWithExactDecimals() {
        Requests.Transfer request = transfer(savings, checking, "2000.01");
        Views.Receipt receipt = banking.transfer("test-transfer-1", request);
        assertEquals("9999.99", queries.account(savings).balance());
        assertEquals("7000.01", queries.account(checking).balance());
        assertEquals(new BigDecimal("17000.00"), new BigDecimal(receipt.debit().balanceAfter())
            .add(new BigDecimal(receipt.credit().balanceAfter())));
        assertEquals(receipt.debit().transferReference(), receipt.credit().transferReference());
        assertNotEquals(receipt.debit().reference(), receipt.credit().reference());
        banking.edit(savings, new Requests.AccountEdit("Updated Holder", "updated@example.invalid", "000-555-0002"));
        store.close();
        openStore();
        assertInstanceOf(SavingsAccount.class, store.read().accounts().get(0).restore());
        assertInstanceOf(CheckingAccount.class, store.read().accounts().get(1).restore());
        assertEquals(receipt, banking.transfer("test-transfer-1", request));
        assertThrows(IdempotencyConflictException.class,
            () -> banking.transfer("test-transfer-1", transfer(savings, checking, "2000")));
        assertEquals(4, store.read().transactions().size());
        assertEquals(new BigDecimal("9999.99"), store.read().accounts().get(0).balance());
    }

    @Test
    void transferValidationPrecedesEveryWrite() {
        BankingState before = store.read();
        assertThrows(InvalidTransferException.class, () -> banking.transfer("transfer-self", transfer(savings, savings, "1")));
        assertThrows(AccountNotFoundException.class, () -> banking.transfer("transfer-missing", transfer(savings, UUID.randomUUID(), "1")));
        assertThrows(InsufficientFundsException.class, () -> banking.transfer("transfer-funds", transfer(savings, checking, "12001")));
        assertThrows(MinimumBalanceViolationException.class, () -> banking.transfer("transfer-minimum", transfer(savings, checking, "11501")));
        assertEquals(before, store.read());
        banking.status(savings, AccountStatus.INACTIVE);
        assertThrows(InactiveAccountException.class, () -> banking.transfer("transfer-status", transfer(savings, checking, "1")));
        assertThrows(InactiveAccountException.class, () -> banking.transfer("transfer-status", transfer(checking, savings, "1")));
        assertEquals(2, store.read().transactions().size());
    }

    @Test
    void concurrentTransfersCannotOverspend() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch gate = new CountDownLatch(1);
            List<Future<Boolean>> attempts = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                String key = "concurrent-" + i;
                attempts.add(pool.submit(() -> {
                    gate.await();
                    try {
                        banking.transfer(key, transfer(savings, checking, "1000.00"));
                        return true;
                    } catch (InsufficientFundsException | MinimumBalanceViolationException expected) {
                        return false;
                    }
                }));
            }
            gate.countDown();
            int successes = 0;
            for (Future<Boolean> attempt : attempts) {
                if (attempt.get(20, TimeUnit.SECONDS)) successes++;
            }
            assertEquals(11, successes);
            assertEquals("1000.00", queries.account(savings).balance());
            assertEquals("16000.00", queries.account(checking).balance());
            assertEquals(24, store.read().transactions().size());
            store.read().verify();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentSameKeyOnlyPostsOnce() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Views.Receipt> task = () -> banking.transfer("concurrent-replay", transfer(savings, checking, "1000"));
            Future<Views.Receipt> first = pool.submit(task);
            Future<Views.Receipt> second = pool.submit(task);
            assertEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            assertEquals(4, store.read().transactions().size());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void atomicReplaceFailureDiscardsBalancesHistoryAndRetryKey() throws Exception {
        Path file = directory.resolve("banking-state.json");
        byte[] committed = Files.readAllBytes(file);
        BankingState before = store.read();
        store.close();
        FileBankingRepository.Committer move = mock(FileBankingRepository.Committer.class);
        doThrow(new AtomicMoveNotSupportedException("candidate", "committed", "simulated")).when(move).replace(any(), any());
        store = new FileBankingRepository(mapper, directory, BankingState::empty, move);
        banking = new BankingService(store, clock);
        assertThrows(DataPersistenceException.class,
            () -> banking.transfer("failed-transfer", transfer(savings, checking, "2000")));
        verify(move).replace(any(), any());
        assertEquals(before, store.read());
        assertArrayEquals(committed, Files.readAllBytes(file));
        assertFalse(Files.exists(directory.resolve("banking-state.tmp")));
        store.close();
        openStore();
        assertEquals(before, store.read());
        assertNotNull(banking.transfer("failed-transfer", transfer(savings, checking, "2000")));
    }

    @Test
    void accessDeniedAtCommitPreservesSnapshot() throws Exception {
        BankingState before = store.read();
        store.close();
        store = new FileBankingRepository(mapper, directory, BankingState::empty,
            (temp, target) -> { throw new AccessDeniedException(target.toString()); });
        banking = new BankingService(store, clock);
        DataPersistenceException failure = assertThrows(DataPersistenceException.class, () -> post(savings, "10", true));
        assertFalse(failure.getMessage().contains(directory.toString()));
        assertEquals(before, store.read());
    }

    @Test
    void lockedStoreAndInterruptedWritePreserveCommittedState() throws Exception {
        assertThrows(DataPersistenceException.class, () -> new FileBankingRepository(mapper, directory, BankingState::empty));
        BankingState before = store.read();
        store.close();
        Path candidate = directory.resolve("banking-state.tmp");
        Files.writeString(candidate, "{ unfinished");
        openStore();
        assertEquals(before, store.read());
        assertFalse(Files.exists(candidate));
    }

    @Test
    void closedRepositoryCannotWriteAfterNewOwnerAcquiresLock() throws Exception {
        FileBankingRepository previous = store;
        BankingService previousService = banking;
        previous.close();
        openStore();
        post(savings, "25.00", true);
        BankingState current = store.read();
        Path snapshot = directory.resolve("banking-state.json");
        byte[] committed = Files.readAllBytes(snapshot);

        assertThrows(DataPersistenceException.class, previous::read);
        assertThrows(DataPersistenceException.class, () -> previousService.transfer(
            "closed-repository-transfer", transfer(savings, checking, "25.00")));
        assertEquals(current, store.read());
        assertArrayEquals(committed, Files.readAllBytes(snapshot));

        store.close();
        openStore();
        assertEquals(current, store.read());
    }

    @Test
    void updateCannotCommitIfItsCallbackClosesTheRepository() throws Exception {
        FileBankingRepository previous = store;
        Path snapshot = directory.resolve("banking-state.json");

        assertThrows(DataPersistenceException.class, () -> previous.update(candidate -> {
            candidate.settings(new BankingSettings(new BigDecimal("700.00"), new BigDecimal("1000.00"),
                new BigDecimal("4.00"), new BigDecimal("1000000.00"), "Uncommitted policy"));
            previous.close();
            openStore();
            post(savings, "25.00", true);
            return null;
        }));

        byte[] committed = Files.readAllBytes(snapshot);
        store.close();
        openStore();
        assertEquals(BankingSettings.defaults(), store.read().settings());
        assertEquals("12025.00", queries.account(savings).balance());
        assertEquals(3, store.read().transactions().size());
        assertArrayEquals(committed, Files.readAllBytes(snapshot));
    }

    @Test
    void malformedStateIsNeverOverwritten() throws Exception {
        store.close();
        Path file = directory.resolve("banking-state.json");
        String malformed = "{ unfinished";
        Files.writeString(file, malformed);
        assertThrows(DataPersistenceException.class, this::openStore);
        assertEquals(malformed, Files.readString(file));
    }

    @Test
    void unreconciledStateAndOrphanFirstSnapshotArePreserved() throws Exception {
        store.close();
        Path file = directory.resolve("banking-state.json");
        String malformed = Files.readString(file).replaceFirst("12000\\.00", "12001.00");
        Files.writeString(file, malformed);
        assertThrows(DataPersistenceException.class, this::openStore);
        assertEquals(malformed, Files.readString(file));
        Path other = Files.createDirectory(directory.resolve("other"));
        Path orphan = Files.writeString(other.resolve("banking-state.tmp"), "unfinished first write");
        assertThrows(DataPersistenceException.class, () -> new FileBankingRepository(mapper, other, BankingState::empty));
        assertEquals("unfinished first write", Files.readString(orphan));
        assertFalse(Files.exists(other.resolve("banking-state.json")));
    }

    @Test
    void historicalStatementBalancesAndSameTimeOrderingAreExact() {
        when(clock.instant()).thenReturn(at.plus(1, java.time.temporal.ChronoUnit.DAYS));
        Views.Entry deposit = banking.operate(new Requests.Operation(savings, "30.05", "=2+2,\"note\""), true);
        Views.Entry withdraw = post(savings, "20.01", false);
        when(clock.instant()).thenReturn(at.plus(2, java.time.temporal.ChronoUnit.DAYS));
        post(savings, "99", true);
        LocalDate day = LocalDate.parse("2026-01-16");
        Views.Statement statement = queries.statement(savings, day, day);
        assertEquals(List.of(deposit, withdraw), statement.transactions());
        assertEquals(deposit.occurredAt(), withdraw.occurredAt());
        assertTrue(deposit.sequence() < withdraw.sequence());
        assertEquals("12000.00", statement.openingBalance());
        assertEquals("12010.04", statement.closingBalance());
        assertEquals("30.05", statement.credits());
        assertEquals("20.01", statement.debits());
        assertEquals("12030.05", statement.transactions().get(0).balanceAfter());
        assertEquals("12109.04", queries.account(savings).balance());
        assertTrue(StatementExport.csv(statement).contains("\"'=2+2,\"\"note\"\"\""));
        assertTrue(StatementExport.csv(statement).contains("\"Closing balance\",\"12010.04\""));
        assertTrue(StatementExport.text(statement).contains("Closing       12010.04"));
        assertEquals(List.of(withdraw, deposit), queries.transactions(savings, null, day, day, "", "newest", 0, 20).items());
        assertThrows(BankingException.class, () -> queries.statement(savings, day, day.minusDays(1)));
    }

    @Test
    void interestPostsOncePerUtcMonthAndChecksEligibility() {
        assertEquals("40.00", banking.previewInterest(savings).amount());
        assertEquals("0.00", banking.previewInterest(checking).amount());
        assertThrows(BankingException.class, () -> banking.creditInterest(checking));
        Views.Entry entry = banking.creditInterest(savings);
        assertEquals("12040.00", entry.balanceAfter());
        assertEquals(TransactionType.INTEREST_CREDIT, entry.type());
        assertEquals(YearMonth.of(2026, 1), entry.interestMonth());
        assertThrows(DuplicateInterestCreditException.class, () -> banking.creditInterest(savings));
        banking.status(savings, AccountStatus.INACTIVE);
        assertThrows(InactiveAccountException.class, () -> banking.creditInterest(savings));
        banking.status(savings, AccountStatus.ACTIVE);
        when(clock.instant()).thenReturn(Instant.parse("2026-02-01T00:00:00Z"));
        assertEquals("40.13", banking.creditInterest(savings).credit());
    }

    @Test
    void accountClosureIsAtomicAndPreservesLedger() {
        assertThrows(BankingException.class, () -> banking.close(savings, false));
        Views.Closure closure = banking.close(savings, true);
        assertEquals(AccountStatus.CLOSED, closure.account().status());
        assertEquals("0.00", closure.account().balance());
        assertEquals("12000.00", closure.withdrawal().debit());
        assertEquals(TransactionType.CLOSING_WITHDRAWAL, closure.withdrawal().type());
        assertThrows(AccountClosedException.class, () -> banking.status(savings, AccountStatus.ACTIVE));
        assertThrows(AccountClosedException.class, () -> post(savings, "100", true));
        store.read().verify();
    }

    @Test
    void dashboardCountsExternalAndInternalFlowsOnce() {
        post(savings, "7", true);
        post(checking, "3.01", false);
        banking.transfer("dashboard-1", transfer(savings, checking, "700"));
        banking.creditInterest(savings);
        LocalDate day = LocalDate.parse("2026-01-15");
        Views.Dashboard dashboard = queries.dashboard(day, day);
        assertEquals("17007.00", dashboard.deposits());
        assertEquals("3.01", dashboard.withdrawals());
        assertEquals("700.00", dashboard.transfers());
        assertEquals(2, dashboard.activeAccounts());
        assertEquals(1, dashboard.checkingAccounts());
        assertEquals(1, dashboard.activity().size());
    }

    @Test
    void seedReconcilesAcrossCalendarBoundaries() {
        for (String moment : List.of("2026-01-01T00:00:00Z", "2026-02-28T09:00:00Z", "2026-12-07T08:00:00Z")) {
            BankingState demo = DemoData.create(Instant.parse(moment));
            assertEquals(18, demo.accounts().size());
            assertTrue(demo.transactions().size() > 70);
            demo.verify();
        }
    }

    @Test
    void policySettingsPersistAndOnlyAffectFutureOperations() {
        Views.Settings policy = banking.updateSettings(new Requests.Settings("600", "1000", "5.55", "9000", "Example Office"));
        assertEquals("5.55", policy.savingsAnnualRate());
        assertEquals("12000.00", store.read().transactions().get(0).credit().toPlainString());
        assertThrows(MinimumBalanceViolationException.class, () -> create(AccountType.SAVINGS, "599"));
        assertThrows(InvalidAmountException.class, () -> post(checking, "9000.01", true));
        store.close();
        openStore();
        assertEquals(policy, banking.settings());
    }
}
