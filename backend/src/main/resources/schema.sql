CREATE TABLE IF NOT EXISTS accounts (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  login VARCHAR(40) NOT NULL UNIQUE,
  display_name VARCHAR(40) NOT NULL,
  password_hash VARCHAR(160) NOT NULL,
  role VARCHAR(12) NOT NULL,
  created_at BIGINT NOT NULL,
  CONSTRAINT ck_role CHECK (role IN ('STUDENT', 'REVIEWER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS user_sessions (
  token_hash CHAR(64) PRIMARY KEY,
  account_id BIGINT NOT NULL,
  expires_at BIGINT NOT NULL,
  FOREIGN KEY (account_id) REFERENCES accounts(id) ON DELETE CASCADE,
  INDEX ix_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS offers (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  owner_id BIGINT NOT NULL,
  company VARCHAR(80) NOT NULL,
  position_name VARCHAR(80) NOT NULL,
  city VARCHAR(40) NOT NULL,
  ad TEXT NOT NULL,
  chat TEXT NOT NULL,
  letter TEXT NOT NULL,
  version INT NOT NULL DEFAULT 1,
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL,
  FOREIGN KEY (owner_id) REFERENCES accounts(id) ON DELETE CASCADE,
  INDEX ix_offer_owner (owner_id, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS confirmations (
  offer_id BIGINT NOT NULL,
  field_key VARCHAR(32) NOT NULL,
  note VARCHAR(600) NOT NULL,
  updated_at BIGINT NOT NULL,
  PRIMARY KEY (offer_id, field_key),
  FOREIGN KEY (offer_id) REFERENCES offers(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS reviews (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  offer_id BIGINT NOT NULL,
  offer_version INT NOT NULL,
  excerpt TEXT NOT NULL,
  question VARCHAR(600) NOT NULL,
  submitted_at BIGINT NOT NULL,
  reviewer_id BIGINT NULL,
  reply VARCHAR(2000) NULL,
  replied_at BIGINT NULL,
  read_at BIGINT NULL,
  pending_slot TINYINT DEFAULT 1,
  CONSTRAINT ck_review_stage CHECK ((replied_at IS NULL AND pending_slot IS NOT NULL AND pending_slot = 1)
    OR (replied_at IS NOT NULL AND pending_slot IS NULL)),
  UNIQUE INDEX uq_one_pending (offer_id, pending_slot),
  INDEX ix_review_queue (replied_at, submitted_at),
  FOREIGN KEY (offer_id) REFERENCES offers(id) ON DELETE CASCADE,
  FOREIGN KEY (reviewer_id) REFERENCES accounts(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
