CREATE TABLE IF NOT EXISTS ec_member_read_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    member_id BIGINT NOT NULL,
    member_nickname VARCHAR(100) NULL,
    member_icon VARCHAR(500) NULL,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(500) NOT NULL,
    product_pic VARCHAR(1000) NULL,
    product_sub_title VARCHAR(500) NULL,
    product_price VARCHAR(40) NULL,
    create_time DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_read_product (member_id, product_id),
    KEY idx_member_read_time (member_id, create_time DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS ec_member_product_collection (
    id BIGINT NOT NULL AUTO_INCREMENT,
    member_id BIGINT NOT NULL,
    member_nickname VARCHAR(100) NULL,
    member_icon VARCHAR(500) NULL,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(500) NOT NULL,
    product_pic VARCHAR(1000) NULL,
    product_sub_title VARCHAR(500) NULL,
    product_price VARCHAR(40) NULL,
    create_time DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_collection_product (member_id, product_id),
    KEY idx_member_collection_time (member_id, create_time DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS ec_member_brand_attention (
    id BIGINT NOT NULL AUTO_INCREMENT,
    member_id BIGINT NOT NULL,
    member_nickname VARCHAR(100) NULL,
    member_icon VARCHAR(500) NULL,
    brand_id BIGINT NOT NULL,
    brand_name VARCHAR(255) NOT NULL,
    brand_logo VARCHAR(1000) NULL,
    brand_city VARCHAR(100) NULL,
    create_time DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_attention_brand (member_id, brand_id),
    KEY idx_member_attention_time (member_id, create_time DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
