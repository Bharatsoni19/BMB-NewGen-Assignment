-- ============================================================================
-- BMB Banking Transaction Processing System — Assignment Reporting SQL & EXPLAIN
-- ============================================================================

-- Report 1: Top 10 accounts by transaction volume
SELECT a.account_id,
       a.customer_id,
       a.branch_id,
       COUNT(l.entry_id) AS transaction_volume,
       COALESCE(SUM(CASE WHEN l.entry_type = 'CREDIT' THEN l.amount ELSE 0 END), 0.00) AS total_credits,
       COALESCE(SUM(CASE WHEN l.entry_type = 'DEBIT' THEN l.amount ELSE 0 END), 0.00) AS total_debits,
       a.balance AS current_balance
FROM bank_accounts a
LEFT JOIN ledger_entries l ON l.account_id = a.account_id
WHERE a.account_id NOT LIKE 'TST%' AND a.account_id NOT LIKE 'SIM%'
GROUP BY a.account_id, a.customer_id, a.branch_id, a.balance
ORDER BY transaction_volume DESC, a.account_id ASC
LIMIT 10;

-- Report 2: Failed & rejected transactions grouped by error category and reason
SELECT f.error_category,
       f.reason,
       COUNT(*) AS failure_count,
       MAX(f.created_at) AS latest_occurrence
FROM failed_transactions f
GROUP BY f.error_category, f.reason
ORDER BY failure_count DESC;

-- Report 3: Daily transaction amount by transaction type
SELECT DATE(t.created_at) AS tx_date,
       t.transaction_type,
       t.status,
       COUNT(*) AS tx_count,
       SUM(t.amount) AS total_amount,
       ROUND(AVG(t.duration_ms), 2) AS avg_duration_ms
FROM bank_transactions t
WHERE t.transaction_id NOT LIKE 'TEST-%' AND t.transaction_id NOT LIKE 'SIM-%'
GROUP BY DATE(t.created_at), t.transaction_type, t.status
ORDER BY tx_date DESC, t.transaction_type ASC;

-- Report 4: Accounts with more than N transactions (example threshold N = 5)
SELECT a.account_id,
       a.customer_id,
       u.name AS customer_name,
       a.branch_id,
       COUNT(l.entry_id) AS entry_count,
       a.balance
FROM bank_accounts a
JOIN app_users u ON u.user_id = a.customer_id
JOIN ledger_entries l ON l.account_id = a.account_id
GROUP BY a.account_id, a.customer_id, u.name, a.branch_id, a.balance
HAVING COUNT(l.entry_id) > 5
ORDER BY entry_count DESC;

-- Report 5: Complete transaction history for a customer (example: CUS001)
SELECT t.transaction_id,
       t.transaction_type,
       t.source_account_id,
       t.destination_account_id,
       t.amount,
       t.status,
       t.failure_reason,
       t.channel,
       t.worker_name,
       t.duration_ms,
       t.created_at,
       t.completed_at
FROM bank_transactions t
JOIN bank_accounts a ON a.account_id IN (t.source_account_id, t.destination_account_id)
WHERE a.customer_id = 'CUS001'
  AND t.transaction_id NOT LIKE 'TEST-%'
ORDER BY t.created_at DESC;

-- Bonus Report 6: Five-branch coordination summary (BR01-BR05)
SELECT b.branch_id,
       b.name AS branch_name,
       COUNT(DISTINCT a.account_id) AS active_accounts,
       COALESCE(SUM(a.balance), 0.00) AS branch_liquidity
FROM branches b
LEFT JOIN bank_accounts a
  ON a.branch_id = b.branch_id AND a.status = 'ACTIVE' AND a.account_id LIKE 'ACC1%'
WHERE b.branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
GROUP BY b.branch_id, b.name
ORDER BY b.branch_id;

-- ============================================================================
-- Query Plan Analysis (EXPLAIN on 3+ core workload queries)
-- ============================================================================

-- EXPLAIN 1: Status + time-window scan uses composite index idx_transaction_status_created
EXPLAIN
SELECT transaction_id, transaction_type, status, amount, created_at
FROM bank_transactions
WHERE status = 'REJECTED' AND created_at >= CURRENT_TIMESTAMP - INTERVAL 1 DAY
ORDER BY created_at DESC;

-- EXPLAIN 2: Account ledger history uses composite index idx_ledger_account_created
EXPLAIN
SELECT entry_id, transaction_id, entry_type, amount, created_at
FROM ledger_entries
WHERE account_id = 'ACC1001'
ORDER BY created_at DESC
LIMIT 50;

-- EXPLAIN 3: Branch-scoped active customer lookup uses idx_account_branch_status
EXPLAIN
SELECT a.account_id, a.customer_id, a.balance
FROM bank_accounts a
WHERE a.branch_id = 'BR01' AND a.status = 'ACTIVE'
ORDER BY a.account_id;
