# BankFlow

BankFlow is a local banking operations simulation for CodeNova Java Programming Internship, Batch 02, Task 2. It uses fictional accounts and INR demonstration balances. It does not handle real money.

![BankFlow desktop overview](docs/screenshots/overview.png)

Operators can open and manage savings and checking accounts, deposit and withdraw funds, post internal transfers, credit savings interest, and export or print account statements. The dashboard and transaction ledger read from the same persisted banking records.

The backend targets Java 17 and uses Spring Boot, Maven, Jakarta Validation, Java Time, BigDecimal, Java NIO, and Jackson. The frontend uses React, TypeScript, Vite, React Router, Tailwind CSS, and Lucide.

## Run locally on Windows

Install Java 17 or 21, Maven 3.9+, Node.js 24.15+ from the Node 24 LTS line, and npm. From the project root, open two PowerShell windows.

```powershell
cd backend
mvn.cmd spring-boot:run
```

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

- Frontend at [localhost:5174](http://localhost:5174)
- Backend at [localhost:8081](http://localhost:8081) with [health at /api/health](http://localhost:8081/api/health)

Vite proxies `/api` to the loopback backend. On first start, the included generator creates 18 fictional accounts and reconciled ledger history in `backend/data/`. Set `$env:BANKFLOW_SEED = 'false'` before starting an empty store. Existing stores are retained.

Once the backend JAR is built with `mvn.cmd package` and frontend dependencies are installed, the local launcher can start missing services or reuse healthy ones. It runs a copy of the JAR from the ignored `.bankflow.local` directory so Maven can rebuild `backend/target` while BankFlow is running. Restart the backend to load a new build. Run the launcher from the project root.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts/start-local.ps1
```

Stop foreground services with `Ctrl+C` in their own terminals. For services started by the launcher, check the current listening PIDs with the following command, verify the processes belong to BankFlow, and stop those PIDs with `Stop-Process -Id`.

```powershell
netstat.exe -ano -p TCP | Select-String ':(8081|5174)\s' | Select-String 'LISTENING'
```

If another backend startup reports that the banking store is locked, check the health endpoint and reuse the running BankFlow process if it is healthy. The lock file can remain after shutdown. The operating system releases the exclusive lock when the owning process closes its channel or exits.

## Banking rules

| Operation | Validation |
| --- | --- |
| Open an account | Valid contact information, unique generated fictional account number, opening deposit at or above the applicable minimum. An opening ledger entry is always recorded. |
| Deposit, withdraw, or transfer | Active accounts, positive amount, up to two decimal places, and a configurable single-transaction limit. Withdrawals and transfer debits require sufficient funds and the remaining minimum balance. Transfers require distinct accounts. |
| Close an account | A zero-balance account can close directly. An active account can pay out its full remaining balance and close in a single commit with explicit confirmation. Closed accounts retain their ledger history. |
| Savings interest | Eligible balance × annual rate ÷ 12, rounded to two decimals with HALF_UP. A positive credit can post once per active savings account per UTC calendar month. Checking earns zero and has no overdraft. |
| Statements | Inclusive UTC dates. Transactions are sorted by timestamp and persistent sequence. The opening balance comes from the preceding ledger entry and the closing balance reflects the chosen period. CSV protects spreadsheet text cells from formula injection. |

Default demonstration policies include a ₹500 savings minimum, a ₹1,000 checking minimum, 4% annual savings interest, and a ₹10,00,000 external single-transaction limit. Settings changes apply to subsequent operations and leave posted ledger entries intact. Dashboard deposits include account openings, withdrawals include closing payouts, internal transfers are counted once in their own total, and interest is excluded from external cash flows.

## Architecture and storage

```mermaid
flowchart LR
  React[React and TypeScript] --> REST[Spring REST controllers]
  REST --> Services[Banking service and queries]
  Services --> Domain[Accounts and immutable transaction records]
  Services --> Repo[Banking repository]
  Repo --> JSON[Versioned JSON snapshot]
```

```mermaid
classDiagram
  BankAccount <|-- SavingsAccount
  BankAccount <|-- CheckingAccount
  BankAccount : -BigDecimal balance
  BankAccount : +deposit()
  BankAccount : +withdraw()
  BankAccount : +validateWithdrawal()*
  BankAccount : +calculateInterest()*
  Ledger --> BankAccount
  Ledger --> Transaction
```

A transfer takes a write lock, stages its debit and credit on an isolated copy, and reconciles the ledger before writing. The service flushes a temporary file and atomically replaces the committed snapshot with both account balances, both entries, and the idempotency record. An identical retry returns the original receipt, including after restart. The file repository holds an exclusive process lock and preserves the existing snapshot on failed or unsupported atomic moves. See [architecture and REST API](docs/architecture.md).

## Tests and artifacts

```powershell
cd backend
mvn.cmd clean verify
cd ../frontend
npm.cmd ci
npm.cmd test
npm.cmd run build
cd ..
powershell.exe -NoProfile -ExecutionPolicy Bypass -File docs/verify.ps1
```

Verification recorded **31 backend tests and 9 frontend tests passing**, successful production artifacts, and a browser walkthrough with an isolated store. Use the clean Maven build to discard generated classes from earlier builds. If BankFlow is running from the JAR in `backend/target`, stop that instance before cleaning or build from a separate checkout. See the [verification report and CodeNova checklist](docs/verification.md), [screenshots](docs/screenshots/), and [exported sample statement CSV](sample-data/sample-account-statement.csv).

## Scope and limitations

BankFlow has no database, payment integrations, or authentication. Each write serializes and reconciles the full ledger, so use a small local dataset on a filesystem that supports atomic replacement. The JSON is unencrypted and the implementation does not guarantee recovery from every filesystem or power failure. Keep the application local.
