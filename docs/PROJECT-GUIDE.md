# BMB Banking Project Guide

This guide is for someone opening this project for the first time. It explains what the application does, where its code lives, how the main parts communicate, and how a normal request travels through the system.

## 1. The short version

BMB is a small banking transaction application made of three main pieces:

1. **Browser interface** — plain HTML, CSS, and JavaScript. It displays the landing page, sign-in flow, and banking dashboard.
2. **Backend API** — a Java 17+ Spring Boot application. It authenticates users, checks permissions, processes banking operations, and reads or writes data.
3. **Database** — MySQL in a normal local or Docker run. It stores users, accounts, transactions, ledger entries, sessions, audit records, and simulation results.

The browser does not directly connect to MySQL. The normal request path is:

```text
Person → HTML/CSS/JavaScript in browser → HTTP/JSON API → Java services → SQL database
                                            ↑                         ↓
                                            └──── JSON response ──────┘
```

In the packaged application, Spring Boot serves both the API and the browser files from the same web server. The API routes start with `/api/v1`.

This is **not** a multi-module Maven project. There is one Maven project under `backend/`; Java packages within it separate features such as authentication and transactions. The frontend and browser tests are separate folders at the repository root.

## 2. Repository map

```text
.
├── index.html                 Public landing page and sign-in/profile-request dialog
├── login.html                 Standalone sign-in page
├── dashboard.html             Banking and operations dashboard layout
├── css/
│   └── styles.css             Shared visual styles and responsive layouts
├── js/
│   ├── api.js                 Browser-to-backend HTTP client
│   ├── auth.js                Browser session storage and UI permission helpers
│   ├── seed-data.js           UI role settings and test descriptions (not bank data)
│   ├── landing.js             Landing-page dialog and profile-request behavior
│   ├── login.js               Standalone login form behavior
│   ├── dashboard.js           Dashboard data loading, interactions, and SVG charts
│   └── particles.js           Decorative SVG animation
├── assets/                    Static images and icons
├── backend/
│   ├── pom.xml                Maven build and Java dependencies
│   ├── Dockerfile             Container build and Java runtime
│   └── src/
│       ├── main/java/com/bmb/banking/
│       │   ├── account/       Account listing
│       │   ├── api/           Health endpoint and common API errors
│       │   ├── auth/          Login, sessions, identity, and authorization
│       │   ├── branch/        Branch listing
│       │   ├── config/        Shared Spring configuration
│       │   ├── profile/       Customer ID request and manager approval
│       │   ├── security/      Request filters, security checks, and events
│       │   ├── simulation/   Thread and branch coordination demonstrations
│       │   ├── test/          Backend-run banking test scenarios
│       │   └── transaction/  Transaction API, processing, audit, and errors
│       ├── main/resources/
│       │   ├── application.yml        Runtime/database configuration
│       │   ├── db/migration/          Versioned database schema changes
│       │   ├── logback-spring.xml     Logging setup
│       │   └── reports.sql            Example/reporting SQL queries
│       └── test/java/                 Automated Java integration tests
├── e2e/
│   ├── package.json                  Playwright test command/dependency
│   ├── playwright.config.js           Browser-test configuration
│   └── tests/                         Browser-level user-flow tests
├── docs/diagrams/
│   ├── architecture.svg               System component diagram
│   └── er-diagram.svg                 Database relationship diagram
├── evidence/                          Saved validation and assignment evidence
├── compose.yaml                       MySQL + backend local containers
├── .env.example                       Names/placeholders for local settings
├── README.md                          Feature overview and run instructions
└── LOCAL-DEVELOPMENT.md               Local setup instructions
```

Build output such as `backend/target/`, Playwright reports, logs, and installed browser-test dependencies are generated/runtime files rather than the main source code. The repository's `.gitignore` excludes several of these.

## 3. What each application part does

### Browser frontend

The frontend is intentionally lightweight: it does not use React, Vue, Angular, or a JavaScript bundler. Each HTML page loads regular JavaScript files with `<script>` tags.

- [`index.html`](../index.html) is the marketing/landing page. Its dialog lets a visitor choose a role, sign in, or submit a customer ID request.
- [`login.html`](../login.html) is an alternative, simpler login form.
- [`dashboard.html`](../dashboard.html) contains the dashboard views: overview, transactions, accounts, channels, coordination, security, test runs, and approvals. JavaScript shows or hides views and controls based on the logged-in role.
- [`css/styles.css`](../css/styles.css) styles all three pages, including smaller-screen layouts.

The JavaScript is divided by responsibility:

- [`js/api.js`](../js/api.js) is the single place that sends API requests. It adds JSON headers and, when available, the session's `Authorization: Bearer ...` header.
- [`js/auth.js`](../js/auth.js) saves the signed-in session in browser `sessionStorage`, checks its expiry, and provides helpers used by pages.
- [`js/seed-data.js`](../js/seed-data.js) contains frontend display permissions, example role IDs, and labels for the ten dashboard-run test scenarios. It is not the database or a trusted authorization source.
- [`js/landing.js`](../js/landing.js), [`js/login.js`](../js/login.js), and [`js/dashboard.js`](../js/dashboard.js) attach page-specific event handlers and render data received from the API.
- [`js/particles.js`](../js/particles.js) adds visual decoration; it is not part of banking or transaction processing.

The dashboard periodically refreshes the overview while the page is visible. It builds its charts using SVG elements, and it inserts API data into text nodes rather than treating server responses as HTML.

### Java backend

The backend is a Spring Boot REST application. Its entry point is [`BmbApplication.java`](../backend/src/main/java/com/bmb/banking/BmbApplication.java). Spring scans the `com.bmb.banking` package for controllers, services, filters, and configuration objects.

The package names are **feature areas**, not separate deployable applications:

| Package | Responsibility | Main examples |
|---|---|---|
| `api` | Common API response/error handling and health check | `HealthController`, `ApiExceptionHandler` |
| `auth` | Login, session tokens, request identity, role checks, local development seed data | `AuthController`, `AuthService`, `AuthFilter`, `Authorization`, `DevBootstrapData` |
| `account` | Role-scoped account listing | `AccountController` |
| `branch` | Branch listing | `BranchController` |
| `profile` | New customer requests and manager decisions | `ProfileController`, `ProfileService`, `ProfileDtos` |
| `transaction` | Request validation, financial processing, retries, ledger and audit writes | `TransactionController`, `TransactionService`, `TransactionProcessor` |
| `transaction.exception` | Specific transaction rejection/conflict types | `InsufficientBalanceException`, `DuplicateTransactionException`, etc. |
| `security` | HTTP security headers, rate limits, security event history, integrity checks | `SecurityHeadersFilter`, `RateLimitFilter`, `SecurityCheckService` |
| `simulation` | Demonstrations of multi-threaded and multi-branch workloads | `SimulationController`, `SimulationService` |
| `test` | Isolated backend test cases triggered from the dashboard | `TestController`, `TestService` |
| `config` | Shared Spring configuration | `PasswordConfig` |

Within a typical feature, the flow is:

```text
Controller (HTTP endpoint)
    → Service (business rules/use case)
        → JdbcTemplate (SQL and row mapping)
            → MySQL
```

Some endpoints use a service layer; smaller read-only controllers may run SQL directly. This code uses Spring's `JdbcTemplate` rather than an ORM such as Hibernate: SQL statements are visible in Java code and mapped into Java records or DTOs.

### Database and schema updates

The schema is managed by Flyway. On application startup, Flyway finds numbered SQL files in [`backend/src/main/resources/db/migration/`](../backend/src/main/resources/db/migration/) and applies any migration not already recorded in its schema-history table.

- `V1__create_banking_schema.sql` creates the core banking tables and constraints.
- `V2__restrict_demo_access_and_record_simulations.sql` adjusts profile role constraints and stores test/simulation runs.
- `V3__five_branch_it_audit_and_security.sql` adjusts role support and adds failure, metrics, and security-event records.

After a migration has been applied to a database, treat it as an immutable historical change. Add a new numbered migration for a schema change rather than editing an already-applied migration.

## 4. Data model in everyday language

The diagram in [`docs/diagrams/er-diagram.svg`](./diagrams/er-diagram.svg) shows the relationships. The core records are:

| Table | What it represents |
|---|---|
| `branches` | The bank's branch identities, names, and locations. |
| `app_users` | People and staff who can sign in. A user has an ID, email, password hash, role, status, and optional branch. |
| `bank_accounts` | A customer's account, its branch, current decimal balance, and active/inactive status. |
| `bank_transactions` | The requested operation and its final status, accounts, amount, actor, channel, and timing. |
| `ledger_entries` | The accounting entries associated with a transaction. A transfer has a debit and a credit entry. |
| `transaction_audit` | A history of transaction outcomes, including result, worker, duration, and optional reason. |
| `failed_transactions` | A more focused record of rejected or exceptional processing, with an error category. |
| `auth_sessions` | A hash of each active login token and its expiry; the original token is not stored here. |
| `profile_requests` | Customer account requests waiting for approval, including reviewer and decision. |
| `simulation_runs`, `simulation_metrics` | Outcomes and measurements from the app's test/simulation features. |
| `security_events` | Login and security-check events used for the audit view. |

The schema reinforces important rules with foreign keys, unique keys, and checks—for example, amounts must be positive and an account balance cannot be negative. Java code also checks business rules that need to consider the user, role, account, or transaction type.

## 5. How the important user journeys work

### Signing in

1. The browser calls `POST /api/v1/auth/login` with an identity and password.
2. [`AuthService`](../backend/src/main/java/com/bmb/banking/auth/AuthService.java) looks up an active user by ID or email and verifies the password with Spring Security's BCrypt password encoder.
3. The server generates a random bearer token and stores only its SHA-256 hash in `auth_sessions`, along with the user and expiry.
4. The response gives the browser the token, user details, and expiry. [`js/auth.js`](../js/auth.js) keeps that session in `sessionStorage`.
5. On later API calls, [`AuthFilter`](../backend/src/main/java/com/bmb/banking/auth/AuthFilter.java) hashes the bearer token, looks up a matching unexpired session, and attaches the user identity to the request.

The frontend's role settings make the interface easier to use, but they are not a security boundary. The backend's `Authorization` checks and role-filtered SQL decide what the user is actually allowed to do.

### Requesting a customer account

1. A visitor selects a branch and submits their name/email from the landing-page dialog.
2. `POST /api/v1/profiles` is allowed without a login so a request can be created.
3. `ProfileService` checks the branch, checks for duplicate email/pending requests, then stores a `PENDING` request.
4. A manager views requests through the approvals dashboard and chooses approve or reject.
5. On approval, the service creates an active customer user and an account in the chosen branch, then returns a generated temporary password in the approval response. On rejection, the request is marked as rejected.

### Making a deposit, withdrawal, or transfer

1. A user submits the transaction form from the dashboard. The browser sends `POST /api/v1/transactions`; it sends a transaction ID and channel as well as type, amount, and relevant account IDs.
2. `TransactionController` gets the identity added by `AuthFilter` and checks whether the role may make transactions.
3. `TransactionService` chooses an ID if needed, computes a request fingerprint, and handles retry/idempotency cases.
4. `TransactionProcessor` validates the request shape, amount, channel, account status, branch permissions, and customer ownership.
5. The processor starts a database transaction, inserts the transaction record, locks the involved account rows in sorted account-ID order, and checks balances again.
6. It changes balances and writes ledger/audit records. For a transfer, debit and credit happen in the same database transaction.
7. The API returns a transaction result. The browser displays a success/rejection message and refreshes the overview.

Important protections in this path:

- Monetary values use decimal SQL/Java types instead of floating-point arithmetic.
- A withdrawal/transfer cannot take an account below zero; the balance is checked in code and enforced by SQL.
- Accounts are locked in a deterministic order to reduce deadlocks when concurrent transfers touch the same accounts.
- A transaction ID can be safely replayed with the same request: the stored result is returned instead of applying the balance change twice. Reusing the ID for a different request is rejected.
- Transient database lock contention is retried a limited number of times.
- Failures and outcomes are recorded in the transaction/audit tables and logged without logging passwords or bearer tokens.

### Role differences

The seeded application has three active roles:

- **Manager** — can work with branch/customer operations, make transactions, approve customer requests, run simulations and test cases, and inspect security information.
- **IT** — can inspect coordinated branch activity, run operations/security views and test cases, but cannot post financial transactions.
- **Customer** — can view their own account and history and use customer-allowed channels (`INTERNET` or `MOBILE`). They cannot see staff-only views.

These are enforced twice for different reasons: the frontend hides irrelevant controls, while backend authorization and database filters enforce the actual access rules.

## 6. API areas

All API routes use the `/api/v1` prefix. The exact controller mappings are in the backend source.

| Area | Example routes | Purpose |
|---|---|---|
| Health and branches | `GET /health`, `GET /branches` | Check application/database health and list branches. |
| Authentication | `POST /auth/login`, `POST /auth/logout` | Start or revoke a session. |
| Customer requests | `POST /profiles`, `GET /profiles`, `POST /profiles/{id}/decision` | Submit a request and let a manager review it. |
| Accounts | `GET /accounts` | Return accounts filtered by the current role and optional branch. |
| Transactions | `GET /transactions`, `POST /transactions` | Search history or execute a financial operation. |
| Dashboard | `GET /dashboard/summary`, `GET /dashboard/cashflow` | Return metrics used by dashboard cards. |
| Coordination/simulations | `GET /coordination/overview`, `POST /simulations/...` | Show branch setup and run benchmark workloads. |
| Security/audit | `POST /security/checks`, `GET /security/events`, `GET /audit/...` | Run integrity checks and view records. |
| Test console | `POST /tests/{testId}`, `POST /tests/run-all`, `GET /tests/runs` | Run and review built-in banking scenarios. |

Most API endpoints require a bearer token. Health, branch listing, login, and new customer request submission are exceptions. The role and record scope still apply after a user is authenticated.

## 7. Runtime and configuration

### Important configuration files

- [`backend/src/main/resources/application.yml`](../backend/src/main/resources/application.yml) sets the server port, datasource defaults, Flyway location, session lifetime, and logging level. Environment variables can override the database connection and port.
- [`backend/pom.xml`](../backend/pom.xml) declares Spring Boot, JDBC, validation, Flyway, MySQL, and test dependencies. It sets Java compilation to 17.
- [`compose.yaml`](../compose.yaml) starts MySQL and the backend. Compose publishes the database on port `3306` and the app on port `8080`.
- [`backend/Dockerfile`](../backend/Dockerfile) builds the executable JAR with Maven and runs it in a Java runtime container. Its build image uses Java 17; its runtime image is Java 25. Newer Java runtimes can run Java 17 bytecode.
- [`.env.example`](../.env.example) lists the local environment settings to provide. Keep real passwords in environment variables or a local ignored `.env`; do not commit them.

For safe local setup and commands, use [`LOCAL-DEVELOPMENT.md`](../LOCAL-DEVELOPMENT.md) or [`README.md`](../README.md). This guide deliberately does not reproduce local credentials.

In non-production mode, [`DevBootstrapData`](../backend/src/main/java/com/bmb/banking/auth/DevBootstrapData.java) creates the five sample branches, staff, and customer accounts. On an empty database, it requires the local bootstrap password to be supplied through the environment. This seed component is disabled under the `prod` Spring profile.

The Docker build currently copies the HTML pages, CSS, and JavaScript into its build stage but does not copy the root `assets/` directory. Since the pages reference `assets/favicon.svg`, that icon may be missing in a Docker-built application even though the Maven resource configuration includes assets.

## 8. Tests and supporting material

- **Java integration tests:** `backend/src/test/java/` exercises authentication, profiles, branch/account scope, transactions, simulations, and transaction safety. Run with Maven using the command in `README.md`.
- **Built-in test console:** the dashboard can ask the backend to run ten scenarios (concurrency, replay/idempotency, negative balance prevention, atomicity, and audit completeness, among others). These are application features, not a replacement for the Java test suite.
- **Browser end-to-end tests:** `e2e/tests/` uses Playwright to drive a real browser through login, profile approval, transactions, and responsive layouts. `e2e/README.md` explains how to start it against an isolated in-memory H2 database.
- **Reports and diagrams:** `backend/src/main/resources/reports.sql` has reporting queries. `docs/diagrams/architecture.svg` and `docs/diagrams/er-diagram.svg` are visual references.
- **Evidence:** `evidence/assignment-validation/` contains saved validation reports and sample measurements. It is supporting evidence, not application runtime code.

## 9. A practical way to explore the code

If you are new to the project, read or follow this order:

1. Open [`README.md`](../README.md) to understand how to start the application and what it does.
2. Open [`index.html`](../index.html), then [`js/landing.js`](../js/landing.js), to see the landing page and sign-in/request flow.
3. Read [`js/api.js`](../js/api.js) to understand how browser code calls the server.
4. Trace login through [`AuthController.java`](../backend/src/main/java/com/bmb/banking/auth/AuthController.java), [`AuthService.java`](../backend/src/main/java/com/bmb/banking/auth/AuthService.java), and [`AuthFilter.java`](../backend/src/main/java/com/bmb/banking/auth/AuthFilter.java).
5. Open [`dashboard.html`](../dashboard.html) beside [`js/dashboard.js`](../js/dashboard.js) to match the dashboard markup to its behavior.
6. For a financial operation, follow [`TransactionController.java`](../backend/src/main/java/com/bmb/banking/transaction/TransactionController.java) → [`TransactionService.java`](../backend/src/main/java/com/bmb/banking/transaction/TransactionService.java) → [`TransactionProcessor.java`](../backend/src/main/java/com/bmb/banking/transaction/TransactionProcessor.java).
7. Read the migration SQL files and compare them with [`docs/diagrams/er-diagram.svg`](./diagrams/er-diagram.svg) to understand persisted data.
8. Use the existing tests as executable examples of expected behavior.

## 10. Common terms

- **API:** A set of HTTP routes that lets the browser ask the backend to do work.
- **Endpoint/route:** One address and HTTP method, such as `POST /api/v1/transactions`.
- **JSON:** The text-based format used for most browser/API requests and responses.
- **Controller:** Java code that receives an HTTP request and returns an HTTP response.
- **Service:** Java code that performs a business operation or applies its rules.
- **DTO:** A small Java object used to carry request or response data between layers.
- **SQL/JDBC:** The database language and Java mechanism used here to execute SQL directly.
- **Migration:** A numbered SQL change that creates or updates the database schema.
- **Bearer token:** A secret session value sent with an API call to prove the user signed in.
- **Idempotency:** The guarantee that retrying the same identified request does not apply its effect twice.
- **Ledger:** The debit/credit entries that record the accounting effect of a transaction.
- **Integration test:** A test that checks multiple application parts working together, often with a test database.
- **End-to-end test:** A browser-driven test that follows a user journey through the interface and backend.
