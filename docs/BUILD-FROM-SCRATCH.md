# Build the BMB Banking App from Scratch

This is a beginner-friendly roadmap for recreating the BMB project in this
repository, one small working piece at a time. It explains what to build, where
to put it, and how to check your work.

> **Learning project only:** this is a demonstration banking application. Do not
> connect it to real customer information, real money, or a production banking
> system. Use unique local passwords and never commit them.

## 1. First decide what “from scratch” means

There are two different starting points:

- **Run the project you already have:** follow [LOCAL-DEVELOPMENT.md](../LOCAL-DEVELOPMENT.md).
- **Recreate the application yourself:** follow the stages in this guide in
  order. Treat this repository's source as a reference, not as files you must
  copy all at once.

If you are completely new, first run the existing application once. Seeing the
finished result makes the later steps easier to understand.

## 2. What you are building

The app has three parts:

1. **Frontend:** HTML gives the pages their structure, CSS styles them, and
   browser JavaScript responds to clicks and displays data.
2. **Backend:** Java and Spring Boot expose HTTP API routes, check permissions,
   apply banking rules, and read or change database records.
3. **Database:** MySQL stores users, accounts, transactions, and audit history.

The browser must never connect directly to MySQL. The normal flow is:

```text
Browser page → HTTP request → Java API → SQL query → MySQL
Browser page ← JSON response ← Java API ← database result
```

In this project, Spring Boot serves both the API and the frontend pages from
`http://localhost:8080`.

## 3. Install your tools

Install these before writing code:

- **Java Development Kit (JDK) 17 or newer.** Java runs and compiles the backend.
- **Apache Maven 3.9 or newer.** Maven downloads Java libraries and builds the
  backend.
- **MySQL 8 or newer**, or **Docker Desktop with Docker Compose** to run MySQL
  in a container.
- **Visual Studio Code** or another editor.
- **Git**, so you can save and compare your work.
- **Node.js with npm** only if you want to run the optional browser tests.

Open PowerShell and check the first two tools:

```powershell
java -version
mvn -version
```

If PowerShell says a command is not recognized, install that tool or add its
`bin` directory to your `PATH`, then close and reopen PowerShell.

## 4. Make a clean project folder

For a new implementation, create a folder and open a terminal in it:

```powershell
mkdir bmb-from-scratch
Set-Location bmb-from-scratch
git init
```

Create the project structure before writing features. These are the key source
folders used by this project:

```text
bmb-from-scratch/
├── index.html
├── login.html
├── dashboard.html
├── payment.html
├── css/
│   └── styles.css
├── js/
│   ├── api.js
│   ├── auth.js
│   ├── landing.js
│   ├── login.js
│   ├── dashboard.js
│   └── payment.js
├── assets/
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/bmb/banking/
│       ├── main/resources/
│       └── test/java/com/bmb/banking/
├── e2e/
├── docs/
└── compose.yaml
```

Generated files such as `backend/target/`, `node_modules/`, logs, and test
reports are not source files. Keep them out of Git with a `.gitignore`.

## 5. Build the backend skeleton first

Start with a backend that compiles before adding banking behavior. Create
`backend/pom.xml` as a Maven Spring Boot project. This repository uses Spring
Boot 4, Java 17, Spring MVC, JDBC, validation, Flyway, the MySQL driver, and
Spring Boot test dependencies. Add libraries only when you need them.

Create the Java package `com.bmb.banking` and add the application entry point:

```text
backend/src/main/java/com/bmb/banking/BmbApplication.java
```

It should contain a class annotated with `@SpringBootApplication` and a `main`
method that starts Spring Boot. The existing project entry point is
[BmbApplication.java](../backend/src/main/java/com/bmb/banking/BmbApplication.java).

Add a simple health endpoint before implementing login or transactions. Start
the app and confirm that the endpoint responds. This gives you a known-good
starting point.

**Checkpoint:** `mvn -f backend\pom.xml spring-boot:run` starts the Java server
without compilation errors.

## 6. Build the database schema

Create `backend/src/main/resources/application.yml` for server and database
settings. Read passwords from environment variables; do not write real
passwords into Java files or commit them into Git.

Use Flyway to create the database schema in numbered SQL migration files:

```text
backend/src/main/resources/db/migration/
├── V1__create_banking_schema.sql
├── V2__restrict_demo_access_and_record_simulations.sql
├── V3__five_branch_it_audit_and_security.sql
└── V4__account_controls_and_customer_requests.sql
```

Begin with a small schema and add related records as you build each feature:

- `branches`: branch IDs and names.
- `app_users`: login identity, password hash, role, and status.
- `bank_accounts`: account owner, branch, status, transaction-block flag, and decimal balance.
- `bank_transactions`: requested operations and their results.
- `ledger_entries`: debit/credit entries for financial operations.
- `auth_sessions`: hashed session tokens and expiry.
- `transaction_audit` and `failed_transactions`: operation outcomes.
- `account_control_requests`: customer block/unblock requests and staff decisions.

Use database constraints as a second line of defense: unique identifiers,
foreign keys, positive transaction amounts, and a minimum-balance state rule.
Accounts at or below ₹5,000 must be blocked, inactive, or receive-only. Use a
decimal type for money, not floating-point numbers. Add V4 as a new migration
for these account controls; never edit a migration already applied to a database.

**Important:** after Flyway has run a migration on a database, do not edit that
old migration. Add a new numbered migration instead.

**Checkpoint:** starting the application against an empty local database
applies migrations successfully. Check the tables with MySQL Workbench or the
MySQL client.

## 7. Build the frontend as simple static pages

Create the pages and styles before adding complicated interactions:

- `index.html`: landing page and customer-request entry point.
- `login.html`: sign-in form.
- `dashboard.html`: account, profile, transaction, account-request, and operations views.
- The dashboard's **Live Demo** view: local-only fictional transaction activity with Run/Stop controls.
- `payment.html`: separate transaction review and downloadable demo receipt.
- `css/styles.css`: shared layout, colors, and responsive styles.

Use normal `<form>`, `<label>`, and `<button>` elements. Give form fields
accessible labels. Test the pages in a browser before connecting the backend.

The frontend in this project has no JavaScript framework or bundler. Its
JavaScript files are loaded directly by the HTML pages.

**Checkpoint:** all pages open, look reasonable at desktop and mobile widths,
and their forms can be used with a keyboard.

## 8. Connect the browser to the API

Create `js/api.js` as the one shared place for HTTP requests. It should:

1. Use `fetch()` to call the backend under `/api/v1`.
2. Send JSON request bodies with the correct content type.
3. Attach an `Authorization: Bearer ...` header when a user is signed in.
4. Handle unsuccessful HTTP responses visibly instead of pretending they
   succeeded.

Create `js/auth.js` for browser session state and small display helpers. Then
create page-specific files such as `js/login.js`, `js/dashboard.js`, and
`js/payment.js` for button and form behavior. Keep the dashboard's live
simulator separate from financial API calls: it should generate fictional
browser-local activity and provide explicit Run and Stop controls.

The browser may hide buttons that a role should not use, but this is only a
convenience. The backend must enforce all real permissions.

**Checkpoint:** the page can call the health endpoint and show either the
response or a useful error when the backend is stopped.

## 9. Add features in a safe, testable order

For each feature, implement the API and its tests first; then connect the page.
Keep HTTP handling, business rules, and SQL understandable and separate.

### 9.1 Branches and account reads

Add read-only endpoints for branches and accounts. Filter account results on
the server using the signed-in user's role and identity.

### 9.2 Login and access control

Add authentication classes under `backend/src/main/java/com/bmb/banking/auth/`.
Hash passwords with BCrypt. Generate unpredictable session tokens, store only
a hash of each token in the database, expire sessions after 30 minutes of
inactivity, and refresh the expiry on authenticated API activity. Check the
token and role on every protected API request. Protect browser back/forward
navigation so a protected page returns to the home page after sign-out/expiry.

Calculate and persist session expiry from the database clock, and validate it
against that same clock. Return the persisted expiry to the browser for its
client-side timer. This prevents a valid login from being rejected when the
application server and database clocks differ. Test login followed immediately
by a protected API request, session renewal, expiry, and logout.

Never trust a customer ID, account ID, or role supplied by the browser without
checking it on the backend.

### 9.3 Deposits, withdrawals, and transfers

Implement a transaction endpoint and a service/processor that:

1. Validates the operation type, amount, account status, and user permissions.
2. Starts a database transaction.
3. Locks account rows in a consistent order before changing balances.
4. Prevents withdrawals or transfers from leaving a balance at or below ₹5,000.
5. Writes the transaction, ledger, and audit records together.
6. Rolls everything back if any part fails.
7. Supports safe retries so the same request cannot apply twice.

Use the existing project as a reference for the transaction classes in
`backend/src/main/java/com/bmb/banking/transaction/`. Do not start with
concurrency optimizations; first make the basic rules correct and testable.

Present the transaction details on `payment.html` before confirmation. After
the API responds, show the result and offer a receipt download containing
available transaction and receiver details. This is a local application flow,
not an external payment gateway.

### 9.4 Account controls and customer requests

Allow customers to request account or transaction blocks/unblocks. Implement
staff authorization on the backend, not just by hiding controls in the page:
Manager and IT can block/unblock accounts; only a Manager can enable
receive-only access for a low-balance account. A receive-only account may
receive deposits, but not transfers. Deposits that raise the balance above
₹5,000 restore normal account access. Store requests and decisions and record
staff actions in the security/audit history.

Add a dashboard Live Demo view with fictional balances and a visible activity
stream. The landing-page demo sign-in opens this view and starts the stream;
the Stop control pauses it. Keep all values in page memory and never call
financial API endpoints from this simulator.

Then connect the dashboard to account history, profile details available in
the model, request approvals, security events, and other role-permitted views.
Do not invent personal or bank details the application does not store: this
demo does not collect PAN/Aadhaar or configure IFSC values.

### 9.5 Second-factor and demo boundaries

Do not hard-code a shared transaction OTP (including `19102004`) or treat a
login password as a transaction PIN. Real second-factor verification requires
secure enrollment and a configured delivery or authenticator channel, which
this demo does not provide. Explain the limitation in the payment UI rather
than displaying a fake authentication success.

**Checkpoint after each feature:** test expected success cases, rejected
requests, account/role authorization, audit records, and minimum-balance
boundaries before moving on.

## 10. Add tests as you build

Create backend tests under `backend/src/test/java/`. Test important rules, not
just whether an endpoint exists:

- Correct and incorrect login.
- Role-based access and account ownership.
- Invalid amounts and insufficient funds.
- Account balance at, below, and above ₹5,000; receive-only and blocked behavior.
- Customer account-control requests and staff decisions, including manager-only
  receive-only access.
- Transfer updates both accounts or neither.
- Repeating an identical transaction does not apply it twice.
- Failed operations leave balances unchanged and create the expected audit
  record.
- Receipt data reflects the API result; local simulation actions do not call
  the financial transaction endpoint.
- Dashboard demo activity stops when its Stop button is pressed and never
  submits financial transactions.

Run the backend tests from the project root:

```powershell
mvn -f backend\pom.xml clean test
```

For browser-level tests, add Playwright under `e2e/`. Use an isolated test
database, never a database containing data you care about. The current browser
test setup is described in [e2e/README.md](../e2e/README.md).

## 11. Serve the frontend from Spring Boot

Configure Maven resources to include the root HTML pages plus `css/`, `js/`,
and `assets/` in the packaged application. This lets Spring Boot serve the
pages and API from the same origin and avoids needing a separate web server
while developing.

Try opening:

- `http://localhost:8080/`
- `http://localhost:8080/login.html`
- `http://localhost:8080/payment.html`
- `http://localhost:8080/api/v1/health`

**Checkpoint:** the browser can load the pages and call the API without
cross-origin errors.

## 12. Set up a fresh local MySQL database

You can use a locally installed MySQL server or Docker Compose.

For local MySQL, connect as a MySQL administrator and create a database and
application user. Replace the example password with a strong local-only value:

```sql
CREATE DATABASE bmb CHARACTER SET utf8mb4;
CREATE USER 'bmb_app'@'localhost' IDENTIFIED BY 'replace-with-a-local-password';
GRANT ALL PRIVILEGES ON bmb.* TO 'bmb_app'@'localhost';
FLUSH PRIVILEGES;
```

In PowerShell, set the connection settings and enter a local demo password:

```powershell
$env:DB_URL = 'jdbc:mysql://localhost:3306/bmb?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
$env:DB_USERNAME = 'bmb_app'
$env:DB_PASSWORD = Read-Host 'MySQL application-user password'
$env:BMB_BOOTSTRAP_PASSWORD = Read-Host 'Choose a local demo login password'
mvn -f backend\pom.xml spring-boot:run
```

The app uses Flyway on startup and its development bootstrap component can
create sample branches and users. The sample accounts are for local
development; set their password yourself through `BMB_BOOTSTRAP_PASSWORD`.

For the Docker route, copy `.env.example` to `.env`, replace every placeholder
with a unique local-only password, and then run:

```powershell
docker compose --env-file .env up --build
```

Do not commit `.env`. Stop a running app with `Ctrl+C`; stop Compose with
`docker compose down`. A persistent Compose volume keeps database data after
containers stop.

## 13. Package and run the complete application

Build the executable Java archive:

```powershell
mvn -f backend\pom.xml clean package
```

The generated JAR is under `backend\target\`. Once the database environment is
configured, you can start it directly:

```powershell
java -jar backend\target\banking-engine-1.0.0.jar
```

Alternatively, build and start the Docker Compose services:

```powershell
docker compose --env-file .env up --build
```

Open the frontend at `http://localhost:8080/` and check
`http://localhost:8080/api/v1/health`. Keep the terminal open while using the
app so you can see startup errors and logs.

## 14. A good beginner workflow

1. Make one small change.
2. Start the app or run the smallest relevant test.
3. Read the full error message; fix the first underlying error rather than
   changing several unrelated things.
4. Confirm the feature manually in the browser or API.
5. Save a Git commit with a short message describing the change.
6. Move to the next small change.

Build in this order: health check, schema, read-only API, login, account
permissions and customer requests, one transaction type, remaining transaction
types, payment review/receipt, audit trail, frontend integration, tests, and
finally Docker packaging. Keep local-only simulation separate from real API
transactions.

## 15. When something goes wrong

- **`java` or `mvn` is not recognized:** install the tool or fix `PATH`, then
  restart the terminal.
- **Port 8080 is already in use:** stop the other local app or configure a
  different `SERVER_PORT`.
- **Cannot connect to MySQL:** confirm MySQL is running, the database exists,
  and `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` match it.
- **Access denied for the database user:** check the MySQL user and grants; the
  database password and demo login password are two different settings.
- **Login fails after restarting:** make sure you are using the local value
  configured as `BMB_BOOTSTRAP_PASSWORD`. Do not assume a shared default
  password. Existing users keep their current password hashes; changing
  `BMB_BOOTSTRAP_PASSWORD` does not reset them.
- **Login succeeds but the first protected request returns 401:** restart the
  backend after rebuilding so the updated session code is loaded. Confirm that
  session creation, renewal, and validation all use the database clock.
- **Frontend loads but API calls fail:** check the backend terminal and
  `http://localhost:8080/api/v1/health` first.
- **Tests fail:** note the failing test name and first useful exception, then
  rerun the single test after fixing the cause.

## 16. What to read next in this repository

- [README.md](../README.md): feature overview and quick start.
- [LOCAL-DEVELOPMENT.md](../LOCAL-DEVELOPMENT.md): exact local setup.
- [PROJECT-GUIDE.md](./PROJECT-GUIDE.md): code map, architecture, and request
  flows.
- [architecture.svg](./diagrams/architecture.svg): component diagram.
- [er-diagram.svg](./diagrams/er-diagram.svg): database relationships.
- [reports.sql](../backend/src/main/resources/reports.sql): example database
  queries.
