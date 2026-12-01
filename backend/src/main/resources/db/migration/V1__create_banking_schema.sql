CREATE TABLE branches (
  branch_id VARCHAR(16) PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  city VARCHAR(80) NOT NULL,
  code VARCHAR(16) NOT NULL UNIQUE
);

CREATE TABLE app_users (
  user_id VARCHAR(24) PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  email VARCHAR(190) NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  role VARCHAR(24) NOT NULL,
  branch_id VARCHAR(16) NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CONSTRAINT fk_user_branch FOREIGN KEY (branch_id) REFERENCES branches(branch_id),
  CONSTRAINT ck_user_role CHECK (role IN ('LEADER', 'ADMIN_HEAD', 'MANAGER', 'CUSTOMER')),
  CONSTRAINT ck_user_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE TABLE bank_accounts (
  account_id VARCHAR(24) PRIMARY KEY,
  customer_id VARCHAR(24) NOT NULL UNIQUE,
  branch_id VARCHAR(16) NOT NULL,
  balance DECIMAL(19, 2) NOT NULL DEFAULT 0.00,
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CONSTRAINT fk_account_customer FOREIGN KEY (customer_id) REFERENCES app_users(user_id),
  CONSTRAINT fk_account_branch FOREIGN KEY (branch_id) REFERENCES branches(branch_id),
  CONSTRAINT ck_account_balance CHECK (balance >= 0),
  CONSTRAINT ck_account_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE TABLE bank_transactions (
  transaction_id VARCHAR(64) PRIMARY KEY,
  request_fingerprint CHAR(64) NOT NULL,
  transaction_type VARCHAR(16) NOT NULL,
  source_account_id VARCHAR(24) NULL,
  destination_account_id VARCHAR(24) NULL,
  amount DECIMAL(19, 2) NOT NULL,
  status VARCHAR(16) NOT NULL,
  failure_reason VARCHAR(500) NULL,
  initiated_by VARCHAR(24) NOT NULL,
  channel VARCHAR(16) NOT NULL DEFAULT 'BRANCH',
  worker_name VARCHAR(100) NOT NULL,
  duration_ms BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  completed_at TIMESTAMP(6) NULL,
  CONSTRAINT fk_transaction_actor FOREIGN KEY (initiated_by) REFERENCES app_users(user_id),
  CONSTRAINT ck_transaction_type CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
  CONSTRAINT ck_transaction_status CHECK (status IN ('PROCESSING', 'SUCCESS', 'FAILED', 'REJECTED')),
  CONSTRAINT ck_transaction_amount CHECK (amount > 0),
  INDEX idx_transaction_created (created_at),
  INDEX idx_transaction_status_created (status, created_at),
  INDEX idx_transaction_source (source_account_id, created_at),
  INDEX idx_transaction_destination (destination_account_id, created_at)
);

CREATE TABLE ledger_entries (
  entry_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  transaction_id VARCHAR(64) NOT NULL,
  account_id VARCHAR(24) NOT NULL,
  entry_type VARCHAR(8) NOT NULL,
  amount DECIMAL(19, 2) NOT NULL,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CONSTRAINT fk_ledger_transaction FOREIGN KEY (transaction_id) REFERENCES bank_transactions(transaction_id),
  CONSTRAINT fk_ledger_account FOREIGN KEY (account_id) REFERENCES bank_accounts(account_id),
  CONSTRAINT ck_ledger_type CHECK (entry_type IN ('DEBIT', 'CREDIT')),
  CONSTRAINT ck_ledger_amount CHECK (amount > 0),
  INDEX idx_ledger_account_created (account_id, created_at)
);

CREATE TABLE transaction_audit (
  audit_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  transaction_id VARCHAR(64) NOT NULL,
  event_type VARCHAR(32) NOT NULL,
  outcome VARCHAR(16) NOT NULL,
  reason VARCHAR(500) NULL,
  worker_name VARCHAR(100) NOT NULL,
  duration_ms BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CONSTRAINT fk_audit_transaction FOREIGN KEY (transaction_id) REFERENCES bank_transactions(transaction_id),
  INDEX idx_audit_transaction_created (transaction_id, created_at)
);

CREATE TABLE profile_requests (
  request_id VARCHAR(32) PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  email VARCHAR(190) NOT NULL,
  requested_role VARCHAR(24) NOT NULL,
  branch_id VARCHAR(16) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  reviewed_by VARCHAR(24) NULL,
  reviewed_at TIMESTAMP(6) NULL,
  CONSTRAINT fk_profile_branch FOREIGN KEY (branch_id) REFERENCES branches(branch_id),
  CONSTRAINT fk_profile_reviewer FOREIGN KEY (reviewed_by) REFERENCES app_users(user_id),
  CONSTRAINT ck_profile_role CHECK (requested_role IN ('MANAGER', 'ADMIN_HEAD')),
  CONSTRAINT ck_profile_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
  INDEX idx_profile_status_created (status, created_at)
);

CREATE TABLE auth_sessions (
  token_hash CHAR(64) PRIMARY KEY,
  user_id VARCHAR(24) NOT NULL,
  expires_at TIMESTAMP(6) NOT NULL,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CONSTRAINT fk_session_user FOREIGN KEY (user_id) REFERENCES app_users(user_id),
  INDEX idx_session_expiry (expires_at)
);
