CREATE TABLE ec_checkout (
    id BIGINT NOT NULL AUTO_INCREMENT,
    checkout_no VARCHAR(64) NOT NULL,
    member_id BIGINT NOT NULL,
    address_id BIGINT NOT NULL,
    coupon_id BIGINT NULL,
    payment_method VARCHAR(24) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PREPARED',
    total_amount DECIMAL(14,2) NOT NULL,
    payable_amount DECIMAL(14,2) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ec_checkout_no (checkout_no),
    KEY idx_ec_checkout_member_time (member_id, created_at),
    CONSTRAINT fk_ec_checkout_member FOREIGN KEY (member_id) REFERENCES ums_member (id),
    CONSTRAINT fk_ec_checkout_address FOREIGN KEY (address_id) REFERENCES ums_member_receive_address (id),
    CONSTRAINT chk_ec_checkout_payment CHECK (payment_method IN ('SANDBOX', 'ALIPAY', 'WECHAT')),
    CONSTRAINT chk_ec_checkout_status CHECK (status IN ('PREPARED', 'ORDERED', 'PAID', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ec_checkout_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    checkout_id BIGINT NOT NULL,
    cart_item_id BIGINT NOT NULL,
    shop_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(14,2) NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    product_pic VARCHAR(500) NULL,
    sku_code VARCHAR(64) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ec_checkout_cart (checkout_id, cart_item_id),
    KEY idx_ec_checkout_item_shop (checkout_id, shop_id),
    CONSTRAINT fk_ec_checkout_item_checkout FOREIGN KEY (checkout_id) REFERENCES ec_checkout (id),
    CONSTRAINT fk_ec_checkout_item_shop FOREIGN KEY (shop_id) REFERENCES mms_shop (id),
    CONSTRAINT fk_ec_checkout_item_product FOREIGN KEY (product_id) REFERENCES pms_product (id),
    CONSTRAINT fk_ec_checkout_item_sku FOREIGN KEY (sku_id) REFERENCES pms_sku_stock (id),
    CONSTRAINT chk_ec_checkout_item_quantity CHECK (quantity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ec_action_receipt (
    id BIGINT NOT NULL AUTO_INCREMENT,
    member_id BIGINT NOT NULL,
    action_type VARCHAR(32) NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    resource_type VARCHAR(32) NOT NULL,
    resource_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ec_action_member_key (member_id, action_type, idempotency_key),
    KEY idx_ec_action_resource (resource_type, resource_id),
    CONSTRAINT fk_ec_action_member FOREIGN KEY (member_id) REFERENCES ums_member (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ec_payment (
    id BIGINT NOT NULL AUTO_INCREMENT,
    checkout_id BIGINT NOT NULL,
    provider VARCHAR(24) NOT NULL,
    provider_transaction_no VARCHAR(80) NOT NULL,
    amount DECIMAL(14,2) NOT NULL,
    status VARCHAR(24) NOT NULL,
    paid_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ec_payment_checkout (checkout_id),
    UNIQUE KEY uk_ec_payment_provider_txn (provider, provider_transaction_no),
    CONSTRAINT fk_ec_payment_checkout FOREIGN KEY (checkout_id) REFERENCES ec_checkout (id),
    CONSTRAINT chk_ec_payment_status CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'REFUNDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ec_shipment (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    provider VARCHAR(24) NOT NULL,
    tracking_number VARCHAR(80) NOT NULL,
    status VARCHAR(24) NOT NULL,
    shipped_at DATETIME(6) NOT NULL,
    delivered_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ec_shipment_order (order_id),
    UNIQUE KEY uk_ec_shipment_tracking (tracking_number),
    CONSTRAINT fk_ec_shipment_order FOREIGN KEY (order_id) REFERENCES oms_order (id),
    CONSTRAINT chk_ec_shipment_status CHECK (status IN ('SHIPPED', 'DELIVERED', 'RETURNED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ec_return_case (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    reason VARCHAR(200) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'REQUESTED',
    requested_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    resolved_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ec_return_order_item (order_item_id),
    KEY idx_ec_return_member_time (member_id, requested_at),
    CONSTRAINT fk_ec_return_order FOREIGN KEY (order_id) REFERENCES oms_order (id),
    CONSTRAINT fk_ec_return_order_item FOREIGN KEY (order_item_id) REFERENCES oms_order_item (id),
    CONSTRAINT fk_ec_return_member FOREIGN KEY (member_id) REFERENCES ums_member (id),
    CONSTRAINT chk_ec_return_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'RETURNING', 'REFUNDED', 'CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
