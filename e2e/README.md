# Browser test setup

These Playwright tests must use an isolated test database, not the configured banking database.

1. In PowerShell, start the backend from the repository root with H2:

   ```powershell
   $secure = Read-Host 'Isolated E2E password' -AsSecureString
   $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
   try { $env:BMB_BOOTSTRAP_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
   finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
   $env:DB_URL = 'jdbc:h2:mem:bmb_e2e;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE'
   $env:DB_USERNAME = 'sa'
   $env:DB_PASSWORD = ''
   & "$env:USERPROFILE\tools\apache-maven-3.10.2\bin\mvn.cmd" -f backend\pom.xml '-Dspring-boot.run.useTestClasspath=true' spring-boot:run
   ```

2. In another PowerShell window, install test dependencies and Chromium once, then run:

   ```powershell
   $secure = Read-Host 'Isolated E2E password' -AsSecureString
   $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
   try { $env:BMB_E2E_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
   finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
   Set-Location e2e
   npm.cmd install
   npx.cmd playwright install chromium
   npm.cmd test
   Remove-Item Env:BMB_E2E_PASSWORD
   ```

   To run the same suite in installed Microsoft Edge, set:

   ```powershell
   $env:BMB_E2E_CHANNEL = 'msedge'
   npm.cmd test
   ```

Use the same environment-only value in both PowerShell windows. The database is in memory and disappears when the backend stops. The suite covers both manager and customer sign-in, customer-owned transaction flows, approval/status, search, responsive layouts, and persisted simulation results.
