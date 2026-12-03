ALTER TABLE bank_accounts DROP CONSTRAINT ck_account_status;
ALTER TABLE bank_accounts
  ADD CONSTRAINT ck_account_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'BLOCKED', 'RECEIVE_ONLY'));

ALTER TABLE bank_accounts
  ADD COLUMN transactions_blocked BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE bank_accounts
SET status = 'BLOCKED'
WHERE status = 'ACTIVE' AND balance <= 5000.00;

ALTER TABLE bank_accounts
  ADD CONSTRAINT ck_account_minimum_balance_state
  CHECK (balance > 5000.00 OR status IN ('BLOCKED', 'RECEIVE_ONLY', 'INACTIVE'));

CREATE TABLE account_control_requests (
  request_id VARCHAR(40) PRIMARY KEY,
  account_id VARCHAR(24) NOT NULL,
  customer_id VARCHAR(24) NOT NULL,
  request_type VARCHAR(32) NOT NULL,
  reason VARCHAR(240) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  requested_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  reviewed_by VARCHAR(24) NULL,
  reviewed_at TIMESTAMP(6) NULL,
  CONSTRAINT fk_control_request_account FOREIGN KEY (account_id) REFERENCES bank_accounts(account_id),
  CONSTRAINT fk_control_request_customer FOREIGN KEY (customer_id) REFERENCES app_users(user_id),
  CONSTRAINT fk_control_request_reviewer FOREIGN KEY (reviewed_by) REFERENCES app_users(user_id),
  CONSTRAINT ck_control_request_type CHECK (request_type IN (
    'BLOCK_ACCOUNT', 'UNBLOCK_ACCOUNT', 'BLOCK_TRANSACTIONS', 'UNBLOCK_TRANSACTIONS'
  )),
  CONSTRAINT ck_control_request_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
  INDEX idx_control_request_status_created (status, requested_at),
  INDEX idx_control_request_customer_created (customer_id, requested_at)
);
