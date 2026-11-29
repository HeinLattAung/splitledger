# SplitLedger

[![CI](https://github.com/HeinLattAung/splitledger/actions/workflows/ci.yml/badge.svg)](https://github.com/HeinLattAung/splitledger/actions/workflows/ci.yml)

An app for splitting shared expenses within groups — who paid, who owes what, and the fewest payments that settle everyone up. A Spring Boot 4 REST API (PostgreSQL, Redis) with a mobile-first Vue 3 web app, built with a focus on correct money handling, safe retries and reliable event publishing.

**Live demo:** <https://splitledger-kohl.vercel.app>. Sign in as `alex@demo.splitledger.test` with the password `demo-pass-123`. The API runs on Render's free plan, so the first request after a quiet spell can take about a minute while it wakes up.

<p align="center">
  <img src="docs/demo.gif" width="300" alt="Walkthrough on a phone: the groups list, a group's balances and expenses, adding an expense with a live split preview, payments combined per person, the spending profile, and switching to dark mode.">
</p>

## The web app

`frontend/` is a Vue 3 + TypeScript single-page app (Vite, Vue Router), designed mobile-first with a sidebar layout on wide screens and light and dark themes:

- **Groups** — what you're owed and owe across all groups, and each group's status in a sentence ("Thura owes you €56.66"). Each group has an icon, chosen when it's created or guessed from its name.
- **Group page** — who owes what, the fewest payments to settle up (**Record payment**, with **Undo**), and the expense list.
- **Add / edit expense** — split equally or by exact amounts, with a live preview that uses the backend's rounding rule ("you take the extra cent because you paid") and a running "still to share out" total. Creating sends an `Idempotency-Key`; editing sends the expense's `version`, and if someone else saved first the sheet reloads their version, says who changed it and highlights what changed.
- **Activity** — everything that happened, across groups or filtered to one, with paging.
- **Payments** — one line per person, netted across every group, with each group's payment (or all of them at once) a tap away.
- **Profile: My money** — a personal money manager, separate from the groups: record income and expenses with a category, a note and the date and time; see your total balance and the period's income and expenses (week, month, year or all time, stepping back through earlier periods); a summary by category; and the history grouped by day, filtered by type and category and searchable by note.
- **Profile: Edit profile** — change your name, email and usual currency (a new email needs your current password, since it's how you sign in), or your password.
- **Profile: Group spending** — your share of the groups' spending by day, week (bar chart) and month (calendar), a monthly budget, and where the money went. Profile also sets the colour theme (automatic, light or dark).
- **Invites** — owners make a link to copy or share; opening it signed out leads through sign-up and straight into the group.

### Screenshots

| Groups | Group | Payments | Profile |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/phone-groups.png" width="190" alt="Groups list with totals owed and owing"> | <img src="docs/screenshots/phone-group.png" width="190" alt="Lisbon trip group: who owes what and settle-up payments"> | <img src="docs/screenshots/phone-payments.png" width="190" alt="Payments combined per person, with one person's groups opened"> | <img src="docs/screenshots/phone-profile.png" width="190" alt="Weekly spending chart and money management"> |

On wide screens the tab bar becomes a sidebar and the group page uses two columns. Every screen also has a dark theme.

<img src="docs/screenshots/desktop-group.png" alt="Group page on a laptop: balances and settle-up beside the expense list">

| Sign in | Dark theme |
|:---:|:---:|
| <img src="docs/screenshots/desktop-signin.png" alt="Sign-in page with the introduction beside the form"> | <img src="docs/screenshots/desktop-payments-dark.png" alt="Payments page in the dark theme"> |

Payments, Profile and the all-groups activity feed are assembled in the browser from the per-group endpoints, and the monthly budget is stored on the device; dedicated API endpoints for these are a natural next step.

## The mobile app

`mobile/` is a React Native app built with [Expo](https://expo.dev) and TypeScript, talking to the same API as the web app. So far it has sign in and sign up (the session is kept in the phone's secure storage); your groups with what you're owed and owe; creating a group (with an icon that follows its name) and adding people by email; a group's balances and expenses, where you add, edit or delete an expense with an equal or exact split and a live preview of each share; settling up, with the fewest payments for each group and a Payments tab that shows each person once across groups, both with Undo; and My money in Profile, the personal money manager: total balance, income and expenses for a week, month, year or all time, adding and editing entries with a category, note, date and time, a summary by category, and the history with type, category and note filters; Group spending, with your share by day, week and month, a monthly budget and where the money went; editing your profile and password; an Activity tab for all groups or one; and invite links, which the owner makes, shares or copies and stops (they open the website, so they work for anyone), plus a Join screen for links you receive. It uses the same Periwinkle design, with light and dark themes.

It imports the web app's framework-free helpers (money formatting, group status sentences, group icons) from `frontend/src` through an `@web/*` alias, so both apps share one tested copy of that logic.

Try it on an Android phone:

1. Install **Expo Go** from the Play Store.
2. Start the app's development server:
   ```bash
   cd mobile && npm install && npx expo start
   ```
3. Scan the QR code it shows with Expo Go. Your phone and computer need to be on the same Wi-Fi (or add `--tunnel`).

It uses the live API by default. To use a backend on your computer instead, start it with `EXPO_PUBLIC_API_URL=http://<your computer's network address>:8080/api npx expo start`; on a phone, `localhost` means the phone itself. `npm run web` shows the app in a browser against the local API; start the API with `SPLITLEDGER_CORS_ORIGINS=http://localhost:8081,http://localhost:5173` so it accepts that origin (and keeps accepting the web app's). Cross-origin requests are off by default, because the web app's proxies forward the page's origin.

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
- Every write records an event in `outbox_events` **in the same transaction** as the business data: `EXPENSE_CREATED`, `EXPENSE_UPDATED`, `EXPENSE_DELETED`, `SETTLEMENT_RECORDED`, `SETTLEMENT_DELETED` and `MEMBER_JOINED`. `OutboxEventRecorder` uses `Propagation.MANDATORY`, so it cannot run outside the caller's transaction.
- `OutboxPoller` (`@Scheduled`, configurable) claims batches with `SELECT … FOR UPDATE SKIP LOCKED`, hands each event to an `OutboxEventPublisher`, and marks it `PROCESSED`. A failed publish increments `retry_count` and records `last_error`; after `max-retries` the row becomes `FAILED`.
- **Why `SKIP LOCKED`:** rows claimed by one instance stay locked until its transaction commits, and other instances' identical queries skip them instead of waiting. Several app instances can poll at once and each gets a different batch. If an instance crashes, its transaction rolls back and the rows become claimable again.
- Delivery is at-least-once; consumers can drop duplicates by the event id. The included `LoggingOutboxEventPublisher` logs each event — replace it with a real publisher (message broker, webhook, …).

### Editing expenses safely: optimistic locking
- `PUT /api/groups/{groupId}/expenses/{expenseId}` replaces an expense and its splits; `DELETE` removes it. Only the person who added it, the payer, or a group owner may do either.
- The client sends the `version` it last read. If the expense changed since, the edit is rejected with `409` instead of silently overwriting someone else's change.
- `ExpenseService` takes a `PESSIMISTIC_FORCE_INCREMENT` lock right after the version check, so two edits sent at the same moment can't both win: the second waits for the row lock, then fails its version check with `409`. `GroupFeaturesIT` fires two edits in parallel and asserts exactly one `200` and one `409`.
- A recorded payment can be undone (`DELETE …/settlements/{settlementId}`) by the payer, the payee, whoever recorded it, or a group owner. Balances update immediately, since they are always computed from what remains.

### Invite links
- An owner creates a link (`POST /api/groups/{groupId}/invites`, valid 1–30 days, default 7); anyone with an account can preview and accept it, joining as `MEMBER`. Owners can revoke a link at any time.
- The code is 192 bits from `SecureRandom`, returned **once**; only its SHA-256 hash is stored (`group_invites.code_hash`), so a database leak doesn't expose working links.
- Unknown, expired and revoked codes all return the same `404`, so the API never reveals which codes once existed. Accepting a link for a group you're already in is a no-op.

### Activity feed
- `GET /api/groups/{groupId}/activity` lists who did what, newest first — expenses added, edited and deleted, payments recorded and undone, members joining.
- It reads the outbox, which every write already fills inside its own transaction, so the feed can never disagree with the data. V5 added `group_id` and `actor_id` columns (backfilled from older events) and an index for the query.
- Paging is keyset-based: each page returns `nextBefore`, and the next page continues strictly before that event on `(created_at, id)`, so pages stay stable while new events arrive.

### Personal money manager

`/api/me/transactions` keeps each user's own income and expenses, separate from group splitting. Entries are private: another user's id returns the same 404 as one that doesn't exist. Categories are validated against the type (Salary is income only, Food is an expense only, Other is either). The history is filtered in the database (type, category, time range, a case-insensitive note search with `%` and `_` matched literally) and paged with a keyset cursor on `(occurred_at, id)`, the same way as the activity feed. The summary returns income, expenses and net for a period, totals per category, and the all-time balance, from one grouped query per range.

### API documentation
Interactive docs via [springdoc-openapi](https://springdoc.org): Swagger UI at `/swagger-ui.html` and the OpenAPI spec at `/v3/api-docs`. Use **Authorize** with a token from login to try protected endpoints.

### Testing
- **Unit and slice tests (`*Test`, 370 tests)** — services with Mockito, controllers with `@WebMvcTest` running through the real security setup, the idempotency filter against an in-memory store. They need neither PostgreSQL, Redis nor Docker.
- **Integration tests (`*IT`, 22 tests)** — the full application on a random port against PostgreSQL 17 in Docker via Testcontainers (`@ServiceConnection`):
  - `FlywayMigrationIT` — all five migrations apply; tables, column types and database constraints are as expected.
  - `ExpenseLifecycleIT` — register → log in → group → members → `EQUAL` and `EXACT` expenses → balances and transfers → settlement → `PENDING` outbox rows.
  - `TransactionRollbackIT` — when the outbox insert hits a real constraint violation at the end of the transaction, no expense, split, settlement or outbox row remains.
  - `GroupFeaturesIT` — editing and deleting expenses (including two simultaneous edits), undoing payments, invite links end to end, activity paging, and the OpenAPI docs.

All errors are returned as RFC 7807 `ProblemDetail` JSON (`GlobalExceptionHandler`, plus `ProblemDetailSecurityHandler` for `401`/`403` raised in the security filter chain).

## Tech stack

| | |
|---|---|
| Language / framework | Java 21, Spring Boot 4.1.3 (Spring MVC, Spring Security, Spring Data JPA / Hibernate, Bean Validation, Spring Data Redis) |
| Database | PostgreSQL 17, schema managed by Flyway |
| Cache / idempotency store | Redis 7 |
| Auth | JWT (jjwt 0.13), BCrypt |
| API docs | springdoc-openapi 3 (Swagger UI) |
| Frontend | Vue 3, TypeScript, Vite, Vue Router, Rubik (self-hosted) |
| Testing | JUnit 5, Mockito, AssertJ, MockMvc, Testcontainers 2; Vitest for the frontend |
| Build | Maven (wrapper included); npm for the frontend |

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
├── invite/               Invite links: GroupInvite, InviteService
├── activity/             Group activity feed read from the outbox
├── outbox/               Outbox entity, recorder, poller, processor, publisher interface
├── health/               GET /api/health (database check)
└── common/
    ├── error/            GlobalExceptionHandler and shared exceptions
    ├── idempotency/      IdempotencyFilter and the Redis store
    └── openapi/          OpenAPI / Swagger UI configuration

src/main/resources
├── application.yml
└── db/migration/         V1 core tables · V2 user credentials · V3 settlements · V4 outbox_events
                          · V5 activity columns and group_invites

src/test/java/com/splitledger
├── …/*Test.java          unit and @WebMvcTest slice tests, per package
└── it/                   Testcontainers integration tests (*IT.java)

frontend/src
├── api/                  Typed API client (ProblemDetail errors, Idempotency-Key) and response types
├── views/                Sign in, Groups, Group, Activity, Payments, Profile, Join
├── components/           Menu bar, bottom sheet, expense / invite / new-group sheets, payment rows, toasts
├── lib/                  Money and split maths (mirrors the backend), dates, activity sentences, spending totals,
│                         payments, group icons, theme
└── styles/               Design tokens (light and dark), base elements, shared components, layout

mobile
├── app/                  Screens, routed by file (Expo Router): sign-in, (tabs)/groups, activity, payments and
│                         profile, new-group, groups/[id] with expense and add-person, join
└── src/                  API client, secure session storage, theme tokens, shared components, My money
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
4. Explore the API in your browser at <http://localhost:8080/swagger-ui.html>.
5. Start the web app (Node.js 20 or newer) and open <http://localhost:5173>. Vite proxies `/api` to the backend on port 8080.
   ```bash
   cd frontend
   ```
   ```bash
   npm install
   ```
   ```bash
   npm run dev
   ```
6. Optional: load demo accounts, groups and expenses so there's something to look at. Run it from the project root; it prints the demo sign-in when it finishes.
   ```bash
   node scripts/seed-demo.mjs
   ```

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

Frontend lint (ESLint), formatting check (Prettier), unit tests (split and money maths, activity sentences, spending totals, group icons, payments per person) and the type-checked production build:
```bash
cd frontend && npm run lint && npm run format:check && npm test && npm run build
```

End-to-end tests ([Playwright](https://playwright.dev), in `frontend/e2e/`) drive the real web app and API in a phone-sized browser: a new user signs up, creates a group, adds a friend, splits €30.01 (checking that the payer takes the extra cent), records the payment and undoes it; someone without an account joins a group from an invite link; and a wrong password shows a clear message. With the API and web app running locally (Playwright starts them if they aren't), and Google Chrome installed:
```bash
cd frontend && npm run test:e2e
```

`npm run format` formats the frontend code with Prettier, and `npm run lint:fix` fixes what ESLint can.

`npm run screenshots` re-takes the README screenshots and `docs/demo.gif` from the app running locally with demo data (it needs Google Chrome and ffmpeg).

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) runs `./mvnw verify` (unit and integration tests), the frontend's lint, formatting check, tests, type-check and build, and the Playwright end-to-end tests against PostgreSQL and Redis service containers, on every push to `main` and on every pull request.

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

## Deployment

The API, PostgreSQL and Redis run on [Render](https://render.com); the web app runs on [Vercel](https://vercel.com).

| File | What it does |
|---|---|
| [`Dockerfile`](Dockerfile) | Builds the API with the Maven wrapper and runs it on a Java 21 runtime as a non-root user, with the heap sized for a 512 MB container. |
| [`render.yaml`](render.yaml) | Render Blueprint: the API (Docker), a PostgreSQL database and a Redis-compatible Key Value store. It wires the database and Redis settings into the API and generates the JWT signing key. |
| [`frontend/vercel.json`](frontend/vercel.json) | Sends `/api/*` from the web app to the API on Render, so the browser only ever talks to one origin (no CORS), and serves `index.html` for every page route. |

The API reads its settings from environment variables, with local defaults: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `REDIS_HOST`, `REDIS_PORT`, `SPLITLEDGER_JWT_SECRET` and `PORT`.

To deploy a copy:

1. In Render, choose **New > Blueprint** and pick this repository. Render creates `splitledger-api`, `splitledger-db` and `splitledger-redis`.
2. Put the API's Render address (shown under the service name) in `frontend/vercel.json`.
3. In Vercel, import this repository and set **Root Directory** to `frontend`.
4. Optional demo data: `SPLITLEDGER_API=https://<your-api>.onrender.com node scripts/seed-demo.mjs`

On Render's free plan the API sleeps after a while without traffic, so the first request after a pause takes about a minute.

## API

Every endpoint except health, register, login and the API docs requires `Authorization: Bearer <token>`. The full, always-current reference is Swagger UI at `/swagger-ui.html`.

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
| `PUT` | `/api/groups/{groupId}/expenses/{expenseId}` | Replace an expense; send the `version` you last read (creator, payer or owner) | `200` |
| `DELETE` | `/api/groups/{groupId}/expenses/{expenseId}` | Delete an expense and its splits (creator, payer or owner) | `204` |
| `GET` | `/api/groups/{groupId}/balances` | Net balance per member and suggested transfers | `200` |
| `POST` | `/api/groups/{groupId}/settlements` | Record a payment between two members (supports `Idempotency-Key`) | `201` |
| `GET` | `/api/groups/{groupId}/settlements` | List settlements, newest first | `200` |
| `DELETE` | `/api/groups/{groupId}/settlements/{settlementId}` | Undo a payment (payer, payee, recorder or owner) | `204` |
| `GET` | `/api/groups/{groupId}/activity` | Activity feed, newest first; `limit` (1–100) and `before` for paging | `200` |
| `POST` | `/api/groups/{groupId}/invites` | Create an invite link; optional `expiresInDays` (owners only) | `201` |
| `DELETE` | `/api/groups/{groupId}/invites/{inviteId}` | Revoke an invite link (owners only) | `204` |
| `GET` | `/api/invites/{code}` | Preview the group an invite link is for | `200` |
| `POST` | `/api/invites/{code}/accept` | Join the group through an invite link | `200` |
| `GET` | `/api/me` | Your profile | `200` |
| `PUT` | `/api/me` | Change your name, email (with `currentPassword`) and usual currency; returns a fresh session | `200` |
| `PUT` | `/api/me/password` | Change your password (`currentPassword`, `newPassword`) | `204` |
| `GET` | `/api/me/transactions` | Your income and expenses, newest first (`type`, `category`, `from`, `to`, `q`, `limit`, `before`) | `200` |
| `GET` | `/api/me/transactions/summary` | Income, expenses, net and totals per category for `from`–`to`, plus the all-time balance | `200` |
| `POST` | `/api/me/transactions` | Record income or an expense (`Idempotency-Key` supported) | `201` |
| `PUT` | `/api/me/transactions/{id}` | Change an entry | `200` |
| `DELETE` | `/api/me/transactions/{id}` | Delete an entry | `204` |

Common error statuses: `400` validation or business-rule failure, `401` missing or invalid token, `403` not a member / not allowed, `404` unknown group, user or expense, or an invalid invite link, `409` duplicate, stale `version`, or idempotency conflict.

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
