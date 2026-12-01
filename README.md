# BMB Banking Transaction System

BMB is a demo banking transaction engine with a plain JavaScript frontend, Java 17+ Spring Boot REST API, and MySQL database. The backend is the source of truth for users, accounts, balances, transactions, approvals, and audit records.

## Run locally with Docker Compose

1. Install Docker Desktop with Docker Compose.
2. Copy `.env.example` to `.env` and replace the MySQL password placeholders with strong local-only passwords.
3. From the project root, run:

   ```powershell
   docker compose --env-file .env up --build
   ```

4. Open [http://localhost:8080](http://localhost:8080). The API health check is at [http://localhost:8080/api/v1/health](http://localhost:8080/api/v1/health).
5. On the first start, the backend seeds 10 branches, 10 staff users, and 100 customer accounts. It prints a generated development password to the backend log; use it with a seeded staff ID such as `LDR001`, `ADM001`, or `MGR001`. Save it before restarting. You can instead set `BMB_BOOTSTRAP_PASSWORD` in `.env` before first startup.

The database schema is applied automatically by Flyway. MySQL data is stored in the `bmb_mysql_data` Docker volume and survives container restarts. Stop the services with `docker compose down`; do not add `-v` unless you intend to delete the database.

## Run without Docker

Install Java 17+ and Maven 3.9+, create a MySQL 8 database named `bmb`, and provide a database user with schema migration privileges. In PowerShell, set the connection values and run the backend from the project root:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/bmb?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME = "bmb_app"
$env:DB_PASSWORD = "your-local-database-password"
$env:BMB_BOOTSTRAP_PASSWORD = "your-local-development-password"
mvn -f backend/pom.xml spring-boot:run
```

Open [http://localhost:8080](http://localhost:8080). Static frontend files are packaged into the Spring Boot application, so the browser and API share an origin.

## Seeded development accounts

The seeded account IDs are `LDR001` and `LDR002` (Leaders), `ADM001`–`ADM005` (Admin Heads), `MGR001`–`MGR003` (Managers), and `CUS001`–`CUS100` (Customers). All receive the same temporary password generated at first startup, or the value supplied with `BMB_BOOTSTRAP_PASSWORD`. Passwords are BCrypt-hashed in MySQL and are never sent back by the API.

Development seeding runs only when the user table is empty and is disabled by the `prod` Spring profile. These sample accounts are for local testing only; do not use them for a deployed or real banking system.

## API overview

All routes are under `/api/v1`. Except for health, branch listing, login, and new profile requests, routes require the bearer token returned by login.

| Method | Route | Purpose |
|---|---|---|
| `GET` | `/health` | API and database health |
| `GET` | `/branches` | Branch list for profile requests |
| `POST` | `/auth/login` | Exchange account ID/email and password for a session token |
| `POST` | `/auth/logout` | Revoke the current session |
| `POST` | `/profiles` | Submit a staff profile request |
| `GET` | `/profiles` | Leader-only pending profile requests |
| `POST` | `/profiles/{requestId}/decision` | Leader approves or rejects a request |
| `GET` | `/accounts` | List accounts within the current role's branch scope |
| `GET` | `/transactions` | List recent transactions |
| `POST` | `/transactions` | Execute a deposit, withdrawal, or transfer |
| `GET` | `/dashboard/summary` | Real transaction counts and last-minute throughput |
| `POST` | `/tests/{testId}` | Run a database-backed investigator test (Leader/Admin Head) |

Example transaction body (provide a unique transaction ID to make retries safe):

```json
{
  "transactionId": "TXN-unique-client-id",
  "type": "TRANSFER",
  "sourceAccountId": "ACC1001",
  "destinationAccountId": "ACC1002",
  "amount": 125.50,
  "channel": "BRANCH"
}
```

Transaction statuses are `SUCCESS`, `REJECTED`, or `FAILED`. Business rejections include a reason and are audited. Repeating an identical transaction ID returns its original outcome; reusing that ID with a different request returns HTTP 409.

## Transaction safety

- MySQL row locks serialize balance changes; transfer account locks are acquired in sorted account-ID order.
- A transfer's balance changes, ledger entries, final status, and success audit are committed in one database transaction.
- `DECIMAL(19,2)` balances and database constraints prohibit negative account balances.
- Transaction IDs are unique, and a request fingerprint prevents reusing an ID for a different transaction.
- Account and role/branch access checks are enforced by the API, not just by the browser UI.
- Sessions use random bearer tokens; only SHA-256 token hashes are stored in the database.
- Passwords are BCrypt-hashed. Profile approvals generate one-time temporary passwords shown only in the Leader response.

## Assignment reports and tests

The investigator panel executes the ten test cases against dedicated test accounts, including concurrent withdrawals, duplicate IDs, transfers, inactive accounts, opposing transfers, audit checks, a 5,000-transaction batch, and rollback verification. Test data is removed after each run.

The five sample reporting queries and an `EXPLAIN` example are in [`backend/src/main/resources/reports.sql`](backend/src/main/resources/reports.sql). Run them against the MySQL database with a MySQL client.

## Project layout

- `index.html`, `dashboard.html`, `login.html`, `css/`, `js/` — frontend source
- `backend/src/main/java/` — REST API, authorization, seed data, and transaction engine
- `backend/src/main/resources/db/migration/` — Flyway-managed MySQL schema
- `backend/src/main/resources/reports.sql` — assignment reporting queries
- `compose.yaml` — local MySQL and application setup

This repository is an educational prototype, not a production banking platform. Production deployment requires hardened authentication, TLS, secret management, operational monitoring, backup/recovery, and an independent security review.
