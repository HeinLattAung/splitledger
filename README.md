# SplitLedger

[![CI](https://github.com/HeinLattAung/Expense-Tracker-/actions/workflows/ci.yml/badge.svg)](https://github.com/HeinLattAung/Expense-Tracker-/actions/workflows/ci.yml)

A REST API for splitting shared expenses within groups — who paid, who owes what, and the fewest payments that settle everyone up. Built with Spring Boot 4, PostgreSQL and Redis, with a focus on correct money handling, safe retries and reliable event publishing.

## Key engineering features

### JWT authentication
- Stateless Spring Security: no sessions, CSRF, form login or HTTP Basic. Every request carries `Authorization: Bearer <token>`.
- Tokens are HS256-signed with [jjwt](https://github.com/jwtk/jjwt), carry the user id and email, and expire after 1 hour (`JwtService`, `JwtAuthenticationFilter`).
- Passwords are hashed with BCrypt. A wrong password and an unknown email return the same 401, and the unknown-email path still runs a hash comparison so both take similar time.
- The app refuses to start with a signing key shorter than 256 bits.

### Group roles and resource-level authorization
- Each group member is an `OWNER` or a `MEMBER`. The creator becomes `OWNER` in the same transaction that creates the group.
- Only an owner can add members; only members can see a group or its expenses, balances and settlements (otherwise `403`).
- Checks live in the services (`GroupService`, `ExpenseService`, `BalanceService`, `SettlementService`), which take the caller's id from the token, so a controller can't skip them by accident.

### Money: `BigDecimal` splits that always add up
- Amounts are `NUMERIC(19, 4)` in PostgreSQL and `BigDecimal` in Java; there is no floating point anywhere. API amounts are limited to 2 decimal places, and finer values are rejected with `400` rather than rounded.
- **`EQUAL` split** (`SplitCalculator`): each share is `total / N` rounded **down** to the cent, and the leftover cents (always fewer than N) go out one each — payer first, then the remaining participants in order. `100.00 / 3` → `33.34, 33.33, 33.33`. Shares never differ by more than one cent and always sum to exactly the total.
- **`EXACT` split**: each share must be non-negative and the shares must sum to exactly the total, otherwise `400`.
- **Zero-sum balances** (`BalanceService`): `net = expenses paid − shares owed + settlements paid − settlements received`. Because every expense's splits sum to its total and every settlement moves the same amount out of one balance and into another, a group's balances always sum to zero. The four sums are computed with `GROUP BY` queries in the database (`BalanceQueryRepository`).

### Debt simplification: exact subset search with greedy fallback
`DebtSimplifier` turns net balances into the fewest payments that settle everyone:

1. Convert balances to whole cents (`long`) and drop zeros; input that doesn't sum to zero is rejected.
2. A group of *k* people whose balances sum to zero can always be settled in *k − 1* payments. So the minimum overall is *N − G*, where *G* is the largest number of disjoint zero-sum groups the *N* people can be split into.
3. Find *G* with dynamic programming over subsets (bitmasks), then settle each group by repeatedly matching the largest debtor with the largest creditor.

Plain greedy is not always optimal — for balances `−6, −5, −3, +1, +6, +7` it needs 5 payments, while 4 are enough. The exact search is O(2ⁿ·n), so it runs for up to 16 people with non-zero balances; larger groups fall back to greedy (still settles everyone, in at most *N − 1* payments). Results are deterministic, and the test suite checks them against an independent brute-force search on 200 random groups.

### Redis-backed `Idempotency-Key`
`IdempotencyFilter` makes `POST /api/groups/{groupId}/expenses` and `POST /api/groups/{groupId}/settlements` safe to retry when the client sends an `Idempotency-Key` header (requests without it are untouched):

| Situation | Response |
|---|---|
| New key | Reserved in Redis (`SET NX`, 2-minute lock), request runs once; a `2xx` response is stored for 24 hours |
| Same key, same payload, finished | Stored status and body replayed with `Idempotent-Replayed: true`; nothing is written to PostgreSQL |
| Same key, different payload or endpoint | `409 Conflict` |
| Same key while the first request is still running | `409 Conflict` with `Retry-After: 1` |
| Redis unavailable | `503` with `Retry-After: 5`; nothing is written |

- Keys are scoped per user, so one user can never replay another's response.
- The payload fingerprint is SHA-256 over method, path and the body as canonical JSON (sorted keys, exact decimals), so reformatted JSON still matches.
- Only `2xx` responses are stored. Failures release the key, so a client can fix the request and retry with the same key.
- Completing or releasing a key is a Lua compare-and-set, so a request can only ever change its own reservation.

### Transactional outbox with `FOR UPDATE SKIP LOCKED`
- `ExpenseService.createExpense` and `SettlementService.recordSettlement` write an `EXPENSE_CREATED` / `SETTLEMENT_RECORDED` row to `outbox_events` **in the same transaction** as the business data. `OutboxEventRecorder` uses `Propagation.MANDATORY`, so it cannot run outside the caller's transaction.
- `OutboxPoller` (`@Scheduled`, configurable) claims batches with `SELECT … FOR UPDATE SKIP LOCKED`, hands each event to an `OutboxEventPublisher`, and marks it `PROCESSED`. A failed publish increments `retry_count` and records `last_error`; after `max-retries` the row becomes `FAILED`.
- **Why `SKIP LOCKED`:** rows claimed by one instance stay locked until its transaction commits, and other instances' identical queries skip them instead of waiting. Several app instances can poll at once and each gets a different batch. If an instance crashes, its transaction rolls back and the rows become claimable again.
- Delivery is at-least-once; consumers can drop duplicates by the event id. The included `LoggingOutboxEventPublisher` logs each event — replace it with a real publisher (message broker, webhook, …).

### Testing
- **Unit and slice tests (`*Test`, 346 tests)** — services with Mockito, controllers with `@WebMvcTest` running through the real security setup, the idempotency filter against an in-memory store. They need neither PostgreSQL, Redis nor Docker.
- **Integration tests (`*IT`, 15 tests)** — the full application on a random port against PostgreSQL 17 in Docker via Testcontainers (`@ServiceConnection`):
  - `FlywayMigrationIT` — all four migrations apply; tables, column types and database constraints are as expected.
  - `ExpenseLifecycleIT` — register → log in → group → members → `EQUAL` and `EXACT` expenses → balances and transfers → settlement → `PENDING` outbox rows.
  - `TransactionRollbackIT` — when the outbox insert hits a real constraint violation at the end of the transaction, no expense, split, settlement or outbox row remains.

All errors are returned as RFC 7807 `ProblemDetail` JSON (`GlobalExceptionHandler`, plus `ProblemDetailSecurityHandler` for `401`/`403` raised in the security filter chain).

## Tech stack

| | |
|---|---|
| Language / framework | Java 21, Spring Boot 4.1.3 (Spring MVC, Spring Security, Spring Data JPA / Hibernate, Bean Validation, Spring Data Redis) |
| Database | PostgreSQL 17, schema managed by Flyway |
| Cache / idempotency store | Redis 7 |
| Auth | JWT (jjwt 0.13), BCrypt |
| Testing | JUnit 5, Mockito, AssertJ, MockMvc, Testcontainers 2 |
| Build | Maven (wrapper included) |

## Project layout

```
src/main/java/com/splitledger
├── SplitLedgerApplication.java
├── auth/                 POST /api/auth/register, /login — AuthService, DTOs
├── security/             SecurityConfig, JwtService, JwtAuthenticationFilter, 401/403 ProblemDetail handler
├── user/                 User entity and repository
├── group/                Groups and memberships (OWNER / MEMBER), GroupService
├── expense/              Expenses and splits, SplitCalculator, ExpenseService
├── settlement/           Settlements between members, SettlementService
├── balance/              Net balances, DebtSimplifier, BalanceQueryRepository
├── outbox/               Outbox entity, recorder, poller, processor, publisher interface
├── health/               GET /api/health (database check)
└── common/
    ├── error/            GlobalExceptionHandler and shared exceptions
    └── idempotency/      IdempotencyFilter and the Redis store

src/main/resources
├── application.yml
└── db/migration/         V1 core tables · V2 user credentials · V3 settlements · V4 outbox_events

src/test/java/com/splitledger
├── …/*Test.java          unit and @WebMvcTest slice tests, per package
└── it/                   Testcontainers integration tests (*IT.java)
```

## Running locally

**Prerequisites:** JDK 21 and Docker. Maven is not needed; use the included `./mvnw` wrapper.

1. Start PostgreSQL and Redis:
   ```bash
   docker compose up -d
   ```
2. Run the application on <http://localhost:8080>. Flyway applies the migrations on startup.
   ```bash
   ./mvnw spring-boot:run
   ```
3. Check it's up:
   ```bash
   curl http://localhost:8080/api/health
   ```
   → `{"status":"UP","db":"UP"}`

`application.yml` contains a JWT signing key **for local development only**. Set `SPLITLEDGER_JWT_SECRET` (a Base64 key of at least 256 bits) anywhere else.

### Tests

Unit and slice tests (no Docker needed):
```bash
./mvnw clean test
```

Unit tests plus the Testcontainers integration tests (Docker must be running; without it the `*IT` tests are skipped):
```bash
./mvnw verify
```

Surefire runs `*Test` classes during `test`; Failsafe runs `*IT` classes during `integration-test`, so `./mvnw test` never touches Docker.

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs `./mvnw verify` — unit and integration tests — on every push to `main` and on every pull request.

### Configuration

| Property | Default | Purpose |
|---|---|---|
| `splitledger.jwt.secret` | dev key / `SPLITLEDGER_JWT_SECRET` | HMAC signing key (Base64, ≥ 256 bits) |
| `splitledger.jwt.expiration` | `1h` | Token lifetime |
| `splitledger.idempotency.ttl` | `24h` | How long a completed response can be replayed |
| `splitledger.idempotency.lock-ttl` | `2m` | How long an in-flight reservation lives |
| `splitledger.outbox.poller.enabled` | `true` | Turns the outbox poller on or off |
| `splitledger.outbox.poller.interval` | `PT5S` | Delay between polls |
| `splitledger.outbox.batch-size` | `50` | Events claimed per transaction |
| `splitledger.outbox.max-retries` | `5` | Failed attempts before an event becomes `FAILED` |

## API

Every endpoint except health, register and login requires `Authorization: Bearer <token>`.

| Method | Path | Description | Success |
|---|---|---|---|
| `GET` | `/api/health` | Application and database status (`503` if the database is down) | `200` |
| `POST` | `/api/auth/register` | `email`, `password` (8–72 chars), `fullName`, `defaultCurrency` → token and user | `201` |
| `POST` | `/api/auth/login` | `email`, `password` → token and user | `200` |
| `POST` | `/api/groups` | Create a group: `name`, optional `description` and `currency` (defaults to the creator's) | `201` |
| `GET` | `/api/groups` | Groups the caller belongs to, with their role | `200` |
| `GET` | `/api/groups/{groupId}` | Group details and members (members only) | `200` |
| `POST` | `/api/groups/{groupId}/members` | Add a registered user by `email` (owners only) | `201` |
| `POST` | `/api/groups/{groupId}/expenses` | Create an expense (supports `Idempotency-Key`) | `201` |
| `GET` | `/api/groups/{groupId}/expenses` | List expenses with splits, newest first | `200` |
| `GET` | `/api/groups/{groupId}/balances` | Net balance per member and suggested transfers | `200` |
| `POST` | `/api/groups/{groupId}/settlements` | Record a payment between two members (supports `Idempotency-Key`) | `201` |
| `GET` | `/api/groups/{groupId}/settlements` | List settlements, newest first | `200` |

Common error statuses: `400` validation or business-rule failure, `401` missing or invalid token, `403` not a member / not an owner, `404` unknown group or user, `409` duplicate or idempotency conflict.

### Example requests

Create an expense split equally among all members (omit `participantUserIds` to include everyone; the currency is always the group's):
```json
POST /api/groups/{groupId}/expenses
Idempotency-Key: 7f9c2e1a-dinner

{
  "description": "Dinner",
  "totalAmount": 100.00,
  "expenseDate": "2026-11-29",
  "paidByUserId": "…",
  "splitType": "EQUAL"
}
```

The same with exact amounts (`EXACT` uses `splits`, which must add up to `totalAmount`):
```json
{
  "description": "Tickets",
  "totalAmount": 60.00,
  "expenseDate": "2026-11-29",
  "paidByUserId": "…",
  "splitType": "EXACT",
  "splits": [
    { "userId": "…", "amount": 10.00 },
    { "userId": "…", "amount": 20.00 },
    { "userId": "…", "amount": 30.00 }
  ]
}
```

Record a settlement (`payerId` and `payeeId` must be different members; `note` is optional):
```json
POST /api/groups/{groupId}/settlements

{
  "payerId": "…",
  "payeeId": "…",
  "amount": 56.66,
  "settlementDate": "2026-11-29",
  "note": "bank transfer"
}
```

Balances response:
```json
{
  "groupId": "…",
  "currency": "EUR",
  "balances": [
    { "userId": "…", "fullName": "Alice", "netBalance": 56.66 },
    { "userId": "…", "fullName": "Bob",   "netBalance": 6.67 },
    { "userId": "…", "fullName": "Carol", "netBalance": -63.33 }
  ],
  "suggestedTransfers": [
    { "fromUserId": "…", "fromName": "Carol", "toUserId": "…", "toName": "Alice", "amount": 56.66 },
    { "fromUserId": "…", "fromName": "Carol", "toUserId": "…", "toName": "Bob",   "amount": 6.67 }
  ]
}
```

## Author

Hein Latt Aung
