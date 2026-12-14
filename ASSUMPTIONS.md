# Assumptions

## API

- **Update endpoint is `POST /time-deposits/balance-updates?date=yyyy-MM-dd`.** The brief names no verb or path.
  POST because every call applies another month of interest, so the operation is not idempotent (PUT would promise it is).
- **The update endpoint returns `202 Accepted` and the update runs in the background.** With millions of deposits it
  can take hours, far longer than an HTTP request should stay open (load balancers cut them after about a minute,
  and a client retrying a timed-out request would pay interest twice). The request only records the run. There is no
  endpoint to follow its progress, since the brief allows exactly two; the run's status is in `balanceUpdateRuns`,
  and clients see the new balances through the retrieval endpoint.
- **"Today" is the current date in UTC.** The brief does not name a time zone; UTC gives the same date on every
  instance regardless of host settings.
- **A malformed `date` is rejected with 400** rather than silently replaced by today, which would apply interest for the
  wrong date.
- **Each withdrawal is returned as `{id, amount, date}`,** and a deposit without withdrawals returns `[]`, not `null`.
  The brief lists `withdrawals` as a field but not its shape.
- **The retrieval endpoint returns deposits a page at a time.** "Retrieve all" with millions of deposits in one
  response would keep a database connection busy for minutes, shared with the balance update, so every response is
  bounded: `GET /time-deposits?afterId=&limit=` returns up to `limit` deposits (1 to 1000, default 1000) ordered by id,
  each with all its withdrawals. While more follow, a `Link: <...>; rel="next"` header (RFC 8288) gives the next
  page's URL; following it until the header is absent retrieves every deposit. The body stays a plain JSON array.
  Paging is by key (`id > afterId`), not offset, so every page costs the same. A limit above 1000 is rejected with 400
  rather than silently lowered, so a client never mistakes a short page for the end.
- **During a balance update, retrieval shows a mix** of deposits already updated and not yet updated: pages commit one
  by one, so the run is not one atomic switch.

## Interest calculation

- **"Extensible" means a new plan needs no change to the calculator: the strategy pattern.** Each plan is an
  `InterestStrategy` in the `domain.interest` package (`BasicInterestStrategy`, `StudentInterestStrategy`,
  `PremiumInterestStrategy`, matching the brief's table one to one) that decides when the plan earns and how much.
  `TimeDepositCalculator` is the context: it picks the strategy by `planType` and keeps what all plans share, namely
  the age in days, rounding half-up to cents, and recording the date. A new plan, or one with tiered rates or a
  loyalty bonus, is a new strategy class and nothing else: Spring finds every `InterestStrategy` in that package
  (`InterestConfig` scans for the interface, so the domain classes carry no Spring annotations) and injects them all
  into the calculator. The calculator refuses an empty list, so a wiring mistake fails at startup instead of making
  every deposit silently earn nothing. The calculator stays in `domain`, where the balance update uses it.
- **The calculation results are unchanged.** The rules keep the original expression (`balance * rate / 12`), so every
  `double` result is identical. Besides the characterization tests, the refactored calculator was compared with the
  original on about 667,000 inputs (all plans, ages -5 to 800 days, zero, negative and large balances): every balance
  matched bit for bit, and every date matched.
- **A missing plan type (`null`) earns nothing** instead of throwing, as a plan without a strategy does. The original threw a
  `NullPointerException` for a deposit older than 30 days. The column is `NOT NULL` and the brief does not require
  handling invalid input, so this cannot happen in practice.

## Persistence

- **PostgreSQL is the only database.** The application connects to the one from `compose.yaml`, and the integration
  tests run against PostgreSQL via Testcontainers, so tests and runtime use the same dialect.
- **PostgreSQL, with table and column names quoted** to keep the camelCase from the brief (`"timeDeposits"`,
  `"planType"`, ...). Unquoted, PostgreSQL would fold them to lower case.
- **Money columns are `NUMERIC(19, 2)`.** The brief says "Decimal" without precision; balances are in cents of one
  currency. The calculator works in `double`, so its result (e.g. `1001.6600000000001`) is rounded half-up to two
  places when stored.
- **Ids are plain integers, not generated.** No endpoint creates deposits or withdrawals; the seed data supplies ids.
- **Seed data is a Flyway migration in its own folder (`db/seed`)**, loaded by the application but not by the tests,
  which insert exactly the rows they need.
- **Reactive stack: WebFlux and R2DBC.** No request holds a thread while it waits for the database, and both
  endpoints stream rows instead of loading whole tables. Flyway only supports JDBC, so it keeps a JDBC connection
  for the migrations at startup; the application itself uses R2DBC only. The domain uses Reactor's `Mono`/`Flux`
  but stays free of Spring.
- **Persistence entities are Spring Data R2DBC records (`TimeDepositEntity`, `WithdrawalEntity`), not JPA.** JPA is
  blocking and cannot run on R2DBC. The entities live in `infrastructure/persistence` and are mapped to the domain
  classes there, so the production calculator's `TimeDeposit` carries no persistence annotations. Withdrawals are
  linked by `timeDepositId` and loaded with their deposit by a join, as R2DBC has no `@OneToMany`. Balances are saved
  with one batched `UPDATE` per page rather than Spring Data's `saveAll`, which would send one statement per deposit.
- **The balance update is a queue of pages in PostgreSQL, shared by every instance.** The request records a run in
  `balanceUpdateRuns` and splits the deposits into id ranges of `page-size` (1000) in `balanceUpdatePages`; only the
  boundaries are written, so this takes seconds. Every instance polls the queue (`poll-interval`, 2s) and works on up to
  `concurrency` (4) pages at once, claiming them with `FOR UPDATE SKIP LOCKED`, so ten instances share one run and
  never take the same page. Each deposit's interest depends only on that deposit, so pages can run in any order and on
  any instance.
- **A page is paid exactly once.** Its claim, its new balances and its `DONE` mark commit in one transaction. If the
  instance dies or is shut down mid-page, the transaction rolls back and another instance takes the page.
- **A failing page is retried up to `max-attempts` (3), then marked `FAILED`;** the other pages are still paid and the
  run ends as `FAILED`, with the error in `lastError`. Retries are immediate, without backoff: during a database outage
  the attempts can be used up quickly. Backoff (a "not before" time per page) is the next step if that matters.
- **No message broker.** A PostgreSQL table spreads the work with no new infrastructure, and a broker would still need
  a "page done" record in the database to avoid paying a page twice.
- **Instances can be split by role.** `time-deposits.worker.enabled=false` turns the background worker off, so some
  instances can serve only the API while others process updates.
- **Rerunning the same date pays interest a second time**, because the calculator does not read
  `lastInterestAppliedDate`. Guarding reruns would change the existing behaviour, so it is left as an open question.
  If the answer is "reject", a unique constraint on `balanceUpdateRuns."asOfDate"` is enough.
- **Each page locks its rows (`SELECT ... FOR UPDATE`)**, so two runs at the same time never overwrite each other's
  balances: on each page the second run waits for the first, then applies its own month of interest, as two
  sequential calls would. Rows are locked in id order, so runs cannot deadlock.
- **Withdrawals are stored and returned but do not affect the balance**, matching the existing calculator.
