# FinLedger

**A ledger built around what fund operations care about: accurate balances, a complete audit trail, reconciliation against external statements, investment performance from cash flows, and fund fees.**

FinLedger is a **Java 21**, **Spring Boot** and **PostgreSQL** application with a web interface and a REST API. It manages accounts, transactions, transfers and reversals, reconciles a custodian's statement against its own books (flagging every break), calculates private-markets performance (IRR, TVPI, DPI, RVPI and time-weighted return) from contributions, distributions and valuations, and works out management fees and carried interest through a European distribution waterfall. It is built to stay correct under the conditions that cause real money errors: concurrent updates, client retries, server crashes mid-request and messy input files.

![CI](https://github.com/pkonto04/FinLedger/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-19-blue)
![Flyway](https://img.shields.io/badge/migrations-Flyway-red)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED)
![Tests](https://img.shields.io/badge/tests-139%20passing-success)
[![Live demo](https://img.shields.io/badge/live%20demo-Render-46E3B7)](https://finledger-xmd9.onrender.com)

---

## Try it live

**App:** [finledger-xmd9.onrender.com](https://finledger-xmd9.onrender.com) · click **Explore the demo**, no sign-up needed

| Screen | What to try |
|---|---|
| **Overview** | Cash across accounts, the latest reconciliation result and fund KPIs on one page |
| **Accounts** | Credit, debit and transfer between the Operating and Savings accounts, then reverse a transfer |
| **Reconciliation** | Click **Download a sample statement** (built from the ledger, with deliberate breaks), drop it back in and run it: matched lines, an amount mismatch, a bank fee missing from the ledger and a payment missing from the statement |
| **Funds → Example Buyout Fund IV** | IRR 15.8%, TVPI 1.37x and the J-curve as of the latest NAV; the quarterly fee schedule (€39,999.99 for 2022); the European waterfall with €110,000.00 of GP carry |

> **Heads-up:** the demo runs on a free Render instance. If it has been asleep, the first visit can take **2–3 minutes** while it starts; after that it responds normally.
> The demo user's data is reset every time the service starts, so feel free to change anything.

**Prefer the raw API?** The same data is available through [Swagger UI](https://finledger-xmd9.onrender.com/swagger-ui.html):

1. Open `POST /api/auth/login` → **Try it out** → log in with username `demo`, password `finledger-demo`.
2. Copy the `accessToken` from the response, click **Authorize** at the top of the page, paste it (without "Bearer") and confirm.
3. Try these:

| Request | What you'll see |
|---|---|
| `GET /api/accounts` | An Operating account (18,430.00) and a Savings account (5,000.00) |
| `GET /api/accounts/{accountId}/reconciliations` | A saved run with 3 matched lines, a bank fee missing from the ledger and a payment missing from the statement |
| `GET /api/investments` | *Example Buyout Fund IV*, a €2m commitment (note its `id` for the next calls) |
| `GET /api/investments/{id}/performance?asOf=2022-06-30` | IRR ≈ 15.8%, TVPI 1.37x, DPI 0.33x, RVPI 1.03x |
| `GET /api/investments/{id}/fees?from=2022-01-01&to=2022-12-31` | Quarterly management fees, totalling 39,999.99 |
| `GET /api/investments/{id}/waterfall?asOf=2022-06-30&basis=HYPOTHETICAL_LIQUIDATION` | The European waterfall tiers, with GP carry of 110,000.00 |

**How it's deployed:** the same Docker image as local development runs on **Render**, against a **Neon** serverless PostgreSQL database. A `prod` profile turns off SQL logging, sizes the connection pool for the free tier, and refuses to start with the development JWT secret or one shorter than 32 bytes. The container runs as a non-root user, Render watches `/actuator/health`, and a `demo` profile seeds the data above on startup. Flyway builds the schema from scratch on first deploy. (CI tests against PostgreSQL 19; the live database runs PostgreSQL 18.)

---

## Table of Contents

- [Try it live](#try-it-live)
- [Highlights](#highlights)
- [Features](#features)
- [Tech Stack](#tech-stack)
- [Quick Start (Docker)](#quick-start-docker)
- [Authentication](#authentication)
- [Reconciliation](#reconciliation)
- [Investment Performance](#investment-performance)
- [Fees and Carried Interest](#fees-and-carried-interest)
- [Web UI](#web-ui)
- [Excel Companion](#excel-companion)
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
- **Investment performance.** Record a fund commitment's capital calls, distributions and NAVs, and get DPI, RVPI, TVPI, IRR (matching Excel's XIRR) and time-weighted return as of any date, with NAV rolled forward between valuations.
- **Fees and carried interest.** Quarterly management fee schedules (committed capital during the investment period, net invested capital afterwards) and a European waterfall (return of capital, 8% preferred return, GP catch-up, 80/20 split), on realised cash or as if liquidated at NAV for accrued carry.
- **A web app, not just an API.** A responsive interface for every feature, with a one-click demo login, a hand-drawn SVG J-curve, light and dark themes and full keyboard support, written in plain JavaScript with no framework or build step.
- **Verified in Excel.** A companion workbook pulls performance, fees and the waterfall from the API with Power Query, recalculates every figure with Excel's own formulas (XIRR, SUMIFS, SUMPRODUCT) and flags any difference. All checks pass; a one-page report is generated from the same live data.
- **Concurrency-safe balances.** A test fires 10 simultaneous transfers at an account that can only afford 5. Before the fix, all 10 succeeded and €1,000 left an account holding €500. With optimistic locking and automatic retry, exactly 5 succeed and the books always balance.
- **Safe retries.** `POST /api/transfers` accepts an `Idempotency-Key`: money moves at most once per key, even across server crashes, thanks to a fencing token on each claim.
- **Immutable history.** Transfers are undone with compensating reversal entries, never by editing or deleting records.
- **Secure by default.** JWT authentication on every endpoint; users only ever see their own accounts, transfers and reconciliations.
- **Production-like testing.** All 139 tests run against a real PostgreSQL 19 container (Testcontainers), and the Flyway migrations are validated against the JPA entities on every run. GitHub Actions runs the suite on every push.

---

## Features

### Reconciliation
- Upload a statement for an account and period (`multipart/form-data`)
- Two-pass matching: by **reference** (transfer reference ID), then by **type + exact amount + value date within ±2 days** (settlement lag)
- Four outcomes per item: `MATCHED`, `AMOUNT_MISMATCH`, `MISSING_IN_LEDGER`, `MISSING_IN_STATEMENT`
- Net totals for both sides and the difference between them
- Strict CSV validation: every problem reported at once, each with its line number
- Saved runs that can be listed and re-opened later, exactly as they were

### Investment performance
- Fund investments with a commitment, capital calls (contributions), distributions and valuations
- Performance as of any date: paid-in, unfunded commitment, distributed, NAV, DPI, RVPI, TVPI, IRR, TWR
- IRR solved like Excel's XIRR (Newton's method with a bisection fallback), verified against Excel's documented example
- NAV rolled forward for cash flows since the last valuation; cost basis before the first valuation
- Time-weighted return by linked Modified Dietz between valuations

### Fees and carried interest
- Fee terms per investment: fee start, investment period end, two fee rates, hurdle, carry and catch-up
- Management fee accrued daily (ACT/365), reported by calendar quarter, pro-rated at the edges
- European waterfall with tier-by-tier LP and GP amounts and the effective carry rate
- Realised carry (distributions paid) or accrued carry (distributions + NAV)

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
| Frontend | Plain JavaScript (ES modules), CSS custom properties, SVG; served by Spring Boot, no build step |
| API Documentation | springdoc-openapi / Swagger UI |
| Testing | JUnit 5, Mockito, MockMvc, Spring Security Test, Testcontainers |
| Containers | Docker, Docker Compose |
| CI | GitHub Actions |
| Hosting | Render (Docker web service), Neon (serverless PostgreSQL) |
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
| Web app and API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| PostgreSQL | `localhost:5433` (user `postgres`, password `postgres`) |

PostgreSQL is exposed on **5433** so it does not clash with a locally installed PostgreSQL. Flyway creates the schema on first start.

The **Explore the demo** button needs the demo user, which the `demo` profile creates. Locally, either register your own user on the login page, or add `SPRING_PROFILES_ACTIVE: demo` to the app service's `environment` in `docker-compose.yaml`.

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

## Investment Performance

An investor in a private markets fund sees three kinds of events: **contributions** (capital calls), **distributions**, and periodic **valuations** (NAV). FinLedger stores them per investment and calculates performance on request, as of any date.

| Measure | Formula | Meaning |
|---|---|---|
| Paid-in | sum of contributions | Capital invested so far |
| Unfunded | commitment − paid-in | Capital still to be called |
| DPI | distributed ÷ paid-in | Cash returned ("realised") |
| RVPI | NAV ÷ paid-in | Value still in the fund ("unrealised") |
| TVPI | (distributed + NAV) ÷ paid-in | Total value per unit invested |
| IRR | rate where the present value of all flows plus NAV is zero (XIRR) | Money-weighted return |
| TWR | chained Modified Dietz returns between valuations | Time-weighted return |

**IRR or TWR?** In private equity the manager controls when capital is called and returned, so timing is part of their performance and IRR is the standard. In hedge funds investors control the timing, so TWR removes its effect.

**NAV roll-forward.** Valuations are usually quarterly. As of a date between valuations, NAV = last valuation + contributions since − distributions since, so a distribution is never counted both as cash and as remaining value. Before the first valuation, NAV is estimated at cost.

### Example

`GET /api/investments/1/performance?asOf=2022-06-30` for a €2m commitment with two capital calls (€1.5m), two distributions (€0.5m) and a €1.55m NAV:

```json
{
  "fundName": "Example Buyout Fund IV",
  "asOf": "2022-06-30",
  "commitment": 2000000.00,
  "paidIn": 1500000.00,
  "unfunded": 500000.00,
  "distributed": 500000.00,
  "nav": 1550000.00,
  "navBasis": "VALUATION",
  "dpi": 0.3333,
  "rvpi": 1.0333,
  "tvpi": 1.3667,
  "irr": 0.158151,
  "twr": 0.437061
}
```

The IRR equals Excel's `=XIRR()` on the same flows (15.82%). The calculator is plain Java, unit-tested against independently computed values and Excel's documented XIRR example.

---

## Fees and Carried Interest

The GP earns a **management fee** for running the fund and **carried interest** (a share of profit) for performing.

### Management fee

| Period | Basis | Typical rate |
|---|---|---|
| Investment period | Committed capital, even before it is called | 2% a year |
| Afterwards | Net invested capital (paid-in − distributed, floored at zero) | 1.5% a year |

Accrued daily (rate ÷ 365 × basis) and reported by calendar quarter. Each quarter is rounded to cents and the total is the sum of the quarters, so a schedule always adds up.

### European distribution waterfall

| Tier | LP | GP | Until |
|---|---|---|---|
| 1. Return of capital | 100% | | LPs have their paid-in capital back |
| 2. Preferred return | 100% | | LPs have earned the hurdle (e.g. 8% a year, compounded) |
| 3. GP catch-up | | 100% | The GP has its carry share (e.g. 20%) of all profit so far |
| 4. Carried interest split | 80% | 20% | Everything after that |

With a full catch-up, once profit is large enough the GP ends up with **exactly** its carry share of total profit: the hurdle decides *when* the GP starts sharing, not the final split. The catch-up needed is carry ÷ (catch-up rate − carry) × preferred return, a quarter of the preferred return for 20% carry.

| `basis` | Distributable cash | Answers |
|---|---|---|
| `REALISED` (default) | Distributions paid | How much carry has the GP earned? |
| `HYPOTHETICAL_LIQUIDATION` | Distributions + rolled-forward NAV | What is the accrued carry if the fund sold everything today? |

### Example

`GET /api/investments/1/waterfall?asOf=2025-01-01` for €1m paid in on 1 Jan 2020 and €2m distributed (8% hurdle, 20% carry, full catch-up):

```json
{
  "basis": "REALISED",
  "paidIn": 1000000.00,
  "preferredReturn": 469947.83,
  "distributable": 2000000.00,
  "tiers": [
    { "tier": "RETURN_OF_CAPITAL",      "lpAmount": 1000000.00, "gpAmount": 0 },
    { "tier": "PREFERRED_RETURN",       "lpAmount": 469947.83,  "gpAmount": 0 },
    { "tier": "GP_CATCH_UP",            "lpAmount": 0.00,       "gpAmount": 117486.96 },
    { "tier": "CARRIED_INTEREST_SPLIT", "lpAmount": 330052.17,  "gpAmount": 82513.04 }
  ],
  "lpTotal": 1800000.00,
  "gpCarry": 200000.00,
  "profit": 1000000.00,
  "effectiveCarryRate": 0.2000
}
```

### Simplifications

- Net invested capital treats distributions as returning capital first; a real fund tracks the cost of each realised investment.
- The preferred return compounds on each contribution until the as-of date; a full LPA calculation also stops accrual on capital already returned.
- One investment is treated as the whole fund (no fund-level aggregation or GP commitment).

---

## Web UI

The interface lives in [`src/main/resources/static`](src/main/resources/static) and is served by the same Spring Boot application, so there is one deployment, one URL and no CORS setup. It talks to the API exactly like any other client: a JWT from the login endpoint, then the documented REST calls.

| Screen | What it does |
|---|---|
| Login | One-click demo login, registration, and a notice when a sleeping server is waking up |
| Overview | Cash by currency, the latest reconciliation result, accounts and funds at a glance |
| Accounts | Balances, paginated and filterable history, credit, debit, transfer and reversal |
| Reconciliation | Drag-and-drop statement upload, a sample statement generated from the ledger, saved runs, and a report with breaks listed first |
| Funds | Performance KPIs and the J-curve as of any date, cash flows and valuations, fee terms and schedule, and the carry waterfall on either basis |

**Design principles**

- **Numbers first.** Amounts use tabular figures and are right-aligned so decimals line up; all formatting goes through one module, so money looks the same everywhere.
- **Colour means something.** One accent colour for actions; green, amber and red only for matched, warning and break.
- **Every state is designed.** Loading skeletons, empty states that say what to do next, errors with a retry button, and forms that keep what you typed when the server rejects it.
- **Accessible.** WCAG AA contrast in light and dark themes, visible focus, keyboard navigation (including the WAI-ARIA tabs pattern) and reduced motion when the system asks for it.
- **Safe by construction.** API data is never inserted as HTML, so it can't inject markup; transfers carry an idempotency key, so a double click can't move money twice.
- **Calculations stay on the server.** The UI formats what the API returns and never recomputes balances, returns or fees.

---

## Excel Companion

**[View the one-page report (PDF)](reports/FinLedger-report.pdf)**

Two deliverables in [`reports/`](reports):

| File | What it is |
|---|---|
| [`FinLedger-checks.xlsx`](reports/FinLedger-checks.xlsx) | Independent verification. Excel recalculates paid-in, DPI, RVPI, TVPI, IRR (`XIRR`), the quarterly management fees and every waterfall tier with its own formulas, and compares each figure with the API's. |
| [`FinLedger-report.pdf`](reports/FinLedger-report.pdf) | A one-page fund report: KPI tiles, the cumulative net cash flow J-curve, the fee schedule and the LP/GP carry split, all from live API data. |

**How it works**

- **Power Query** calls the API directly (`Web.Contents` with a bearer token from the login endpoint) for performance, fees, the waterfall and the cash-flow history, and turns the JSON into Excel tables.
- The **Checks** sheet looks up the API's values (`XLOOKUP`) next to Excel's own calculations and shows `OK` or `DIFF` for each; a summary cell reports *All checks pass*.
- **Data → Refresh All** re-fetches everything for the as-of date on the Inputs sheet and re-runs every check.

To use it: log in (against the [live demo](#try-it-live) or a local instance), paste the `accessToken` into `Inputs!B11`, then **Refresh All**. `ApiBaseUrl` on the Inputs sheet points at the live demo; change it to `http://localhost:8080` to run against your own instance. (The token cell is left empty in the repository.)

One detail the checks surface: a 2% fee on €2m is €40,000 a year, but the four quarterly amounts sum to **€39,999.99**, because each quarter is rounded to cents on its own. FinLedger reports the total as the sum of the rounded quarters, so a fee notice always adds up line by line.

---

## Architecture

Layered: **Controller → Service → Repository**, with a non-transactional retry/idempotency layer in front of the transactional services, and a pure (framework-free) reconciliation engine.

```mermaid
flowchart TD
    Client["Client<br/>Web UI / Swagger UI / Excel / curl"]
    SEC["Spring Security<br/>JWT validation"]

    subgraph API["Controllers"]
        AUC[AuthController]
        AC[AccountController]
        TC[TransactionController]
        TRC[TransferController]
        RC[ReconciliationController]
        IC[InvestmentController]
        FC[FeeController]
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
        IS[InvestmentService]
        FS[FeeService]
    end

    subgraph PURE["Domain logic (plain Java)"]
        P[StatementCsvParser]
        E[ReconciliationEngine]
        PC[PerformanceCalculator + Xirr]
        FEE[ManagementFeeCalculator + WaterfallCalculator]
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
    IC --> IS --> PC
    FC --> FS --> FEE
    FS --> PC
    SERVICE --> DB
    ITS --> DB
```

The retry layer is deliberately **not** `@Transactional`: after an optimistic-lock conflict the transaction is rolled back, so a retry must start a new one that re-reads fresh balances.

The reconciliation engine, the CSV parser, the performance calculator and the fee calculators have no Spring or database dependencies, so their rules are unit-tested in milliseconds.

---

## Database Design

```mermaid
erDiagram
    USERS ||--o{ ACCOUNTS : owns
    ACCOUNTS ||--o{ TRANSACTIONS : has
    USERS ||--o{ IDEMPOTENCY_KEYS : sends
    ACCOUNTS ||--o{ RECONCILIATION_RUNS : reconciled_in
    RECONCILIATION_RUNS ||--o{ RECONCILIATION_ITEMS : contains
    USERS ||--o{ FUND_INVESTMENTS : owns
    FUND_INVESTMENTS ||--o{ INVESTMENT_CASH_FLOWS : has
    FUND_INVESTMENTS ||--o{ INVESTMENT_VALUATIONS : has
    FUND_INVESTMENTS ||--o| INVESTMENT_FEE_TERMS : governed_by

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
    FUND_INVESTMENTS {
        bigint id PK
        bigint user_id FK
        varchar fund_name
        varchar currency
        numeric commitment
    }
    INVESTMENT_CASH_FLOWS {
        bigint id PK
        bigint investment_id FK
        date flow_date
        varchar type "CONTRIBUTION or DISTRIBUTION"
        numeric amount
    }
    INVESTMENT_VALUATIONS {
        bigint id PK
        bigint investment_id FK
        date valuation_date "unique per investment"
        numeric nav
    }
    INVESTMENT_FEE_TERMS {
        bigint investment_id PK "one set per investment"
        date investment_period_end
        numeric investment_period_rate
        numeric post_investment_period_rate
        numeric hurdle_rate
        numeric carry_rate
        numeric catch_up_rate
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
| `V8__fund_investments.sql` | Fund investments, cash flows and valuations |
| `V9__fee_terms.sql` | Fee terms per investment |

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
| `POST` | `/api/investments` | Create a fund investment (commitment) | `201` |
| `GET` | `/api/investments` | Your investments | `200` |
| `GET` | `/api/investments/{id}` | One investment | `200` |
| `POST` | `/api/investments/{id}/cash-flows` | Record a contribution or distribution | `201` |
| `GET` | `/api/investments/{id}/cash-flows` | Cash flows, oldest first | `200` |
| `POST` | `/api/investments/{id}/valuations` | Record a NAV (one per date) | `201` |
| `GET` | `/api/investments/{id}/valuations` | Valuations, oldest first | `200` |
| `GET` | `/api/investments/{id}/performance?asOf=` | DPI, RVPI, TVPI, IRR, TWR (default: today) | `200` |
| `PUT` | `/api/investments/{id}/fee-terms` | Set or replace fee terms | `200` |
| `GET` | `/api/investments/{id}/fee-terms` | Read fee terms | `200` |
| `GET` | `/api/investments/{id}/fees?from=&to=` | Management fee schedule by quarter | `200` |
| `GET` | `/api/investments/{id}/waterfall?asOf=&basis=` | LP/GP split by tier, realised or accrued carry | `200` |

### Errors

| Status | When |
|---|---|
| `400` | Insufficient funds, currency mismatch, invalid data or parameters, invalid statement file (with `details`), reversing a reversal |
| `401` | Missing, malformed, expired or forged token; wrong login |
| `404` | Not found, **or belongs to another user** |
| `409` | Repeated concurrent conflict, already reversed, username taken, idempotency key in progress, duplicate valuation date |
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
| `XirrTest` | Unit | Excel's documented XIRR example, 365-day convention, losses, extreme returns |
| `PerformanceCalculatorTest` | Unit | Multiples, NAV roll-forward, cost basis, IRR and TWR against reference values |
| `InvestmentIntegrationTest` | Integration | Same fund through the API, past as-of dates, ordering, validation, ownership |
| `ManagementFeeCalculatorTest` | Unit | Quarterly schedule across the investment period end, pro-rating, fee start, floors |
| `WaterfallCalculatorTest` | Unit | Preferred return, full and partial catch-up, below hurdle, losses, no catch-up, every cent allocated |
| `FeeIntegrationTest` | Integration | Worked examples through the API, realised vs accrued carry, validation, ownership |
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
| `JwtSecretGuardTest` | Unit | Production refuses the development secret and secrets shorter than 32 bytes |
| `HealthEndpointTest` | Integration | `/actuator/health` is public and reports `UP` without details |
| `DemoDataLoaderTest` | Integration | Demo data is seeded with the expected balances and resets cleanly on restart |
| `StaticUiTest` | Integration | UI files are public; the API still requires a token |
| `FinLedgerApplicationTests` | Smoke | Application context loads |

```text
139 tests passing
```

A shared `DatabaseCleaner` empties every table before each test, so no test depends on which ones ran before it. (This was added after CI caught a test that only passed in Windows' alphabetical test order.)

---

## Key Design Decisions

### Conservative reconciliation
Matching by reference first, then by exact amount within a settlement window, and never pairing different amounts without a reference. False matches hide problems; flagged breaks are cheap to check. The engine is pure and deterministic: the same inputs always produce the same report.

### A web UI without a framework
The interface is plain JavaScript modules served as static files by Spring Boot. There's no Node toolchain, no build step and no second deployment, and the whole UI is small enough to read in an afternoon. A small helper builds every element through the DOM API instead of HTML strings, which rules out markup injection from API data.

### Performance calculated on request
Metrics are derived from stored events every time, never saved, so any as-of date (including past ones) gives a consistent answer, and correcting an event corrects every report.

### IRR like Excel, TWR like the industry
XIRR uses Excel's convention (365-day years from the first flow) so results can be checked in a spreadsheet. Newton's method converges fast; bisection guarantees an answer when Newton doesn't. TWR uses linked Modified Dietz, the standard approximation when valuations are periodic rather than daily.

### Waterfall rules in one place
`FeeTerms` validates the cross-field rules (catch-up above carry, dates in order) when it is created, so the API, the calculators and the tests can never disagree about what valid terms are. LP totals are computed as distributable minus GP carry, so every cent is allocated even after rounding.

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
- **Free-tier hosting.** The live demo sleeps when idle, so the first request after a quiet period is slow.
- **HS256 shared secret.** Fine for a single service; a multi-service setup would use RS256 with key rotation.

---

## Roadmap

- Break workflow: mark breaks as investigated/resolved with comments
- Observability: Prometheus metrics and Grafana dashboards (Actuator health is already exposed)
- Break workflow in the UI: resolve breaks with comments from the reconciliation report

---

## Author

**pkonto04** · https://github.com/pkonto04