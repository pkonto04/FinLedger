# FinLedger

A RESTful financial ledger backend built with **Java 21**, **Spring Boot** and **PostgreSQL**.

FinLedger manages financial accounts, credit and debit transactions, account-to-account transfers and transfer reversals. It is built around the problems a real ledger has to get right: **concurrent balance updates, safe client retries, an immutable audit trail and reproducible database schemas**.

![CI](https://github.com/pkonto04/FinLedger/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-19-blue)
![Flyway](https://img.shields.io/badge/migrations-Flyway-red)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED)
![Tests](https://img.shields.io/badge/tests-23%20passing-success)

---

## Table of Contents

- [Highlights](#highlights)
- [Features](#features)
- [Tech Stack](#tech-stack)
- [Quick Start (Docker)](#quick-start-docker)
- [Architecture](#architecture)
- [Database Design](#database-design)
- [Project Structure](#project-structure)
- [API Endpoints](#api-endpoints)
- [API Examples](#api-examples)
- [Running Without Docker](#running-without-docker)
- [Exploring the API](#exploring-the-api)
- [Testing](#testing)
- [Key Design Decisions](#key-design-decisions)
- [Known Limitations](#known-limitations)
- [Future Improvements](#future-improvements)
- [Author](#author)

---

## Highlights

- **Concurrency-safe balances.** A test fires 10 simultaneous transfers at an account that can only afford 5. Before the fix, all 10 succeeded and €1,000 left an account holding €500. With optimistic locking and automatic retry, exactly 5 succeed and the books always balance.
- **Idempotent transfers.** Clients can safely retry `POST /api/transfers` with an `Idempotency-Key` header: money moves at most once, and a retry returns the original result.
- **Immutable history.** Transfers are undone with compensating reversal entries, never by editing or deleting records.
- **Production-like testing.** Every test runs against a real PostgreSQL 19 container (Testcontainers), and the Flyway migrations are validated against the JPA entities on every run.
- **One-command setup.** `docker compose up` starts PostgreSQL and the API. GitHub Actions runs the full suite on every push.

---

## Features

### Accounts
- Create, list and retrieve accounts
- New accounts start with a zero balance

### Transactions
- Credit or debit an account
- Reject debits when funds are insufficient
- Paginated, filterable transaction history (`?page=0&size=20&type=DEBIT`), newest first
- Monetary values use `BigDecimal`

### Transfers
- Transfer funds between two accounts atomically
- Both legs (`DEBIT` + `CREDIT`) share a `transferReferenceId`
- Optional `Idempotency-Key` header for safe retries
- Rejected when funds are insufficient, currencies differ, or source and destination are the same account

### Reversals
- `POST /api/transfers/{transferReferenceId}/reversal` moves the money back
- Recorded as a new, linked transfer; the original entries are untouched
- A transfer can be reversed only once, and a reversal cannot itself be reversed

### Reliability
- Optimistic locking (`@Version`) on accounts, with automatic retry on conflicts
- `409 Conflict` only if a request keeps colliding after several retries
- Consistent JSON error responses (`status`, `message`, `timestamp`)

---

## Tech Stack

| Area | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1.1 (Spring Web MVC, Spring Data JPA) |
| Persistence | Hibernate 7 |
| Database | PostgreSQL 19 |
| Migrations | Flyway |
| Validation | Jakarta Bean Validation |
| API Documentation | springdoc-openapi / Swagger UI |
| Testing | JUnit 5, Mockito, MockMvc, Testcontainers |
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

This starts:

| Service | Address |
|---|---|
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| PostgreSQL | `localhost:5433` (user `postgres`, password `postgres`) |

PostgreSQL is exposed on **5433** so it does not clash with a locally installed PostgreSQL on 5432. Flyway creates the schema automatically on first start.

Useful commands:

```bash
docker compose up -d       # run in the background
docker compose down        # stop (data is kept)
docker compose down -v     # stop and wipe the database
```

---

## Architecture

FinLedger follows a layered architecture: **Controller → Service → Repository**, with a thin retry/idempotency layer in front of the transactional services.

```mermaid
flowchart TD
    Client["Client<br/>Swagger UI / .http file / curl"]

    subgraph API["Controller Layer"]
        AC[AccountController]
        TC[TransactionController]
        TRC[TransferController]
    end

    subgraph RELIABILITY["Retry & Idempotency (not transactional)"]
        OLR[OptimisticLockRetry]
        RTS[RetryingTransferService]
        ITS[IdempotentTransferService]
    end

    subgraph SERVICE["Service Layer (@Transactional)"]
        AS[AccountService]
        TS[TransactionService]
        TRS[TransferService]
    end

    subgraph REPOSITORY["Repository Layer (Spring Data JPA)"]
        AR[AccountRepository]
        TR[TransactionRepository]
        IKR[IdempotencyKeyRepository]
    end

    DB[("PostgreSQL<br/>schema managed by Flyway")]
    EH["GlobalExceptionHandler<br/>ApiError JSON"]

    Client -->|HTTP / JSON DTOs| API

    AC --> AS
    TC --> OLR --> TS
    TRC --> RTS --> TRS
    TRC --> ITS --> TRS

    AS --> AR
    TS --> AR
    TS --> TR
    TRS --> AR
    TRS --> TR
    ITS --> IKR

    AR --> DB
    TR --> DB
    IKR --> DB

    SERVICE -. Business errors .-> EH
    EH -. HTTP 400 / 404 / 409 / 422 .-> Client
```

### Why the retry layer sits outside the transaction

When an optimistic-lock conflict happens, the whole transaction is rolled back. A retry must therefore start a **new** transaction that re-reads fresh balances. The retry layer is deliberately not `@Transactional`; each attempt calls into a `@Transactional` service through the Spring proxy, so every attempt gets its own transaction.

---

## Database Design

```mermaid
erDiagram
    ACCOUNTS ||--o{ TRANSACTIONS : has

    ACCOUNTS {
        bigint id PK
        varchar owner
        numeric balance
        varchar currency
        bigint version "optimistic lock"
    }

    TRANSACTIONS {
        bigint id PK
        numeric amount
        varchar type "CREDIT or DEBIT"
        timestamp created_at
        bigint account_id FK
        uuid transfer_reference_id "shared by both legs"
        uuid reverses_transfer_reference_id "set on reversal legs"
    }

    IDEMPOTENCY_KEYS {
        bigint id PK
        varchar idempotency_key UK
        varchar request_hash "SHA-256"
        varchar status "IN_PROGRESS or COMPLETED"
        uuid transfer_reference_id
        timestamp created_at
    }
```

A transfer creates two linked entries:

```text
Source account       DEBIT  €200   transfer_reference_id = 7f3c...
Destination account  CREDIT €200   transfer_reference_id = 7f3c...
```

A reversal creates two more, pointing back at the original:

```text
Destination account  DEBIT  €200   transfer_reference_id = a91e...   reverses = 7f3c...
Source account       CREDIT €200   transfer_reference_id = a91e...   reverses = 7f3c...
```

### Migrations

| Version | Description |
|---|---|
| `V1__init.sql` | Initial schema |
| `V2__add_indexes.sql` | Index for paginated history `(account_id, created_at DESC)` and for transfer lookups |
| `V3__add_reversal_link.sql` | Reversal link column and index |

---

## Project Structure

```text
src/main/java/com/pkonto/finledger
├── config/          OpenApiConfig
├── controller/      AccountController, TransactionController, TransferController
├── dto/             Request/response DTOs, PageResponse, TransferResponse, ReversalResponse
├── entity/          Account, Transaction, IdempotencyKey
├── enums/           TransactionType, IdempotencyStatus
├── exception/       ApiError, GlobalExceptionHandler
├── repository/      AccountRepository, TransactionRepository, IdempotencyKeyRepository
└── service/
    ├── AccountService
    ├── TransactionService          @Transactional credits, debits, history
    ├── TransferService             @Transactional transfers and reversals
    ├── OptimisticLockRetry         retry with backoff on lock conflicts
    ├── RetryingTransferService     transfers + reversals with retry
    └── IdempotentTransferService   Idempotency-Key handling

src/main/resources/
├── application.properties          PostgreSQL + Flyway configuration (env-based)
└── db/migration/                   Flyway migrations V1–V3

src/test/
├── java/...                        Unit, integration and concurrency tests
└── resources/
    └── application-test.properties Testcontainers PostgreSQL configuration

http/finledger.http                 Manual request collection
Dockerfile                          Multi-stage build (JDK build → JRE runtime)
docker-compose.yml                  PostgreSQL + API
.github/workflows/ci.yml            GitHub Actions pipeline
```

---

## API Endpoints

Base URL: `http://localhost:8080`

| Method | Endpoint | Description | Success |
|---|---|---|---|
| `POST` | `/api/accounts` | Create an account | `201 Created` |
| `GET` | `/api/accounts` | Retrieve all accounts | `200 OK` |
| `GET` | `/api/accounts/{id}` | Retrieve an account by ID | `200 OK` |
| `POST` | `/api/accounts/{accountId}/transactions` | Credit or debit an account | `201 Created` |
| `GET` | `/api/accounts/{accountId}/transactions` | Paginated history (`page`, `size` ≤ 100, optional `type`) | `200 OK` |
| `POST` | `/api/transfers` | Transfer funds (optional `Idempotency-Key` header) | `201 Created` |
| `POST` | `/api/transfers/{transferReferenceId}/reversal` | Reverse a transfer | `201 Created` |

### Errors

| Status | When |
|---|---|
| `400 Bad Request` | Insufficient funds, currency mismatch, same-account transfer, invalid data or parameters, reversing a reversal |
| `404 Not Found` | Account or transfer does not exist |
| `409 Conflict` | Repeated concurrent conflict, transfer already reversed, or the same `Idempotency-Key` is still being processed |
| `422 Unprocessable Entity` | `Idempotency-Key` reused with a different request body |

All errors share one format:

```json
{
  "status": 400,
  "message": "Insufficient funds",
  "timestamp": "2026-12-07T01:00:00"
}
```

---

## API Examples

### Create an account

```http
POST /api/accounts
Content-Type: application/json

{
  "owner": "Demo User",
  "currency": "EUR"
}
```

### Credit an account

```http
POST /api/accounts/1/transactions
Content-Type: application/json

{
  "amount": 1000.00,
  "type": "CREDIT"
}
```

### Transfer funds (idempotent)

```http
POST /api/transfers
Content-Type: application/json
Idempotency-Key: 6b1f0c2e-4d7a-4a51-9a51-0c7e2b9d1f11

{
  "fromAccountId": 1,
  "toAccountId": 2,
  "amount": 200.00
}
```

Response `201 Created`:

```http
Idempotent-Replayed: false
```

```json
{
  "transferReferenceId": "7f3c2a10-5b8e-4c1d-9f2a-3e6d8b1c4a77",
  "fromAccountId": 1,
  "toAccountId": 2,
  "amount": 200.00
}
```

Sending the same request again with the same key returns the **same** body with `Idempotent-Replayed: true`, and no money moves.

### Reverse a transfer

```http
POST /api/transfers/7f3c2a10-5b8e-4c1d-9f2a-3e6d8b1c4a77/reversal
```

Response `201 Created`:

```json
{
  "reversalReferenceId": "a91e6d44-2c0b-4f83-8e1a-5d7c9b2f3e10",
  "originalTransferReferenceId": "7f3c2a10-5b8e-4c1d-9f2a-3e6d8b1c4a77",
  "fromAccountId": 2,
  "toAccountId": 1,
  "amount": 200.00
}
```

### Transaction history

```http
GET /api/accounts/1/transactions?page=0&size=20&type=DEBIT
```

```json
{
  "content": [
    {
      "id": 42,
      "amount": 200.00,
      "type": "DEBIT",
      "createdAt": "2026-12-07T01:00:00",
      "accountId": 1,
      "transferReferenceId": "7f3c2a10-5b8e-4c1d-9f2a-3e6d8b1c4a77",
      "reversesTransferReferenceId": null
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

---

## Running Without Docker

### Prerequisites

- JDK 21
- PostgreSQL
- Git

The Maven Wrapper is included, so a separate Maven installation is not required.

### 1. Create the database

```sql
CREATE DATABASE finledger;
```

Flyway creates and upgrades the schema on startup. Hibernate only validates it (`ddl-auto=validate`).

### 2. Configure credentials

Credentials are read from environment variables and never stored in source control:

| Variable | Required | Default |
|---|---|---|
| `DB_PASSWORD` | Yes | None |
| `DB_USERNAME` | No | `postgres` |
| `DB_URL` | No | `jdbc:postgresql://localhost:5432/finledger` |

Windows PowerShell:

```powershell
$env:DB_PASSWORD="your_password"
```

macOS / Linux:

```bash
export DB_PASSWORD=your_password
```

In IntelliJ IDEA: **Run → Edit Configurations → Environment variables**.

### 3. Run

```bash
./mvnw spring-boot:run        # macOS / Linux
.\mvnw.cmd spring-boot:run    # Windows
```

---

## Exploring the API

- **Swagger UI:** http://localhost:8080/swagger-ui.html
- **OpenAPI spec:** http://localhost:8080/v3/api-docs
- **Request collection:** [`http/finledger.http`](http/finledger.http) has ready-made requests for every endpoint. Open it in IntelliJ IDEA, or in VS Code with the REST Client extension.

---

## Testing

```bash
./mvnw test        # macOS / Linux
.\mvnw.cmd test    # Windows
```

**Docker must be running.** Integration tests start a throwaway **PostgreSQL 19** container through Testcontainers. Flyway builds the schema from the real migrations, and Hibernate validates it against the entities, so a mismatch between migrations and code fails the build.

| Test Class | Type | Coverage |
|---|---|---|
| `TransactionServiceTest` | Unit / Mockito | Credit, debit, insufficient funds |
| `TransferServiceTest` | Unit / Mockito | Successful transfer, insufficient funds |
| `FinLedgerIntegrationTest` | Integration / MockMvc | Account creation and transfer end to end |
| `TransferConcurrencyTest` | Concurrency | 10 parallel transfers: exactly 5 succeed, money conserved |
| `DebitConcurrencyTest` | Concurrency | 10 parallel debits: exactly 5 succeed, balance never negative |
| `IdempotencyIntegrationTest` | Integration | Replay, key reuse with a different body, key freed after failure |
| `ReversalIntegrationTest` | Integration | Reversal, double reversal, unknown transfer, reversing a reversal, spent funds |
| `TransactionHistoryIntegrationTest` | Integration | Pagination, ordering, type filter, parameter validation |
| `FinLedgerApplicationTests` | Smoke | Application context loads |

```text
23 tests passing
```

GitHub Actions runs the full suite, including the Testcontainers tests, on every push and pull request.

---

## Key Design Decisions

### Optimistic locking with retry

Concurrent updates to the same account previously caused **lost updates**: two requests read the same balance, and the second write silently overwrote the first. A concurrency test reproduced this before any fix was written.

`Account` now has a `@Version` column. Every update runs `UPDATE ... WHERE id = ? AND version = ?`, so a write based on stale data matches zero rows and the whole transaction rolls back. `OptimisticLockRetry` then retries the operation (up to 5 attempts, with randomised backoff) in a fresh transaction.

Optimistic locking was chosen over pessimistic locking (`SELECT ... FOR UPDATE`) because conflicts are rare in normal use, it holds no database locks while a request runs, and it avoids lock-ordering deadlocks between the two accounts of a transfer.

### Idempotency keys

A client that times out cannot know whether a transfer happened. With an `Idempotency-Key`:

1. The key is **claimed** in its own transaction. A unique constraint guarantees only one request wins.
2. The transfer and marking the key `COMPLETED` commit **in the same transaction**, so a transfer can never succeed without its key being recorded.
3. A repeat with the same key and body returns the original result. The same key with a different body returns `422`.
4. If the transfer fails, nothing moved, so the key is released and the client may retry.

### Compensating entries instead of edits

Ledger history is append-only. A reversal is a new transfer in the opposite direction, linked through `reverses_transfer_reference_id`. Both the original and the reversal stay visible, giving a complete audit trail. Concurrent reversal attempts are serialised by the same optimistic locking that protects transfers.

### Flyway over `ddl-auto=update`

Schema changes are versioned SQL files that are reviewed in git and applied exactly once, in order. Hibernate only validates. The pre-existing database was baselined at `V1` so it could adopt Flyway without being recreated.

### Index-aligned pagination

Transaction history is always sorted by `created_at DESC, id DESC`, which matches the `(account_id, created_at DESC)` index. Clients cannot choose arbitrary sort columns, so every page is served efficiently. The `id` tie-breaker keeps page boundaries stable. Page size is capped at 100.

### Testing on the real database

H2 differs from PostgreSQL in locking, types and error behaviour. Running the tests on PostgreSQL via Testcontainers means the concurrency tests exercise real row locking and the migrations are tested on every run.

### Other decisions

- **`BigDecimal`** for all money, never floating point.
- **DTOs** instead of exposing JPA entities, including a custom `PageResponse` so the JSON shape stays stable.
- **One error format** (`ApiError`) for business errors, validation failures and bad parameters.
- **Credentials from environment variables**, never committed.

---

## Known Limitations

- **Stale idempotency keys.** If the server crashes after claiming a key but before the transfer commits, the key stays `IN_PROGRESS` and keeps returning `409`. A production system would expire such keys after a timeout.
- **Single currency per transfer.** Cross-currency transfers are rejected; there is no FX support.
- **No authentication.** All endpoints are public.

---

## Future Improvements

- Expiry and cleanup for stale or old idempotency keys
- Authentication and authorization with Spring Security and JWT
- Observability: Spring Boot Actuator, metrics and structured logging
- Transactional outbox for publishing transfer events
- Multi-currency accounts with FX rates
- Cloud deployment

---

## Author

**pkonto04**

GitHub: https://github.com/pkonto04