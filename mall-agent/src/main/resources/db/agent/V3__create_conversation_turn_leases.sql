CREATE TABLE ai_conversation_turn_lease (
  conversation_id BIGINT NOT NULL,
  owner_token VARCHAR(36) NOT NULL,
  expires_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (conversation_id),
  CONSTRAINT fk_ai_turn_lease_conversation FOREIGN KEY (conversation_id)
    REFERENCES ai_conversation (id) ON DELETE CASCADE,
  INDEX idx_ai_turn_lease_expiry (expires_at)
);
