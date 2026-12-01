ALTER TABLE profile_requests DROP CONSTRAINT ck_profile_role;
ALTER TABLE profile_requests
  ADD CONSTRAINT ck_profile_role CHECK (requested_role IN ('MANAGER', 'ADMIN_HEAD', 'CUSTOMER'));

CREATE TABLE simulation_runs (
  run_id VARCHAR(36) PRIMARY KEY,
  batch_id VARCHAR(36) NULL,
  test_id VARCHAR(16) NOT NULL,
  status VARCHAR(16) NOT NULL,
  message VARCHAR(1000) NOT NULL,
  initiated_by VARCHAR(24) NOT NULL,
  duration_ms BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CONSTRAINT fk_simulation_actor FOREIGN KEY (initiated_by) REFERENCES app_users(user_id),
  CONSTRAINT ck_simulation_status CHECK (status IN ('PASSED', 'FAILED')),
  INDEX idx_simulation_created (created_at),
  INDEX idx_simulation_batch (batch_id, created_at)
);
