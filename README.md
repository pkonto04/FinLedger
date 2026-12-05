# FinLedger

A RESTful financial ledger backend built with **Java 21**, **Spring Boot** and **PostgreSQL**.

FinLedger manages financial accounts, credit and debit transactions, transaction history and account-to-account transfers. It enforces business rules such as insufficient-funds checks and currency validation, and uses database transactions so that balance updates and ledger entries always stay consistent.

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-19-blue)
![Maven](https://img.shields.io/badge/build-Maven-red)
![Tests](https://img.shields.io/badge/tests-8%20passing-success)

---

## Table of Contents

- [Features](#features)
- [Tech Stack](#tech-stack)
- [Architecture](#architecture)
- [Database Design](#database-design)
- [Project Structure](#project-structure)
- [API Endpoints](#api-endpoints)
- [API Examples](#api-examples)
- [Running Locally](#running-locally)
- [Exploring the API](#exploring-the-api)
- [Testing](#testing)
- [Key Design Decisions](#key-design-decisions)
- [Future Improvements](#future-improvements)
- [Author](#author)

---

## Features

### Accounts
- Create financial accounts
- Retrieve all accounts
- Retrieve an account by ID
- New accounts start with a zero balance

### Transactions
- Credit an account
- Debit an account
- Retrieve transaction history, newest first
- Reject debits when funds are insufficient
- Monetary values use `BigDecimal`

### Transfers
- Transfer funds between two accounts
- Reject transfers when:
  - funds are insufficient
  - the accounts use different currencies
  - the source and destination are the same account
- Record both sides of a transfer:
  - `DEBIT` on the source account
  - `CREDIT` on the destination account
- Execute the whole transfer atomically with Spring `@Transactional`

### API quality
- Request validation with Jakarta Bean Validation (for example, amounts must be at least `0.01`)
- DTO-based API responses instead of exposing JPA entities directly
- Centralized exception handling
- Consistent JSON error responses (`status`, `message`, `timestamp`)
- REST-appropriate HTTP status codes
- Interactive Swagger/OpenAPI documentation

---

## Tech Stack

| Area | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.1.1 |
| Web | Spring Web MVC |
| Persistence | Spring Data JPA / Hibernate |
| Database | PostgreSQL 19 |
| Test Database | H2 in-memory database |
| Validation | Jakarta Bean Validation |
| API Documentation | springdoc-openapi / Swagger UI |
| Unit Testing | JUnit 5 / Mockito |
| Integration Testing | Spring Boot Test / MockMvc / H2 |
| Build | Maven (Maven Wrapper included) |

---

## Architecture

FinLedger follows a layered backend architecture: **Controller → Service → Repository**.

```mermaid
flowchart TD
    Client["Client<br/>Swagger UI / .http file / curl"]

    subgraph API["Controller Layer"]
        AC[AccountController]
        TC[TransactionController]
        TRC[TransferController]
    end

    subgraph SERVICE["Service Layer"]
        AS[AccountService]
        TS["TransactionService<br/>@Transactional"]
        TRS["TransferService<br/>@Transactional"]
    end

    subgraph REPOSITORY["Repository Layer (Spring Data JPA)"]
        AR[AccountRepository]
        TR[TransactionRepository]
    end

    DB[("PostgreSQL<br/>accounts / transactions")]

    EH["GlobalExceptionHandler<br/>ApiError JSON"]

    Client -->|HTTP / JSON DTOs| API

    AC --> AS
    TC --> TS
    TRC --> TRS

    AS --> AR

    TS --> AR
    TS --> TR

    TRS --> AR
    TRS --> TR

    AR --> DB
    TR --> DB

    SERVICE -. Business errors .-> EH
    EH -. HTTP 400 / 404 .-> Client
```

### Responsibilities

**Controllers**
- Handle HTTP requests and responses
- Validate request DTOs
- Convert internal entities to response DTOs

**Services**
- Contain the business rules
- Validate financial operations
- Define transactional boundaries

**Repositories**
- Provide database access through Spring Data JPA

**GlobalExceptionHandler**
- Turns business errors, validation failures and malformed requests into a single `ApiError` JSON format

**PostgreSQL**
- Persists accounts and transactions
- Enforces the foreign-key link between transactions and accounts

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
    }

    TRANSACTIONS {
        bigint id PK
        numeric amount
        varchar type "CREDIT or DEBIT"
        timestamp created_at
        bigint account_id FK
    }
```

Each transaction belongs to one account.

A transfer creates two transaction records:

```text
Source Account
    ↓
DEBIT €200

Destination Account
    ↓
CREDIT €200
```

The balance updates and both transaction records are written within one database transaction. If any part of the transfer fails, the whole operation is rolled back.

---

## Project Structure

```text
src/main/java/com/pkonto/finledger
├── config/
│   └── OpenApiConfig              Swagger/OpenAPI metadata
│
├── controller/
│   ├── AccountController
│   ├── TransactionController
│   └── TransferController
│
├── dto/
│   ├── CreateAccountRequest
│   ├── CreateTransactionRequest
│   ├── TransferRequest
│   ├── AccountResponse
│   └── TransactionResponse
│
├── entity/
│   ├── Account
│   └── Transaction
│
├── enums/
│   └── TransactionType            CREDIT, DEBIT
│
├── exception/
│   ├── ApiError
│   └── GlobalExceptionHandler
│
├── repository/
│   ├── AccountRepository
│   └── TransactionRepository
│
└── service/
    ├── AccountService
    ├── TransactionService
    └── TransferService

src/main/resources/
└── application.properties         PostgreSQL configuration (env-based)

src/test/
├── java/...                       Unit and integration tests
└── resources/
    └── application-test.properties    H2 test configuration

http/
└── finledger.http                 Manual request collection
```

---

## API Endpoints

Base URL:

```text
http://localhost:8080
```

| Method | Endpoint | Description | Success |
|---|---|---|---|
| `POST` | `/api/accounts` | Create an account | `201 Created` |
| `GET` | `/api/accounts` | Retrieve all accounts | `200 OK` |
| `GET` | `/api/accounts/{id}` | Retrieve an account by ID | `200 OK` |
| `POST` | `/api/accounts/{accountId}/transactions` | Credit or debit an account | `201 Created` |
| `GET` | `/api/accounts/{accountId}/transactions` | Retrieve transaction history (newest first) | `200 OK` |
| `POST` | `/api/transfers` | Transfer funds between accounts | `204 No Content` |

### Common errors

| Status | Example |
|---|---|
| `400 Bad Request` | Insufficient funds |
| `400 Bad Request` | Currency mismatch |
| `400 Bad Request` | Transfer to the same account |
| `400 Bad Request` | Invalid request data (e.g. blank owner, amount below `0.01`) |
| `400 Bad Request` | Malformed JSON or unknown transaction type |
| `404 Not Found` | Account, source account or destination account does not exist |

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

Response `201 Created`:

```json
{
  "id": 1,
  "owner": "Demo User",
  "balance": 0,
  "currency": "EUR"
}
```

---

### Credit an account

```http
POST /api/accounts/1/transactions
Content-Type: application/json

{
  "amount": 1000.00,
  "type": "CREDIT"
}
```

Response `201 Created`:

```json
{
  "id": 1,
  "amount": 1000.00,
  "type": "CREDIT",
  "createdAt": "2026-12-05T17:00:00",
  "accountId": 1
}
```

---

### Debit an account

```http
POST /api/accounts/1/transactions
Content-Type: application/json

{
  "amount": 250.00,
  "type": "DEBIT"
}
```

---

### Transfer funds

```http
POST /api/transfers
Content-Type: application/json

{
  "fromAccountId": 1,
  "toAccountId": 2,
  "amount": 200.00
}
```

A successful transfer returns:

```text
204 No Content
```

---

### Error response

```json
{
  "status": 400,
  "message": "Insufficient funds",
  "timestamp": "2026-12-05T17:00:00"
}
```

Validation errors use the same format:

```json
{
  "status": 400,
  "message": "Validation failed: amount: must be greater than or equal to 0.01",
  "timestamp": "2026-12-05T17:00:00"
}
```

---

## Running Locally

### Prerequisites

- JDK 21
- PostgreSQL
- Git

A separate Maven installation is not required because the repository includes the Maven Wrapper.

### 1. Clone the repository

```bash
git clone https://github.com/pkonto04/FinLedger.git
cd FinLedger
```

### 2. Create the PostgreSQL database

```sql
CREATE DATABASE finledger;
```

During development, Hibernate creates and updates the tables automatically using:

```properties
spring.jpa.hibernate.ddl-auto=update
```

### 3. Configure the database

Credentials are never stored in the source code. FinLedger reads them from environment variables:

| Variable | Required | Default |
|---|---|---|
| `DB_PASSWORD` | Yes | None |
| `DB_USERNAME` | No | `postgres` |
| `DB_URL` | No | `jdbc:postgresql://localhost:5432/finledger` |

#### Windows PowerShell

```powershell
$env:DB_PASSWORD="your_password"
```

#### macOS / Linux

```bash
export DB_PASSWORD=your_password
```

In IntelliJ IDEA, the same variable can be added under:

```text
Run → Edit Configurations → Environment variables
```

### 4. Run FinLedger

macOS / Linux:

```bash
./mvnw spring-boot:run
```

Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

The API runs at:

```text
http://localhost:8080
```

---

## Exploring the API

### Swagger / OpenAPI

Interactive API documentation:

```text
http://localhost:8080/swagger-ui.html
```

Raw OpenAPI specification:

```text
http://localhost:8080/v3/api-docs
```

Swagger groups the endpoints into:

- Accounts
- Transactions
- Transfers

All endpoints can be executed directly from Swagger UI.

### HTTP request collection

[`http/finledger.http`](http/finledger.http) contains ready-made requests for every endpoint, plus error cases (missing account, insufficient funds, same-account transfer, invalid amount). Open it in IntelliJ IDEA, or in VS Code with the REST Client extension, and run the requests one by one.

---

## Testing

Run the complete test suite:

```bash
./mvnw test
```

Windows:

```powershell
.\mvnw.cmd test
```

All tests run under the `test` profile against a temporary **H2 in-memory database**, so PostgreSQL is not required to run the test suite.

| Test Class | Type | Coverage |
|---|---|---|
| `TransactionServiceTest` | Unit / Mockito | Credit, debit and insufficient funds |
| `TransferServiceTest` | Unit / Mockito | Successful transfer and insufficient funds |
| `FinLedgerIntegrationTest` | Integration / MockMvc + H2 | Account creation and transfer flows end to end |
| `FinLedgerApplicationTests` | Smoke | Spring application context loads |

Current test suite:

```text
8 tests passing
```

---

## Key Design Decisions

### `BigDecimal` for monetary values

Financial amounts use `BigDecimal` rather than floating-point types such as `double`, to avoid floating-point precision errors.

### Transactional transfers

A transfer changes several pieces of persistent state:

```text
Debit source account
Credit destination account
Create DEBIT transaction
Create CREDIT transaction
```

`@Transactional` ensures these operations succeed as one unit or are rolled back together.

### DTOs instead of exposing entities

The REST API returns dedicated response DTOs (`AccountResponse`, `TransactionResponse`) rather than JPA entities. This keeps the external API independent from the internal database model.

### Centralized, consistent error handling

Services throw `ResponseStatusException` for business-rule violations. `GlobalExceptionHandler` converts these, together with validation failures and malformed requests, into one `ApiError` JSON format, so clients only ever need to handle one error shape.

### Persistent PostgreSQL storage, isolated tests

PostgreSQL is used for application persistence, while H2 is used only for automated tests. The test suite can therefore run anywhere without a database server.

### Credentials outside source control

Database credentials are supplied through environment variables, so no secrets are committed to the repository.

---

## Future Improvements

Potential improvements for a future FinLedger version:

- Optimistic locking with `@Version` to guard against concurrent balance updates
- Flyway database migrations instead of `ddl-auto=update`
- Docker / Docker Compose for one-command setup of the app and PostgreSQL
- Authentication and authorization with Spring Security and JWT
- Pagination for transaction history
- Transfer reference IDs and audit metadata
- More extensive integration and edge-case testing
- CI pipeline with GitHub Actions
- Cloud deployment

---

## Author

**pkonto04**

GitHub: https://github.com/pkonto04
