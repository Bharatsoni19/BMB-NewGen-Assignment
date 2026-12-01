ALTER TABLE app_users DROP CONSTRAINT ck_user_role;
ALTER TABLE app_users
  ADD CONSTRAINT ck_user_role CHECK (role IN ('IT', 'MANAGER', 'CUSTOMER', 'LEADER', 'ADMIN_HEAD'));

CREATE TABLE failed_transactions (
  failure_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  transaction_id VARCHAR(64) NOT NULL,
  error_category VARCHAR(48) NOT NULL,
  reason VARCHAR(500) NOT NULL,
  account_id VARCHAR(24) NULL,
  initiated_by VARCHAR(24) NULL,
  worker_name VARCHAR(100) NOT NULL,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CONSTRAINT fk_failed_transaction FOREIGN KEY (transaction_id) REFERENCES bank_transactions(transaction_id),
  INDEX idx_failed_category_created (error_category, created_at),
  INDEX idx_failed_transaction_id (transaction_id)
);

CREATE TABLE simulation_metrics (
  metric_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  batch_id VARCHAR(36) NOT NULL,
  simulation_type VARCHAR(32) NOT NULL,
  worker_count INT NOT NULL,
  transaction_count INT NOT NULL,
  success_count INT NOT NULL,
  rejected_count INT NOT NULL,
  failed_count INT NOT NULL,
  elapsed_ms BIGINT NOT NULL,
  tps DECIMAL(12, 2) NOT NULL,
  avg_duration_ms DECIMAL(10, 2) NOT NULL,
  max_duration_ms BIGINT NOT NULL,
  summary_json VARCHAR(4000) NULL,
  initiated_by VARCHAR(24) NOT NULL,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CONSTRAINT fk_sim_metrics_actor FOREIGN KEY (initiated_by) REFERENCES app_users(user_id),
  INDEX idx_sim_metrics_batch (batch_id),
  INDEX idx_sim_metrics_type_created (simulation_type, created_at)
);

CREATE TABLE security_events (
  event_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  event_type VARCHAR(48) NOT NULL,
  actor_id VARCHAR(24) NULL,
  source_ip VARCHAR(64) NULL,
  outcome VARCHAR(24) NOT NULL,
  details VARCHAR(500) NOT NULL,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  INDEX idx_security_type_created (event_type, created_at)
);

CREATE INDEX idx_transaction_actor_created ON bank_transactions (initiated_by, created_at);
CREATE INDEX idx_account_branch_status ON bank_accounts (branch_id, status);
