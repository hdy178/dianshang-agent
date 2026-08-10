CREATE TABLE mms_shop_audit (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    action VARCHAR(32) NOT NULL,
    previous_status VARCHAR(24) NULL,
    current_status VARCHAR(24) NOT NULL,
    reviewer_member_id BIGINT NULL,
    review_note VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_mms_shop_audit_shop_time (shop_id, created_at),
    CONSTRAINT fk_mms_shop_audit_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT chk_mms_shop_audit_action CHECK (action IN ('SUBMIT', 'APPROVE', 'REJECT', 'SUSPEND', 'CLOSE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_shop_qualification (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    qualification_type VARCHAR(32) NOT NULL,
    document_url VARCHAR(500) NOT NULL,
    valid_until DATE NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    review_note VARCHAR(500) NULL,
    reviewer_member_id BIGINT NULL,
    reviewed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_mms_shop_qualification_status (shop_id, status),
    CONSTRAINT fk_mms_shop_qualification_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT chk_mms_shop_qualification_type CHECK (qualification_type IN ('BUSINESS_LICENSE', 'BRAND_AUTHORIZATION', 'IDENTITY', 'OTHER')),
    CONSTRAINT chk_mms_shop_qualification_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_product_audit (
    id BIGINT NOT NULL AUTO_INCREMENT,
    product_id BIGINT NOT NULL,
    shop_id BIGINT NOT NULL,
    action VARCHAR(32) NOT NULL,
    previous_status VARCHAR(24) NULL,
    current_status VARCHAR(24) NOT NULL,
    reviewer_member_id BIGINT NULL,
    review_note VARCHAR(500) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_mms_product_audit_product_time (product_id, created_at),
    KEY idx_mms_product_audit_shop_status (shop_id, current_status),
    CONSTRAINT fk_mms_product_audit_product FOREIGN KEY (product_id) REFERENCES pms_product (id),
    CONSTRAINT fk_mms_product_audit_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT chk_mms_product_audit_action CHECK (action IN ('SUBMIT', 'APPROVE', 'REJECT', 'PUBLISH', 'OFFLINE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_home_resource (
    id BIGINT NOT NULL AUTO_INCREMENT,
    resource_slot VARCHAR(32) NOT NULL,
    shop_id BIGINT NULL,
    product_id BIGINT NULL,
    title VARCHAR(160) NOT NULL,
    image_url VARCHAR(500) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    boost_score DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    starts_at DATETIME(6) NULL,
    ends_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_mms_home_resource_slot_active (resource_slot, status, starts_at, ends_at, sort_order),
    CONSTRAINT fk_mms_home_resource_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT fk_mms_home_resource_product FOREIGN KEY (product_id) REFERENCES pms_product (id),
    CONSTRAINT chk_mms_home_resource_slot CHECK (resource_slot IN ('BANNER', 'FEATURED', 'NEW', 'HOT', 'BRAND')),
    CONSTRAINT chk_mms_home_resource_status CHECK (status IN ('DRAFT', 'ACTIVE', 'INACTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_product_recommend_score (
    product_id BIGINT NOT NULL,
    shop_id BIGINT NOT NULL,
    sales_score DECIMAL(12,4) NOT NULL DEFAULT 0.0000,
    conversion_score DECIMAL(12,4) NOT NULL DEFAULT 0.0000,
    rating_score DECIMAL(12,4) NOT NULL DEFAULT 0.0000,
    inventory_score DECIMAL(12,4) NOT NULL DEFAULT 0.0000,
    freshness_score DECIMAL(12,4) NOT NULL DEFAULT 0.0000,
    resource_score DECIMAL(12,4) NOT NULL DEFAULT 0.0000,
    total_score DECIMAL(12,4) NOT NULL DEFAULT 0.0000,
    calculated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (product_id),
    KEY idx_mms_product_recommend_public (shop_id, total_score DESC, calculated_at DESC),
    CONSTRAINT fk_mms_product_recommend_product FOREIGN KEY (product_id) REFERENCES pms_product (id),
    CONSTRAINT fk_mms_product_recommend_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
