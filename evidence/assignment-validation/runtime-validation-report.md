# Runtime Validation Report

**Generated**: 2026-12-01
**Target**: BMB Banking Engine and browser frontend

## Summary

| Check | Status | Result |
|---|---|---|
| Spring application context | PASS | Test contexts started on Spring Boot 4.0.9 with Java 25.0.5.1 and isolated H2. |
| Backend compilation and tests | PASS | `mvn clean test -q`; 16 tests, 15 passed, 0 failed, 1 opt-in test skipped. |
| 50k transaction load test | PASS | 50,000 transactions at 1, 5, 10, and 20 workers; 200,000 total, 0 failures. |
| Java dependency scan | PASS WITH LIMITATIONS | OSV fallback queried 97 resolved Maven dependencies and returned no advisories. The primary scanner was unavailable. |
| Browser E2E after Boot 4 migration | NOT RUN | Previous Chromium and Edge runs passed 6/6 before the Java dependency migration. |
| MySQL and container validation | NOT RUN | Docker is unavailable; database checks used isolated H2 only. |

**Overall**: Backend checks pass, with deployment and production-security limitations below. This is not a production-readiness sign-off.

## Test Evidence

- Backend results: [test-execution.txt](./test-execution.txt)
- Isolated test-context record: [application-startup.txt](./application-startup.txt)
- Latest load measurements: [performance-50k.csv](./performance-50k.csv)
- Dependency remediation details: [cve-fix-summary.md](./cve-fix-summary.md) and [final-cve-report.json](./final-cve-report.json)
- Surefire XML and text reports are in `backend/target/surefire-reports/`.

## Performance Results

The opt-in test generated 50,000 successful deposits per worker count against H2 in MySQL compatibility mode. Each run checked the final account balance. These figures are local H2 results, not a MySQL benchmark.

| Workers | Transactions | Failures | Elapsed | Throughput |
|---:|---:|---:|---:|---:|
| 1 | 50,000 | 0 | 32,569 ms | 1,535 tx/s |
| 5 | 50,000 | 0 | 28,320 ms | 1,765 tx/s |
| 10 | 50,000 | 0 | 26,969 ms | 1,853 tx/s |
| 20 | 50,000 | 0 | 17,836 ms | 2,803 tx/s |

The lower throughput than earlier measurements reflects run-to-run environment variability. No throughput guarantee should be inferred from this H2 run.

## Security and Assignment Findings

| Severity | Finding | Evidence / Required follow-up |
|---|---|---|
| High | MySQL transport security is unverified | The local default JDBC URL disables SSL. Configure TLS and secret management explicitly for any deployed environment. |
| Medium | Database behavior is not validated against MySQL | H2 does not validate MySQL locking, query planning, or migration behavior. Run migrations and integration tests against an isolated MySQL instance. |
| Medium | Assignment query-plan coverage may be incomplete | `backend/src/main/resources/reports.sql` contains one `EXPLAIN`; verify the assignment's requirement for multiple analyzed query plans. |
| Medium | Public profile-request submission has no observed rate limiting | Add abuse controls before exposing unauthenticated onboarding beyond a trusted local environment. |
| Medium | Logs are not structured JSON | Review operational logging before deployment; never log credentials, bearer tokens, or sensitive account details. |
| Informational | CVE scanner tool was unavailable | OSV fallback queried 97 resolved Maven coordinates and returned no advisories for the upgraded dependency set. This is best-effort, not a complete security audit. |

Authentication, account ownership, approvals, transaction processing, and simulation persistence are covered by the passing backend integration suite. Browser E2E results predate the Boot 4 migration and should be rerun before release.

## Known Gaps

- Docker-based MySQL integration and container image build were not run because Docker is unavailable.
- A standalone HTTP server readiness probe and browser suite were not rerun after the Boot 4 migration.
- Production TLS, credentials, query plans, rate limiting, and operational controls remain unverified.
- The Java dependency scan used OSV fallback because the primary scanner was unavailable.
