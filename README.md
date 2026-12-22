# FinLedger

**A ledger built around what fund operations care about: accurate balances, a complete audit trail, and reconciliation against external statements.**

FinLedger is a REST backend in **Java 21**, **Spring Boot** and **PostgreSQL**. It manages accounts, transactions, transfers and reversals, and reconciles a custodian's statement against its own books, flagging every break. It is built to stay correct under the conditions that cause real money errors: concurrent updates, client retries, server crashes mid-request and messy input files.

![CI](https://github.com/pkonto04/FinLedger/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-19-blue)
![Flyway](https://img.shields.io/badge/migrations-Flyway-red)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED)
![Tests](https://img.shields.io/badge/tests-83%20passing-success)
 
---

## Table of Contents

- [Highlights](#highlights)
- [Features](#features)
- [Tech Stack](#tech-stack)
- [Quick Start (Docker)](#quick-start-docker)
- [Authentication](#authentication)
- [Reconciliation](#reconciliation)
- [Architecture](#architecture)
- [Database Design](#database-design)
- [API Endpoints](#api-endpoints)
- [API Examples](#api-examples)
- [Running Without Docker](#running-without-docker)
- [Testing](#testing)
- [Key Design Decisions](#key-design-decisions)
- [Known Limitations](#known-limitations)
- [Roadmap](#roadmap)
- [Author](#author)

---

## Highlights

- **Reconciliation engine.** Upload a custodian statement (CSV) and FinLedger matches it line by line against the ledger, reporting matched items, amount mismatches, items missing from the ledger and items missing from the statement. Every run is saved with its items as an audit trail.
- **Concurrency-safe balances.** A test fires 10 simultaneous transfers at an account that can only afford 5. Before the fix, all 10 succeeded and €1,000 left an account holding €500. With optimistic locking and automatic retry, exactly 5 succeed and the books always balance.
- **Safe retries.** `POST /api/transfers` accepts an `Idempotency-Key`: money moves at most once per key, even across server crashes, thanks to a fencing token on each claim.
- **Immutable history.** Transfers are undone with compensating reversal entries, never by editing or deleting records.
- **Secure by default.** JWT authentication on every endpoint; users only ever see their own accounts, transfers and reconciliations.
- **Production-like testing.** All 83 tests run against a real PostgreSQL 19 container (Testcontainers), and the Flyway migrations are validated against the JPA entities on every run. GitHub Actions runs the suite on every push.

---

## Features

### Reconciliation
- Upload a statement for an account and period (`multipart/form-data`)
- Two-pass matching: by **reference** (transfer reference ID), then by **type + exact amount + value date within ±2 days** (settlement lag)
- Four outcomes per item: `MATCHED`, `AMOUNT_MISMATCH`, `MISSING_IN_LEDGER`, `MISSING_IN_STATEMENT`
- Net totals for both sides and the difference between them
- Strict CSV validation: every problem reported at once, each with its line number
- Saved runs that can be listed and re-opened later, exactly as they were

### Accounts and transactions
- Create and view your own accounts
- Credit and debit, with insufficient-funds checks
- Paginated, filterable history (`?page=0&size=20&type=DEBIT`), newest first
- Money is always `BigDecimal`

### Transfers and reversals
- Atomic transfers; both legs share a `transferReferenceId`
- Send from your own account to anyone's
- Optional `Idempotency-Key` header for safe retries
- `POST /api/transfers/{ref}/reversal` returns the money as a new, linked transfer. Only the sender can reverse, and only once.

### Security
- Register and log in to receive a signed JWT (HS256, 1-hour expiry)
- Every endpoint except login, registration and API docs requires a valid token
- Other users' data is reported as "not found" (404), never "forbidden" (403)
- Passwords stored as BCrypt hashes

### Reliability
- Optimistic locking (`@Version`) with automatic retry on conflicts
- Idempotency keys scoped per user, with stale-claim takeover and a 24-hour retention job
- One consistent JSON error format, including line-level `details` for invalid uploads

---

## Tech Stack

| Area | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1.1 (Spring Web MVC, Spring Data JPA, Spring Security) |
| Auth | OAuth2 Resource Server (Nimbus JWT), BCrypt |
| Persistence | Hibernate 7, PostgreSQL 19 |
| Migrations | Flyway |
| API Documentation | springdoc-openapi / Swagger UI |
| Testing | JUnit 5, Mockito, MockMvc, Spring Security Test, Testcontainers |
| Containers | Docker, Docker Compose |
| CI | GitHub Actions |
| Build | Maven (Maven Wrapper included) |
 
---

## Quick Start (Docker)

The only requirement is Docker.

```bash
git clone https://github.com/pkonto04/FinLedger.git
cd FinLedger
docker compose up --build
```

| Service | Address |
|---|---|
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| PostgreSQL | `localhost:5433` (user `postgres`, password `postgres`) |

PostgreSQL is exposed on **5433** so it does not clash with a locally installed PostgreSQL. Flyway creates the schema on first start.

```bash
docker compose up -d       # run in the background
docker compose down        # stop (data is kept)
docker compose down -v     # stop and wipe the database
```
 
---

## Authentication

1. **Register:** `POST /api/auth/register` with `{"username": "...", "password": "..."}` (password: 8–72 characters)
2. **Log in:** `POST /api/auth/login` returns `{"accessToken": "...", "tokenType": "Bearer", "expiresInSeconds": 3600}`
3. **Call the API** with `Authorization: Bearer <accessToken>`

In **Swagger UI**, log in via `/api/auth/login`, click **Authorize**, and paste the token.

The [`http/finledger.http`](http/finledger.http) request collection logs in once and reuses the token for every request (IntelliJ IDEA HTTP client).
 
---

## Reconciliation

A fund administrator receives statements from the custodian (the bank holding the cash) and must confirm every line agrees with the internal ledger. Anything that doesn't is a **break** to investigate.

### Statement format

```csv
external_id,value_date,type,amount,reference
CUST-1001,2026-12-01,CREDIT,1000.00,
CUST-1002,2026-12-03,DEBIT,300.00,7f3c2a10-5b8e-4c1d-9f2a-3e6d8b1c4a77
CUST-1003,2026-12-03,DEBIT,15.00,
```

- Columns are matched by name (any order, any case); `reference` is optional
- Dates are `YYYY-MM-DD`; amounts are plain positive numbers with at most 2 decimals
- Excel's UTF-8 byte-order mark and quoted fields are handled
- Each `external_id` must be unique within the file; at most 10,000 rows

A sample is included: [`http/sample-statement.csv`](http/sample-statement.csv).

### How matching works

| Pass | Rule | Result |
|---|---|---|
| 1. Reference | Statement `reference` equals a ledger `transferReferenceId` (same type) | `MATCHED`, or `AMOUNT_MISMATCH` if amounts differ |
| 2. Amount + date | Same type, **exact** amount, value date within ±2 days; closest date wins, ties broken deterministically | `MATCHED` |
| Leftovers | Statement lines with no partner / ledger entries with no partner | `MISSING_IN_LEDGER` / `MISSING_IN_STATEMENT` |

Pass 2 never pairs different amounts. A wrong match would hide a real problem, while a flagged break only costs a quick manual check.

### Example report (abridged)

```json
{
  "id": 12,
  "periodFrom": "2026-12-01",
  "periodTo": "2026-12-31",
  "clean": false,
  "matched": 2,
  "amountMismatches": 0,
  "missingInLedger": 1,
  "missingInStatement": 0,
  "statementNet": 685.00,
  "ledgerNet": 700.00,
  "netDifference": -15.00,
  "items": [
    {
      "status": "MISSING_IN_LEDGER",
      "method": "NONE",
      "statementLineNumber": 4,
      "statementExternalId": "CUST-1003",
      "statementAmount": 15.00,
      "difference": 15.00
    },
    { "status": "MATCHED", "method": "AMOUNT_AND_DATE", "...": "..." }
  ]
}
```

Breaks are listed first. An invalid file returns `400` with every problem:

```json
{
  "status": 400,
  "message": "Statement file is invalid",
  "details": [
    "line 2: value_date 'not-a-date' is not a valid date (expected YYYY-MM-DD)",
    "line 3: type 'REFUND' must be CREDIT or DEBIT",
    "line 3: amount 'abc' is not a number"
  ],
  "timestamp": "2026-12-21T15:00:00"
}
```
 
---

## Architecture

Layered: **Controller → Service → Repository**, with a non-transactional retry/idempotency layer in front of the transactional services, and a pure (framework-free) reconciliation engine.

```mermaid
flowchart TD
    Client["Client<br/>Swagger UI / .http file / curl"]
    SEC["Spring Security<br/>JWT validation"]
 
    subgraph API["Controllers"]
        AUC[AuthController]
        AC[AccountController]
        TC[TransactionController]
        TRC[TransferController]
        RC[ReconciliationController]
    end
 
    subgraph RELIABILITY["Retry & Idempotency (not transactional)"]
        OLR[OptimisticLockRetry]
        RTS[RetryingTransferService]
        ITS[IdempotentTransferService]
    end
 
    subgraph SERVICE["Services (@Transactional)"]
        AUS[AuthService]
        AS[AccountService]
        TS[TransactionService]
        TRS[TransferService]
        RS[ReconciliationService]
    end
 
    subgraph RECON["Reconciliation (plain Java)"]
        P[StatementCsvParser]
        E[ReconciliationEngine]
    end
 
    DB[("PostgreSQL<br/>schema managed by Flyway")]
 
    Client --> SEC --> API
    AUC --> AUS
    AC --> AS
    TC --> OLR --> TS
    TRC --> RTS --> TRS
    TRC --> ITS --> TRS
    RC --> RS
    RS --> P
    RS --> E
    SERVICE --> DB
    ITS --> DB
```

The retry layer is deliberately **not** `@Transactional`: after an optimistic-lock conflict the transaction is rolled back, so a retry must start a new one that re-reads fresh balances.

The reconciliation engine and parser have no Spring or database dependencies, so the matching rules are unit-tested in milliseconds.
 
---

## Database Design

```mermaid
erDiagram
    USERS ||--o{ ACCOUNTS : owns
    ACCOUNTS ||--o{ TRANSACTIONS : has
    USERS ||--o{ IDEMPOTENCY_KEYS : sends
    ACCOUNTS ||--o{ RECONCILIATION_RUNS : reconciled_in
    RECONCILIATION_RUNS ||--o{ RECONCILIATION_ITEMS : contains
 
    USERS {
        bigint id PK
        varchar username UK
        varchar password_hash
    }
    ACCOUNTS {
        bigint id PK
        bigint user_id FK
        numeric balance
        varchar currency
        bigint version "optimistic lock"
    }
    TRANSACTIONS {
        bigint id PK
        bigint account_id FK
        varchar type "CREDIT or DEBIT"
        numeric amount
        timestamp created_at
        uuid transfer_reference_id "shared by both legs"
        uuid reverses_transfer_reference_id "set on reversal legs"
    }
    IDEMPOTENCY_KEYS {
        bigint id PK
        bigint user_id FK
        varchar idempotency_key "unique per user"
        varchar status "IN_PROGRESS or COMPLETED"
        uuid claim_token "fencing token"
    }
    RECONCILIATION_RUNS {
        bigint id PK
        bigint account_id FK
        date period_from
        date period_to
        int matched_count
        numeric statement_net
        numeric ledger_net
    }
    RECONCILIATION_ITEMS {
        bigint id PK
        bigint run_id FK
        varchar status
        varchar method
        numeric statement_amount
        numeric ledger_amount
        numeric difference
    }
```

### Migrations

| Version | Description |
|---|---|
| `V1__init.sql` | Initial schema |
| `V2__add_indexes.sql` | Indexes for paginated history and transfer lookups |
| `V3__add_reversal_link.sql` | Link reversal entries to the transfer they undo |
| `V4__idempotency_expiry.sql` | Fencing token for idempotency claims; index for cleanup |
| `V5__users.sql` | Users; account ownership |
| `V6__ownership.sql` | Idempotency keys unique per user |
| `V7__reconciliation.sql` | Saved reconciliation runs and items |
 
---

## API Endpoints

Base URL: `http://localhost:8080`. All endpoints except `/api/auth/**` and the API docs require `Authorization: Bearer <token>`.

| Method | Endpoint | Description | Success |
|---|---|---|---|
| `POST` | `/api/auth/register` | Create a user | `201` |
| `POST` | `/api/auth/login` | Get a JWT | `200` |
| `POST` | `/api/accounts` | Create an account | `201` |
| `GET` | `/api/accounts` | Your accounts | `200` |
| `GET` | `/api/accounts/{id}` | One of your accounts | `200` |
| `POST` | `/api/accounts/{id}/transactions` | Credit or debit | `201` |
| `GET` | `/api/accounts/{id}/transactions` | Paginated history (`page`, `size` ≤ 100, `type`) | `200` |
| `POST` | `/api/transfers` | Transfer (optional `Idempotency-Key`) | `201` |
| `POST` | `/api/transfers/{ref}/reversal` | Reverse your transfer | `201` |
| `POST` | `/api/accounts/{id}/reconciliations?from=&to=` | Upload a statement (multipart `file`) | `201` |
| `GET` | `/api/accounts/{id}/reconciliations` | Past runs (summaries) | `200` |
| `GET` | `/api/accounts/{id}/reconciliations/{runId}` | One saved run with all items | `200` |

### Errors

| Status | When |
|---|---|
| `400` | Insufficient funds, currency mismatch, invalid data or parameters, invalid statement file (with `details`), reversing a reversal |
| `401` | Missing, malformed, expired or forged token; wrong login |
| `404` | Not found, **or belongs to another user** |
| `409` | Repeated concurrent conflict, already reversed, username taken, idempotency key still in progress |
| `413` | Statement file larger than 2 MB |
| `422` | `Idempotency-Key` reused with a different request |

```json
{ "status": 400, "message": "Insufficient funds", "timestamp": "2026-12-21T15:00:00" }
```
 
---

## API Examples

### Idempotent transfer

```http
POST /api/transfers
Authorization: Bearer <token>
Idempotency-Key: 6b1f0c2e-4d7a-4a51-9a51-0c7e2b9d1f11
Content-Type: application/json
 
{ "fromAccountId": 1, "toAccountId": 2, "amount": 200.00 }
```

`201 Created` with `Idempotent-Replayed: false`. The same request again returns the **same** body with `Idempotent-Replayed: true`, and no money moves.

### Reverse a transfer

```http
POST /api/transfers/7f3c2a10-5b8e-4c1d-9f2a-3e6d8b1c4a77/reversal
Authorization: Bearer <token>
```

### Reconcile a statement

```bash
curl -X POST "http://localhost:8080/api/accounts/1/reconciliations?from=2026-12-01&to=2026-12-31" \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@http/sample-statement.csv"
```
 
---

## Running Without Docker

**Prerequisites:** JDK 21, PostgreSQL, Git.

```sql
CREATE DATABASE finledger;
```

| Variable | Required | Default |
|---|---|---|
| `DB_PASSWORD` | Yes | None |
| `DB_USERNAME` | No | `postgres` |
| `DB_URL` | No | `jdbc:postgresql://localhost:5432/finledger` |
| `JWT_SECRET` | In any real environment | A local-development-only value |

```bash
./mvnw spring-boot:run        # macOS / Linux
.\mvnw.cmd spring-boot:run    # Windows
```

Flyway creates and upgrades the schema on startup; Hibernate only validates it.
 
---

## Testing

```bash
./mvnw test
```

**Docker must be running:** integration tests start a throwaway PostgreSQL 19 container via Testcontainers, Flyway applies the real migrations, and Hibernate validates them against the entities.

| Test Class | Type | Coverage |
|---|---|---|
| `ReconciliationEngineTest` | Unit | Reference and amount/date matching, tolerance, tie-breaking, totals |
| `StatementCsvParserTest` | Unit | Header handling, BOM, quoting, line-numbered errors, limits |
| `ReconciliationIntegrationTest` | Integration | Upload, all four statuses, saved runs, invalid files, ownership |
| `SecurityIntegrationTest` | Integration | No/malformed/expired/forged/foreign-issuer tokens; cross-user access |
| `AuthIntegrationTest` | Integration | Registration, hashing, login, token contents |
| `TransferConcurrencyTest` | Concurrency | 10 parallel transfers: exactly 5 succeed, money conserved |
| `DebitConcurrencyTest` | Concurrency | 10 parallel debits: exactly 5 succeed, never negative |
| `IdempotencyIntegrationTest` | Integration | Replay, changed body, released key, per-user keys |
| `IdempotencyExpiryIntegrationTest` | Integration | Stale takeover, fencing token, concurrent duplicates, cleanup |
| `ReversalIntegrationTest` | Integration | Reversal, double reversal, unknown transfer, spent funds |
| `TransactionHistoryIntegrationTest` | Integration | Pagination, ordering, filtering, validation |
| `FinLedgerIntegrationTest` | Integration | Account creation and transfer end to end |
| `TransactionServiceTest`, `TransferServiceTest` | Unit / Mockito | Business rules and ownership checks |
| `FinLedgerApplicationTests` | Smoke | Application context loads |

```text
83 tests passing
```

A shared `DatabaseCleaner` empties every table before each test, so no test depends on which ones ran before it. (This was added after CI caught a test that only passed in Windows' alphabetical test order.)
 
---

## Key Design Decisions

### Conservative reconciliation
Matching by reference first, then by exact amount within a settlement window, and never pairing different amounts without a reference. False matches hide problems; flagged breaks are cheap to check. The engine is pure and deterministic: the same inputs always produce the same report.

### Saved runs as an audit trail
Each run stores the values it compared, not just IDs, so a past report still shows exactly what was compared even if the ledger changes later.

### Optimistic locking with retry
`UPDATE ... WHERE id = ? AND version = ?` rejects writes based on stale data; the transaction rolls back and `OptimisticLockRetry` retries it (up to 5 times, randomised backoff) in a fresh transaction. Chosen over pessimistic locking: conflicts are rare, no locks are held during a request, and there are no lock-ordering deadlocks between the two accounts of a transfer.

### Idempotency keys with a fencing token
1. The key is claimed in its own transaction; a unique constraint on `(user_id, key)` lets only one request win.
2. The transfer and marking the key `COMPLETED` commit **together**.
3. A claim abandoned by a crashed request can be taken over after 5 minutes. Each claim carries a random token, and completion is a conditional update on that token, so a slow original request whose claim was taken over can never complete; its transfer rolls back.
4. Keys are kept for 24 hours, then deleted by a scheduled job.

### 404 instead of 403
Someone else's account is reported exactly like a missing one, so the API never confirms that a resource exists.

### Stateless JWT
No server-side sessions; every request carries a signed token. Signature, expiry and issuer are validated on every call. Services take the user ID as a parameter rather than reading the security context, which keeps them plain and testable.

### Compensating entries instead of edits
History is append-only. A reversal is a new transfer in the opposite direction, linked to the original.

### Flyway over `ddl-auto=update`
Schema changes are reviewed SQL files applied exactly once, in order; Hibernate only validates.

### Other decisions
- `BigDecimal` for all money; strict input parsing (no thousands separators, no exponents, at most 2 decimals)
- DTOs instead of exposing entities
- One error format (`ApiError`), with optional `details`
- Credentials and secrets from environment variables

---

## Known Limitations

- **Timing differences at period edges.** A transaction booked on the last day of a period that settles at the custodian a day or two later appears as `MISSING_IN_STATEMENT` for that period. Real reconciliation tools carry these forward as expected timing differences.
- **No break workflow yet.** Breaks are reported and saved, but can't yet be marked as investigated or resolved.
- **Single currency per transfer**, no FX.
- **HS256 shared secret.** Fine for a single service; a multi-service setup would use RS256 with key rotation.

---

## Roadmap

- Investment performance from cash flows: IRR (XIRR), TVPI, DPI, time-weighted return
- Management fee and simple carried interest calculations
- Break workflow: mark breaks as investigated/resolved with comments
- Observability: Actuator, Prometheus, Grafana
- Deployment with a live demo
- A small web UI, including a reconciliation screen

---

## Author

**pkonto04** · https://github.com/pkonto04
 