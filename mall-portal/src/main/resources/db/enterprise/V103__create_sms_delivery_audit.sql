CREATE TABLE ec_sms_delivery (
    id BIGINT NOT NULL AUTO_INCREMENT,
    telephone VARCHAR(32) NOT NULL,
    purpose VARCHAR(24) NOT NULL,
    provider VARCHAR(24) NOT NULL,
    code_hash VARCHAR(64) NOT NULL,
    code_salt VARCHAR(64) NOT NULL,
    status VARCHAR(24) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_ec_sms_phone_time (telephone, created_at),
    CONSTRAINT chk_ec_sms_purpose CHECK (purpose IN ('REGISTER', 'RESET_PASSWORD', 'LOGIN')),
    CONSTRAINT chk_ec_sms_status CHECK (status IN ('SANDBOX_DELIVERED', 'DELIVERED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
