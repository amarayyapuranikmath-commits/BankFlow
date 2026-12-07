# BankFlow final verification

Reviewed on Windows on 7 December 2026 with Microsoft OpenJDK 21.0.13, Maven 3.9.9, Node.js 24.15.0, npm 11.12.1, Git 2.56.0, and Chromium 158. The Java build targeted release 17. All write tests used isolated stores.

## CodeNova Java Programming Internship · Batch 02 · Task 2

| Requirement | Implementation | Verification |
| --- | --- | --- |
| SavingsAccount and CheckingAccount | Concrete subclasses of `BankAccount` reconstructed from typed snapshots | `modelsApplyPolymorphicRulesAndEncapsulateBalances` and restart tests |
| Account-specific interest and minimum balances | Each subtype supplies its own policy. Monthly savings credits are rounded with HALF_UP. | Checking minimum rejection, savings interest credit, duplicate month rejection, and zero checking interest |
| Java encapsulation and object-oriented design | Private balance and controlled account operations, with abstract rules supplied by the subclasses | The model test checks that no public balance setter exists and that a detached account mutation leaves the persisted store unchanged |
| Deposit and withdrawal operations | `BankingService.operate` posts validated entries through the file repository | HTTP and browser postings, exact balance assertions, and `verifiesDepositAndWithdrawalHistory` |
| Inter-account transfers | `BankingService.transfer` posts matching debit and credit entries with one transfer reference | Browser transfer, HTTP restart verification, and concurrent transfer tests |
| Accurate BigDecimal financial calculations | `Money`, account models and ledger use exact decimal amounts. API monetary fields are decimal strings. | Fractional-value tests, conservation of the combined balance, and exact CSV and statement totals |
| Balance validation | Available funds, minimum balance, active status, positive amount, precision and configured limit checks | Invalid amount cases, minimum balance and insufficient funds rejections, and same-account rejection |
| InsufficientFundsException and AccountNotFoundException | Account rules and ledger lookup raise the named exceptions | `transferValidationPrecedesEveryWrite`, `verifiesDepositAndWithdrawalHistory`, and `missingAccountReturnsReadableError` |
| Graceful custom exception handling | `ApiExceptionHandler` maps validation and business failures to structured REST responses | MockMvc error responses, browser validation, HTTP 422 overspend rejection followed by successful reads |
| Atomic deduction and addition | File repository reconciles an isolated candidate, flushes it and performs one atomic replacement | Injected atomic replacement and access-denied failures, unchanged disk state, matched transfer references, and racing transfers |
| Detailed chronological transaction history | Immutable ledger entries with a persistent sequence to order identical timestamps | Chronology tests, ledger filtering, running balances, and unchanged history after restart |
| CSV or formatted text statement export | `BankingQueries.statement` reconciles the selected period and `StatementExport` produces CSV and text | Both downloads, historical opening and closing balance tests, and CSV quote and formula escaping checks |
| Separation of domain, services, repositories and controllers | Java packages `model`, `service`, `repository`, and `controller` | Source review, dedicated domain and persistence tests, and separate controller tests |
| Sample exported statement | CSV captured directly from the isolated Spring Boot export endpoint | [Sample statement](../sample-data/sample-account-statement.csv), with four rows and INR 8,500.00 closing balance |
| README documents validation and testing | Banking rules, commands and verification links | [README](../README.md), followed from a clean copy |

Test source covers [banking and persistence](../backend/src/test/java/com/bankflow/repository/file/BankingTests.java), [REST controllers](../backend/src/test/java/com/bankflow/controller/BankingControllerTests.java), and [frontend workflows](../frontend/src/test/workflows.test.tsx). The [fictional dataset generator](../backend/src/main/java/com/bankflow/service/DemoData.java) reconciles all seed accounts from ledger entries.

## Executed checks

| Check | Actual result |
| --- | --- |
| Backend automated suite | The final standard Windows Maven run passed all 31 tests, including 27 banking and persistence cases and 4 REST controller cases. No failures, errors or skipped tests. |
| Frontend automated suite | 9 passed. Included ambiguous HTTP 408 and 503 transfer responses, with the same persisted key used after reload. |
| Production builds | The final standard Windows Maven run completed Spring Boot JAR packaging. TypeScript compilation and the Vite production build also passed during the pre-submission review. |
| Atomic transfers | One successful transfer posted both sides with a shared reference and conserved the combined balance. Two injected storage failures preserved the prior snapshot. Rejected and duplicate requests produced no extra ledger entries. |
| Concurrent transfers | 20 callers attempted INR 1,000 transfers from the same account. Exactly 11 succeeded and 9 were rejected. The two accounts ended at INR 1,000 and INR 16,000 with 22 transfer entries. Two callers with one retry key posted only one pair. |
| Restart and process locking | A second JVM failed to open the active review store and left its hash unchanged. A process restart preserved the account balances, ledger, statement totals and replay receipt. A separate graceful Spring shutdown test released the OS lock and reopened the same snapshot with identical bytes. |
| Statement reconciliation | Opening INR 0.00 + credits INR 11,000.00 − debits INR 2,500.00 = closing INR 8,500.00. |
| Browser end to end | Chromium passed account creation, editing, activation, deactivation and closure, deposits and withdrawals, invalid and negative amounts, minimum and available funds, same-account rejection, transfer replay, dashboard calculations, filters, empty results, interest, settings, both downloads, and PDF rendering for receipts and statements. Desktop and 393 px mobile navigation were checked. |
| Clean-directory portability | Copied only submission-eligible files to a separate Windows directory with spaces and no Git metadata or runtime data. Installed the locked frontend dependencies from cache and built fresh outputs. Started both the packaged backend and Maven's `spring-boot:run` after the release-17 compile workaround. |
| Live connectivity | The existing [frontend](http://localhost:5174) reached the [backend](http://localhost:8081/api/health) through Vite. Approved-origin writes reached validation, and the review did not post to the live ledger. |

The isolated browser run used separate ports and a test-only proxy with the approved local origin. The shipping Vite proxy and CORS settings were verified separately at the published loopback URLs.

## Review fixes

- A closed repository now rejects access through a stale reference after another instance acquires the storage lock.
- The transfer form retains its retry key for ambiguous HTTP failures. Only a recognized application rejection allows the form to discard the pending request.
- The dashboard reporting-period selector stays mounted and focused while results load.
- The PowerShell workflow checks for occupied ports and verifies the exclusive lock with a separate JVM. Private-key formats and standard SSH private-key names are covered by the ignore rules.

## Repository shutdown follow-up

A Windows `mvn.cmd verify` run reported one failure at the stale repository's read assertion. Bytecode inspection showed that an earlier sandbox verification had left an old `FileBankingRepository.class` in `target/test-classes`. It had no shutdown guard, and Surefire puts that directory ahead of `target/classes`. The 67 shadowing application classes were removed from the generated test output. The project now documents `mvn.cmd clean verify` for a clean build.

The repository retains the acquired `FileLock`, marks itself closed before releasing the channel, and checks lock ownership both before a write begins and after its callback returns. The original regression still requires both stale reads and stale writes to fail. It also checks the committed file byte for byte. A second regression verifies that closing inside a write callback and handing the store to a new owner cannot commit the old candidate.

Clean Java 17-targeted compilation into separate application and test outputs, followed by Maven's full `verify` lifecycle, passed all 31 backend tests and packaged the executable JAR. This run included the two shutdown regressions, injected atomic-commit failures, concurrent transfers, and transfer replay after restart. The sandbox limited the JDK archive lookup during a standard clean Maven compile, so the JDK compiler API performed the clean compile before Maven ran. The project owner subsequently confirmed a successful standard Maven run in regular Windows PowerShell.

The rebuilt JAR passed the separate-JVM lock test and the HTTP restart workflow. The restarted process preserved both balances, both histories, the statement totals, and the original transfer receipt. A separate Spring context shutdown released the OS lock and allowed the same snapshot to reopen byte for byte. The live BankFlow snapshot was unchanged.

## Windows JAR repackaging follow-up

The user's Windows run passed all 31 tests before Spring Boot failed to rename the JAR to its `.original` backup. The running BankFlow JVM had launched from `backend/target/bankflow-backend-1.0.0.jar`, and a Windows file-sharing probe confirmed that the JAR could not be renamed while that process held it. The failed build had already replaced the executable archive with the plain application JAR. A normal JVM shutdown was requested. Spring's shutdown hook logged a missing class from the overwritten archive, and the process exited. A probe then confirmed the JAR was renameable, the banking store lock was free, and the snapshot hash was unchanged.

The standard `mvn.cmd clean verify` attempt in the sandbox failed because Maven Clean's Windows real-path lookup for `backend/target` was denied. The old generated output was moved aside, Java 17-targeted classes were compiled into fresh application and test outputs, and Maven completed its full `verify` lifecycle. **31 tests passed with zero failures, errors, or skips.** Repackaging succeeded and produced an executable JAR with bundled dependencies. An isolated graceful shutdown and restart passed again.

The [local launcher](../scripts/start-local.ps1) now runs a copy from the ignored `.bankflow.local` directory. The restarted backend's copy matched the new JAR by SHA-256. The build artifact remained renameable while the backend held the banking storage lock. Chromium confirmed the dashboard, accounts, balances, and transaction history through Vite. The live snapshot remained byte-for-byte unchanged, and WORKLEDGER stayed running.

The project owner confirmed the final standard Maven build outside the sandbox completed Spring Boot repackaging with all 31 backend tests passing.

From the project root in regular Windows PowerShell, verify the standard build with:

```powershell
Set-Location backend
mvn.cmd clean verify
```

## Reproduce the HTTP workflow

After packaging the backend, run the following command from the project root.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File docs/verify.ps1
```

This creates a fresh store on port 18081, checks separate-process locking, posts and reconciles the savings and checking workflow, exports CSV and text, restarts Spring Boot, and replays the original transfer key. `-ExportPath` is optional and selects the output location for the CSV.

## Evidence

- [Dashboard](screenshots/overview.png), [account management](screenshots/accounts.png), [deposit receipt](screenshots/deposit.png), [transfer confirmation](screenshots/transfer-review.png), [transaction history](screenshots/transactions.png), and [account statement](screenshots/statement.png)
- [Mobile overview](screenshots/mobile-overview.png) and [mobile account directory](screenshots/mobile-accounts.png)
- Pre-submission captures of actual terminal output for [tests](screenshots/tests-terminal.png), [production builds](screenshots/build-terminal.png), and [PowerShell restart verification](screenshots/verification-terminal.png). The test capture predates the additional shutdown regression.

## Sandbox and repository status

The managed Windows sandbox denied Maven's Java archive file-manager real-path lookup during a clean standard compile and denied JUnit's automatic temp-directory cleanup. Isolated verification compiled the release-17 sources through the JDK compiler API and disabled JUnit's automatic temp-directory cleanup for that run. Dependency resolution used installed caches. The final standard Windows Maven build, reported by the project owner, completed without the sandbox workaround.

The submission scan covered 85 eligible files, including textual PNG metadata. It found no credential patterns, private keys, non-demo email addresses, or machine-specific absolute paths. Browser evidence and the sample CSV came from fictional stores. Ignore rules exclude build outputs, dependency directories, banking snapshots, local verification files, environment overrides, logs, key files, and IDE metadata.
