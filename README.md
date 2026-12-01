# BMB – Big Money Banking (Frontend)

Big Money Banking NewGen Assessment.

Fully client-side prototype for the Multi-Threaded Banking Transaction Processing System.

## Seed Data
- **2 Leaders** – full authority, approve profiles, run tests
- **5 Admin Heads** – engine + tests
- **3 Managers** – branch ops, ATM / Internet / Mobile / Branch channels
- **10 Branches**
- **100 Customers** (each with unique ID + password)

## Demo Credentials

| Role | ID / Email | Password |
|------|------------|----------|
| Leader | LDR001 / aarav.malhotra@bmb.bank | Leader@2026 |
| Leader | LDR002 / priya.sharma@bmb.bank | Leader@2026 |
| Admin Head | ADM001 / rohan.kapoor@bmb.bank | Admin@2026 |
| Manager | MGR001 / neha.gupta@bmb.bank | Manager@2026 |
| Customer | CUS001 … | Cust@1001 … |

## Flow
1. Open `index.html`
2. Click **Sign In** → popup asks “Who are you?”
3. Select role → enter credentials (demo accounts shown)
4. Dashboard opens (role-gated)
5. **Leaders** see: Test Simulator (10 cases) + Profile Approvals
6. **Managers** see: Channels (ATM, Internet, Mobile, Branch)
7. New Profile requests require Leader approval

## Test Simulator
Only Leaders / Admin Heads can run the 10 predefined test cases (concurrency, idempotency, negative balance, etc.). Runs only when the investigator clicks “Run Test”.

## Files
- `index.html` – Landing + Sign-in popup
- `dashboard.html` – Role-aware engine console
- `js/seed-data.js` – All users, branches, tests
- `js/auth.js` – Session (localStorage)
- `js/landing.js` / `js/dashboard.js` / `js/particles.js`
- `css/styles.css`

No backend yet – pure frontend. Ready for Java + SQL layer next.
