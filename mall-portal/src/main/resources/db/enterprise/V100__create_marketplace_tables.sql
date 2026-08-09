CREATE TABLE mms_merchant_application (
    id BIGINT NOT NULL AUTO_INCREMENT,
    applicant_member_id BIGINT NOT NULL,
    legal_name VARCHAR(100) NOT NULL,
    company_name VARCHAR(160) NOT NULL,
    registration_no VARCHAR(64) NOT NULL,
    contact_phone VARCHAR(32) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'SUBMITTED',
    review_note VARCHAR(500) NULL,
    reviewer_member_id BIGINT NULL,
    submitted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    reviewed_at DATETIME(6) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mms_application_registration (registration_no),
    KEY idx_mms_application_member_status (applicant_member_id, status),
    CONSTRAINT fk_mms_application_member FOREIGN KEY (applicant_member_id) REFERENCES ums_member (id),
    CONSTRAINT chk_mms_application_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_shop (
    id BIGINT NOT NULL AUTO_INCREMENT,
    owner_member_id BIGINT NOT NULL,
    merchant_application_id BIGINT NULL,
    name VARCHAR(120) NOT NULL,
    shop_code VARCHAR(40) NOT NULL,
    logo_url VARCHAR(500) NULL,
    banner_url VARCHAR(500) NULL,
    description VARCHAR(1000) NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    customer_service_status VARCHAR(24) NOT NULL DEFAULT 'ONLINE',
    rating DECIMAL(3,2) NOT NULL DEFAULT 5.00,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mms_shop_name (name),
    UNIQUE KEY uk_mms_shop_code (shop_code),
    KEY idx_mms_shop_owner_status (owner_member_id, status),
    CONSTRAINT fk_mms_shop_owner FOREIGN KEY (owner_member_id) REFERENCES ums_member (id),
    CONSTRAINT fk_mms_shop_application FOREIGN KEY (merchant_application_id) REFERENCES mms_merchant_application (id),
    CONSTRAINT chk_mms_shop_status CHECK (status IN ('PENDING', 'ACTIVE', 'SUSPENDED', 'CLOSED')),
    CONSTRAINT chk_mms_shop_service_status CHECK (customer_service_status IN ('ONLINE', 'BUSY', 'OFFLINE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_shop_staff (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    role VARCHAR(24) NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'ENABLED',
    max_conversations INT NOT NULL DEFAULT 8,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mms_shop_staff_member (shop_id, member_id),
    KEY idx_mms_shop_staff_queue (shop_id, role, status),
    CONSTRAINT fk_mms_shop_staff_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT fk_mms_shop_staff_member FOREIGN KEY (member_id) REFERENCES ums_member (id),
    CONSTRAINT chk_mms_shop_staff_role CHECK (role IN ('OWNER', 'ADMIN', 'CATALOG', 'ORDER', 'FINANCE', 'CUSTOMER_SERVICE')),
    CONSTRAINT chk_mms_shop_staff_status CHECK (status IN ('ENABLED', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_product_ownership (
    product_id BIGINT NOT NULL,
    shop_id BIGINT NOT NULL,
    merchant_sku VARCHAR(64) NOT NULL,
    listing_status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (product_id),
    UNIQUE KEY uk_mms_shop_merchant_sku (shop_id, merchant_sku),
    KEY idx_mms_product_shop_status (shop_id, listing_status),
    CONSTRAINT fk_mms_product_ownership_product FOREIGN KEY (product_id) REFERENCES pms_product (id),
    CONSTRAINT fk_mms_product_ownership_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT chk_mms_listing_status CHECK (listing_status IN ('DRAFT', 'REVIEW', 'PUBLISHED', 'SUSPENDED', 'ARCHIVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_inventory_ledger (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    change_type VARCHAR(24) NOT NULL,
    quantity_delta INT NOT NULL,
    quantity_after INT NOT NULL,
    reference_type VARCHAR(32) NULL,
    reference_id VARCHAR(80) NULL,
    idempotency_key VARCHAR(80) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mms_inventory_idempotency (shop_id, idempotency_key),
    KEY idx_mms_inventory_product_time (product_id, created_at),
    CONSTRAINT fk_mms_inventory_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT fk_mms_inventory_product FOREIGN KEY (product_id) REFERENCES pms_product (id),
    CONSTRAINT fk_mms_inventory_sku FOREIGN KEY (sku_id) REFERENCES pms_sku_stock (id),
    CONSTRAINT chk_mms_inventory_type CHECK (change_type IN ('INITIAL', 'RESTOCK', 'RESERVE', 'RELEASE', 'SALE', 'RETURN', 'ADJUST'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_order_shop (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    shop_id BIGINT NOT NULL,
    parent_checkout_no VARCHAR(64) NULL,
    fulfillment_status VARCHAR(24) NOT NULL DEFAULT 'PENDING_PAYMENT',
    merchant_note VARCHAR(500) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mms_order_shop_order (order_id),
    KEY idx_mms_order_shop_status (shop_id, fulfillment_status, created_at),
    CONSTRAINT fk_mms_order_shop_order FOREIGN KEY (order_id) REFERENCES oms_order (id),
    CONSTRAINT fk_mms_order_shop_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT chk_mms_fulfillment_status CHECK (fulfillment_status IN ('PENDING_PAYMENT', 'PAID', 'PICKING', 'SHIPPED', 'COMPLETED', 'CANCELLED', 'AFTER_SALE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_statement (
    id BIGINT NOT NULL AUTO_INCREMENT,
    shop_id BIGINT NOT NULL,
    statement_no VARCHAR(64) NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    gross_amount DECIMAL(14,2) NOT NULL DEFAULT 0,
    commission_amount DECIMAL(14,2) NOT NULL DEFAULT 0,
    refund_amount DECIMAL(14,2) NOT NULL DEFAULT 0,
    settlement_amount DECIMAL(14,2) NOT NULL DEFAULT 0,
    status VARCHAR(24) NOT NULL DEFAULT 'OPEN',
    settled_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mms_statement_no (statement_no),
    UNIQUE KEY uk_mms_statement_period (shop_id, period_start, period_end),
    KEY idx_mms_statement_status (shop_id, status),
    CONSTRAINT fk_mms_statement_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT chk_mms_statement_status CHECK (status IN ('OPEN', 'CONFIRMED', 'PAID', 'DISPUTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE mms_statement_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    statement_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    item_type VARCHAR(24) NOT NULL,
    amount DECIMAL(14,2) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mms_statement_order_type (statement_id, order_id, item_type),
    CONSTRAINT fk_mms_statement_item_statement FOREIGN KEY (statement_id) REFERENCES mms_statement (id),
    CONSTRAINT fk_mms_statement_item_order FOREIGN KEY (order_id) REFERENCES oms_order (id),
    CONSTRAINT chk_mms_statement_item_type CHECK (item_type IN ('SALE', 'COMMISSION', 'REFUND', 'ADJUSTMENT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
