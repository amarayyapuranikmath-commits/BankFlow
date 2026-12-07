# BankFlow architecture

Spring controllers validate request DTOs and delegate to `BankingService` for writes or `BankingQueries` for reads. DTOs represent monetary amounts as decimal strings. The private account balance is changed by domain operations. The frontend requests an authoritative operation preview and uses the committed receipt to render success.

## File storage and concurrency

```mermaid
sequenceDiagram
  participant API as Transfer service
  participant Repo as File repository
  participant Disk as Local filesystem
  API->>Repo: Acquire write lock and create candidate ledger
  API->>Repo: Validate accounts, limits and retry key
  API->>Repo: Stage debit, credit, and idempotency record
  Repo->>Repo: Reconcile candidate ledger
  Repo->>Disk: Write and force temporary snapshot
  Repo->>Disk: Atomically replace committed snapshot
  Repo-->>API: Publish snapshot and return receipt
```

The stored JSON includes the schema version, account snapshots, settings, transaction sequence, ledger and transfer keys. An explicit enum switch reconstructs the two account subclasses. The process holds the operating-system file lock for the lifetime of the repository. A process-local read/write lock serializes commits and serves immutable snapshots to queries. The repository validates chronology and sequence, reconciles running balances, verifies transfer pairs, and rejects duplicate monthly interest records before accepting a snapshot.

The service leaves a corrupted committed file in place and refuses startup. A valid committed file takes precedence over a leftover temporary file. If there is only a temporary first write, startup stops for manual recovery. The implementation requests `ATOMIC_MOVE` and fails if the filesystem cannot do it. Store the directory on a local filesystem with atomic replacement support and back it up while the service is stopped. Flushing the candidate file does not provide database-grade crash recovery or protection against external edits.

## REST surface

All routes below are relative to `/api`. Pagination is zero-based and supports sizes 1–100. Date filters use inclusive UTC calendar dates in ISO format.

| Method and path | Purpose |
| --- | --- |
| GET `/health` | Service health |
| GET `/dashboard` | Counts, combined balance, period cash flows and recent history. Optional `start` and `end`. |
| GET, POST `/accounts` | Directory and creation. Directory accepts `search`, `type`, `status`, `sort`, `page`, and `size`. Sorts are `newest`, `oldest`, `name`, and `balance`. |
| GET, PUT `/accounts/{id}` | Retrieve the account or edit contact details |
| PATCH `/accounts/{id}/status` | Activate or deactivate an open account |
| POST `/accounts/{id}/close` | Close an eligible account. Explicitly pass `withdrawRemaining: true` to pay out a funded active account. |
| POST `/operations/quote` | Validate an uncommitted operation and calculate its expected balances |
| POST `/operations/deposit`, `/operations/withdraw` | Post a positive decimal-string amount to an account |
| POST `/operations/transfer` | Transfer between two accounts. Send `sourceId`, `destinationId`, `amount`, optional `description`, and a unique `Idempotency-Key` header. |
| GET `/transactions`, `/accounts/{id}/transactions` | Filter ledger by `type`, `start`, `end`, `search`, `sort`, `page`, and `size`. Global search also accepts `account`. Sorts are `newest` and `oldest`. |
| GET `/transactions/{id}` | Retrieve a single immutable ledger entry |
| GET `/accounts/{id}/statement`, `/accounts/{id}/statement/export` | Query a statement by `start` and `end`. Export accepts `format=csv` or `format=txt`. |
| POST `/interest/preview`, `/interest/credit` | Preview or credit interest for an `accountId` |
| GET, PUT `/settings` | Read or update demonstration banking policy |

Typical rejection responses carry `code`, `message`, `fields`, and `timestamp`. A key already committed to a different transfer returns HTTP 409. An uncommitted transfer never publishes a partial debit, credit, or key. The frontend keeps an unresolved transfer's request and key in the current tab's session storage for a retry after reload. The committed retry record lives on the backend.
