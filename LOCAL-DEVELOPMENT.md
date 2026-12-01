# Local Development Guide

This guide covers a fresh local setup. Keep database and demo passwords in local
environment variables or `.env`; do not commit them. The repository intentionally
does not publish a default login password.

## Seeded demo account IDs

Set `BMB_BOOTSTRAP_PASSWORD` before the first startup. The seeded demo accounts
use that password:

| Role | Login ID | Notes |
|---|---|---|
| Manager | `MGR001` | Also `manager@bmb.bank`; coordinates branches `BR01`–`BR05` |
| IT operator | `IT001` | Also `it1@bmb.bank` |
| IT operator | `IT002` | Also `it2@bmb.bank` |
| IT operator | `IT003` | Also `it3@bmb.bank` |
| Customer | `CUS001`–`CUS100` | Customer account IDs are `ACC1001`–`ACC1100` |

These are development accounts only. Choose a strong, unique password locally;
never use demo credentials in production.

## Requirements

- JDK 17 or newer
- MySQL 8 or newer, or Docker Desktop with Docker Compose
- Maven 3.9 or newer for running the backend outside Docker

## Option A: MySQL installed locally

Create the database and application user using your MySQL administrator account.
Choose a strong database password and use the same value for `DB_PASSWORD` below:

```sql
CREATE DATABASE bmb CHARACTER SET utf8mb4;
CREATE USER 'bmb_app'@'localhost' IDENTIFIED BY 'choose-a-strong-database-password';
GRANT ALL PRIVILEGES ON bmb.* TO 'bmb_app'@'localhost';
FLUSH PRIVILEGES;
```

In PowerShell, run from the project root:

```powershell
$env:DB_URL = 'jdbc:mysql://localhost:3306/bmb?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
$env:DB_USERNAME = 'bmb_app'
$env:DB_PASSWORD = Read-Host 'MySQL bmb_app password' -MaskInput
$env:BMB_BOOTSTRAP_PASSWORD = Read-Host 'Choose a local demo login password' -MaskInput
$env:BMB_RESET_DEMO_PASSWORD = 'false'

mvn -f backend\pom.xml spring-boot:run
```

If PowerShell says `mvn` is not recognized, install Maven 3.9+ and add its `bin`
directory to `PATH`, or invoke `mvn.cmd` by its full path. The app applies its
Flyway schema migrations and seeds demo users on first startup.

## Option B: Docker Compose

1. Copy `.env.example` to `.env`.
2. Replace the MySQL password placeholders with strong local-only passwords.
3. Set `BMB_BOOTSTRAP_PASSWORD` in `.env` to a strong local demo password.
4. From the project root, run:

   ```powershell
   docker compose --env-file .env up --build
   ```

## Open the app

- Frontend: <http://localhost:8080/>
- Login: <http://localhost:8080/login.html>
- API health: <http://localhost:8080/api/v1/health>

Keep the terminal running the backend open; press `Ctrl+C` there to stop it.

## View MySQL data

Connect with MySQL Workbench using host `127.0.0.1`, port `3306`, database `bmb`,
and user `bmb_app`. Or connect from a terminal:

```powershell
mysql -h 127.0.0.1 -P 3306 -u bmb_app -p bmb
```

Enter the `DB_PASSWORD` value when prompted. Useful read-only queries:

```sql
SHOW TABLES;
SELECT account_id, customer_id, balance, status FROM bank_accounts LIMIT 20;
SELECT transaction_id, transaction_type, amount, status, created_at
FROM bank_transactions ORDER BY created_at DESC LIMIT 20;
```

Do not query or share `password_hash` values from `app_users`.

## Reset demo passwords once

For an existing local database, set `BMB_BOOTSTRAP_PASSWORD` to the desired
local password and set `BMB_RESET_DEMO_PASSWORD=true` for one startup. Set it
back to `false` afterward. This resets seeded demo users; it does not reset
MySQL's database-user password.
