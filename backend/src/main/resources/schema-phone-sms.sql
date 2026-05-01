CREATE TABLE IF NOT EXISTS phone_numbers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    phone VARCHAR(20) NOT NULL UNIQUE,
    keyword VARCHAR(100) NOT NULL DEFAULT '',
    status VARCHAR(32) NOT NULL DEFAULT 'available',
    notes VARCHAR(255),
    reuse_count INT NOT NULL DEFAULT 0,
    cooldown_until DATETIME,
    last_used_at DATETIME,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_phone_numbers_status (status),
    INDEX idx_phone_numbers_phone (phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS phone_card_bindings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    card_id BIGINT NOT NULL,
    phone_number_id BIGINT NOT NULL,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    token_suffix VARCHAR(12),
    status VARCHAR(32) NOT NULL DEFAULT 'pending',
    current_attempt_id BIGINT,
    expires_at DATETIME NOT NULL,
    membership_days INT NOT NULL DEFAULT 0,
    success_count INT NOT NULL DEFAULT 0,
    max_success_count INT NOT NULL DEFAULT 2,
    revoked_at DATETIME,
    used_at DATETIME,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_phone_bindings_card_id (card_id),
    INDEX idx_phone_bindings_phone_number_id (phone_number_id),
    INDEX idx_phone_bindings_status (status),
    INDEX idx_phone_bindings_expires_at (expires_at),
    CONSTRAINT fk_phone_bindings_phone FOREIGN KEY (phone_number_id) REFERENCES phone_numbers(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS sms_attempts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    binding_id BIGINT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'queued',
    poll_count INT NOT NULL DEFAULT 0,
    sms_content TEXT,
    error_msg VARCHAR(500),
    ip_address VARCHAR(45),
    release_result VARCHAR(500),
    started_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at DATETIME,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_sms_attempts_binding_id (binding_id),
    INDEX idx_sms_attempts_status (status),
    INDEX idx_sms_attempts_created_at (created_at),
    CONSTRAINT fk_sms_attempts_binding FOREIGN KEY (binding_id) REFERENCES phone_card_bindings(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS sms_attempt_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    attempt_id BIGINT NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    raw_response TEXT,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_sms_attempt_events_attempt_id (attempt_id),
    INDEX idx_sms_attempt_events_event_type (event_type),
    CONSTRAINT fk_sms_attempt_events_attempt FOREIGN KEY (attempt_id) REFERENCES sms_attempts(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
