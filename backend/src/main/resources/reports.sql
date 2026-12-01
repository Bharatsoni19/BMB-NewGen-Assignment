-- 1. Transaction outcome totals
SELECT status, COUNT(*) AS transaction_count, SUM(amount) AS total_amount
FROM bank_transactions
GROUP BY status
ORDER BY transaction_count DESC;

-- 2. Transaction volume and value by branch (a transfer is counted once per participating branch)
WITH branch_transactions AS (
  SELECT a.branch_id, t.transaction_id, t.amount, t.status
  FROM bank_transactions t
  JOIN bank_accounts a ON a.account_id = t.source_account_id
  UNION
  SELECT a.branch_id, t.transaction_id, t.amount, t.status
  FROM bank_transactions t
  JOIN bank_accounts a ON a.account_id = t.destination_account_id
)
SELECT b.branch_id, b.name, COUNT(*) AS transaction_count,
       SUM(bt.amount) AS transaction_value,
       SUM(CASE WHEN bt.status = 'SUCCESS' THEN 1 ELSE 0 END) AS successful_count
FROM branch_transactions bt
JOIN branches b ON b.branch_id = bt.branch_id
GROUP BY b.branch_id, b.name
ORDER BY transaction_count DESC;

-- 3. Accounts with the highest ledger activity
SELECT a.account_id, a.customer_id,
       COUNT(l.entry_id) AS entry_count,
       SUM(CASE WHEN l.entry_type = 'CREDIT' THEN l.amount ELSE 0 END) AS total_credits,
       SUM(CASE WHEN l.entry_type = 'DEBIT' THEN l.amount ELSE 0 END) AS total_debits
FROM bank_accounts a
LEFT JOIN ledger_entries l ON l.account_id = a.account_id
GROUP BY a.account_id, a.customer_id
ORDER BY entry_count DESC
LIMIT 20;

-- 4. Rejections grouped by reason
SELECT failure_reason, COUNT(*) AS rejection_count
FROM bank_transactions
WHERE status = 'REJECTED'
GROUP BY failure_reason
ORDER BY rejection_count DESC;

-- 5. Processing time and throughput by transaction type and worker
SELECT transaction_type, worker_name, COUNT(*) AS transaction_count,
       AVG(duration_ms) AS average_duration_ms,
       MAX(duration_ms) AS maximum_duration_ms
FROM bank_transactions
WHERE status IN ('SUCCESS', 'FAILED', 'REJECTED')
GROUP BY transaction_type, worker_name
ORDER BY transaction_count DESC;

EXPLAIN
SELECT transaction_id, transaction_type, status, amount, created_at
FROM bank_transactions
WHERE status = 'REJECTED' AND created_at >= CURRENT_TIMESTAMP - INTERVAL 1 DAY
ORDER BY created_at DESC;
