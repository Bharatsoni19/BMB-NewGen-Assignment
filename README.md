# BMB Banking Transaction System

BMB is a banking transaction engine with JavaScript frontend, Java 17+ Spring Boot REST API, and MySQL database. The backend is the source of truth for users, accounts, balances, transactions, approvals, security checks, and audit records.

For account IDs and sanitized from-scratch setup instructions, see [LOCAL-DEVELOPMENT.md](./LOCAL-DEVELOPMENT.md).
For a beginner-friendly explanation of the repository, packages, data model, and request flows, see [docs/PROJECT-GUIDE.md](./docs/PROJECT-GUIDE.md).
For a step-by-step beginner roadmap to recreate the app from an empty folder, see [docs/BUILD-FROM-SCRATCH.md](./docs/BUILD-FROM-SCRATCH.md).

## Seeded Topology (Five Coordinated Branches)

On non-production startup (`!prod`), Flyway applies `V1`–`V4` and `DevBootstrapData` ensures:
- **5 Coordinated Branches**: `BR01` (Mumbai Central), `BR02` (Delhi Connaught), `BR03` (Bengaluru MG Road), `BR04` (Hyderabad Banjara), `BR05` (Chennai T Nagar)
- **1 Manager Coordinator**: `MGR001` (`manager@bmb.bank`) — coordinates across `BR01`–`BR05`, approves customer ID requests, executes transactions, and runs simulations
- **3 IT Operators**: `IT001` (`it1@bmb.bank`), `IT002` (`it2@bmb.bank`), `IT003` (`it3@bmb.bank`) — security checks (`SEC-01`–`SEC-08`), audit logs, simulation benchmarks, and account status controls; they cannot post financial transactions
- **100 Customers**: `CUS001`–`CUS100` (`ACC1001`–`ACC1100`, 20 customers per branch across `BR01`–`BR05`) — self-service via `INTERNET` and `MOBILE` channels

## Run locally with Docker Compose

1. Install Docker Desktop with Docker Compose.
2. Copy `.env.example` to `.env` and replace the MySQL password placeholders with strong local-only passwords.
3. From the project root, set `BMB_BOOTSTRAP_PASSWORD` in your environment and run:

   ```powershell
   $env:BMB_BOOTSTRAP_PASSWORD = Read-Host 'Local demo password' -MaskInput
   docker compose --env-file .env up --build
   ```

4. Open [http://localhost:8080](http://localhost:8080). The API health check is at [http://localhost:8080/api/v1/health](http://localhost:8080/api/v1/health).

## Run locally without Docker (MySQL)

Install Java 17+ and Maven 3.9+, ensure MySQL 8+ (`bmb` database and `bmb_app` user) is running, and run from the project root:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/bmb?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME = "bmb_app"
$env:DB_PASSWORD = Read-Host 'MySQL bmb_app password' -MaskInput
$env:BMB_BOOTSTRAP_PASSWORD = Read-Host 'Local demo account password' -MaskInput
$maven = Join-Path $env:USERPROFILE 'tools\apache-maven-3.10.2\bin\mvn.cmd'
& $maven -f backend\pom.xml spring-boot:run
```

For existing local databases where you want to align all seeded demo passwords with `BMB_BOOTSTRAP_PASSWORD` once, set `$env:BMB_RESET_DEMO_PASSWORD = 'true'` for that single start, then remove it.

## API Overview

All routes are under `/api/v1`. Except for `/health`, `/branches`, `/auth/login`, and `POST /profiles`, routes require the bearer token returned by login.

| Method | Route | Purpose |
|---|---|---|
| `GET` | `/health` | API and database health |
| `GET` | `/branches` | Five coordinated branches (`BR01`–`BR05`) |
| `POST` | `/auth/login` | Exchange ID/email and password for a SHA-256-backed bearer token |
| `POST` | `/auth/logout` | Revoke the current session |
| `POST` | `/profiles` | Submit a customer ID request |
| `GET` | `/profiles?status=PENDING` | Manager-only customer requests (`ALL` includes history) |
| `POST` | `/profiles/{requestId}/decision` | Manager approves or rejects a customer ID request |
| `GET` | `/accounts?branchId=...` | Customer: own account; Manager: own branch (or `ALL`/`BR01`–`BR05`); IT: all 5 branches |
| `POST` | `/accounts/{accountId}/status` | Manager/IT account controls; Manager may enable receive-only access |
| `POST` | `/accounts/{accountId}/requests` | Customer request to block/unblock an account or its transactions |
| `GET` | `/accounts/requests?status=PENDING` | Manager/IT review queue; only Manager approves low-balance account reopening |
| `POST` | `/accounts/requests/{requestId}/decision` | Manager/IT approve or reject account-control requests |
| `GET` | `/transactions` | Search transactions within role scope (`scope=coordination` for 5-branch view) |
| `POST` | `/transactions` | Execute `DEPOSIT`, `WITHDRAWAL`, or `TRANSFER` (`MANAGER` and `CUSTOMER` only) |
| `GET` | `/coordination/overview` | 5-branch topology, 100-customer totals, 3 IT & 1 Manager staff, and simulation metrics |
| `POST` | `/simulations/threads-benchmark?txPerLevel=2000` | Run 4-thread benchmark across `1 / 5 / 10 / 20` workers |
| `POST` | `/simulations/branch-coordination?workers=4&transactions=500` | Run 5-branch, 100-customer coordination workload and verify fund conservation |
| `POST` | `/security/checks` | Run `SEC-01`–`SEC-08` engine security & integrity checks |
| `GET` | `/security/events`, `/audit/failures`, `/audit/trail` | Inspect security events, `failed_transactions`, and `transaction_audit` |
| `POST` | `/tests/{testId}`, `/tests/run-all`, `GET /tests/runs` | Run and inspect `TC01`–`TC10` isolated validation cases |

## Transaction Safety, Logging & Security

- **Deterministic Row Locking**: `SELECT ... FOR UPDATE` locks accounts in sorted `account_id` order to prevent deadlocks and lost updates, paired with atomic conditional balance updates and database constraints for balance and account state.
- **Idempotency & Custom Exceptions**: `DuplicateTransactionException`, `InsufficientBalanceException`, `AccountNotFoundException`, and `InvalidTransactionException` map cleanly to consistent status codes, `transaction_audit`, and `failed_transactions`.
- **Structured Logging**: SLF4J + Logback (`backend/src/main/resources/logback-spring.xml`) writes structured fields (`txnId`, masked `account`, `thread`, `operation`, `result`, `durationMs`, `errorCategory`) to console and rotating `logs/bmb-banking-engine.log` without logging credentials or tokens.
- **Security Controls**: `SecurityHeadersFilter` (`CSP script-src 'self'`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`), sliding-window `RateLimitFilter` on login and profile requests, BCrypt passwords, SHA-256 session tokens, and `SEC-01`–`SEC-08` integrity verification.
- **Account Controls**: An account must remain above ₹5,000 after any withdrawal or transfer. Lower-balance accounts are blocked; only a Manager can enable receive-only deposits, and full access returns after deposits raise the balance above the threshold. Managers and IT can block/unblock accounts; customer requests and staff decisions are recorded in security events.
- **Session & Demo Flows**: Sessions expire after 30 minutes of inactivity, refresh on authenticated API activity, and are cleared client-side at expiry. The backend creates and refreshes expiry timestamps using the database clock, then returns the persisted expiry to the browser. The payment review and downloadable receipt are internal demo flows. The dashboard's Live Demo runs local-only fictional activity with Run/Stop controls and never posts transactions.
- **Personal Data & Second Factor**: PAN/Aadhaar are not collected or stored and IFSC values are not configured in this demo. A fixed shared OTP such as `19102004` is intentionally not accepted; production transaction OTPs require an enrolled second factor and a configured delivery/authenticator channel.

## Dashboard Workflows

- Customer, manager, and IT users can view account information permitted by their role. Customer block/unblock requests are reviewed by staff; an account below the minimum can only be reopened by a manager for receiving deposits.
- Transaction forms continue to a separate payment review page. Confirmed outcomes provide a downloadable demo receipt with transaction and receiver account details. This is not a connection to an external payment gateway.
- Select **Live Demo Simulation** on the landing page and sign in to open the dashboard's Live Demo view. It starts dummy activity automatically and has a **Stop** control; sign out from the dashboard when finished. These actions do not call the financial transaction API.

## Sign-in Troubleshooting

- If login reports invalid credentials, check the account ID/email, account status, and the password configured for that database. `BMB_BOOTSTRAP_PASSWORD` seeds an empty database; it does not change existing passwords. For a local demo reset, see the one-time `BMB_RESET_DEMO_PASSWORD` instructions above.
- If login succeeds but the first protected API request reports that the server cannot verify the session, restart the backend so it loads the current code. Session creation, renewal, and validation use the database clock to avoid application/database clock differences.
- `GET /api/v1/health` checks API/database availability, but does not confirm that a particular account can authenticate. Never share passwords or bearer tokens when troubleshooting.

## SVG Diagrams, SQL Reports & Tests

- Pure SVG architecture and ER diagrams are in [`docs/diagrams/architecture.svg`](docs/diagrams/architecture.svg) and [`docs/diagrams/er-diagram.svg`](docs/diagrams/er-diagram.svg). The web frontend renders all animations, topologies, and benchmark graphs using pure `<svg>` (no `<canvas>`).
- All 5 assignment reporting queries and 3 `EXPLAIN` plans are in [`backend/src/main/resources/reports.sql`](backend/src/main/resources/reports.sql).

Run the backend integration suite:

```powershell
$maven = Join-Path $env:USERPROFILE 'tools\apache-maven-3.10.2\bin\mvn.cmd'
& $maven -f backend\pom.xml clean test
```

Run the opt-in 50,000-transaction 4-thread load test (`1 / 5 / 10 / 20` workers):

```powershell
& $maven -f backend\pom.xml '-Dbmb.loadTests=true' '-Dtest=TransactionLoadIntegrationTest' clean test
```
