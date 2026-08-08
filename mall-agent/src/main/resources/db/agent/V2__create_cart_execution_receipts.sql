CREATE TABLE ai_cart_execution (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  idempotency_key VARCHAR(80) NOT NULL,
  payload_hash VARCHAR(64) NOT NULL,
  status VARCHAR(16) NOT NULL,
  cart_item_id BIGINT NULL,
  result_quantity INT NULL,
  created_at TIMESTAMP(6) NOT NULL,
  completed_at TIMESTAMP(6) NULL,
  PRIMARY KEY (id),
  CONSTRAINT uk_ai_cart_execution UNIQUE (member_id, idempotency_key)
);
