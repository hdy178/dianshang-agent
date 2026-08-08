CREATE TABLE ai_conversation (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  title VARCHAR(120) NOT NULL,
  status VARCHAR(24) NOT NULL,
  model_mode VARCHAR(24) NOT NULL,
  last_active_at TIMESTAMP(6) NOT NULL,
  created_at TIMESTAMP(6) NOT NULL,
  updated_at TIMESTAMP(6) NOT NULL,
  version BIGINT NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  INDEX idx_ai_conversation_member_active (member_id, last_active_at)
);

CREATE TABLE ai_pending_action (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  action_type VARCHAR(40) NOT NULL,
  payload_json LONGTEXT NOT NULL,
  payload_hash VARCHAR(64) NOT NULL,
  idempotency_key VARCHAR(80) NOT NULL,
  status VARCHAR(24) NOT NULL,
  expires_at TIMESTAMP(6) NOT NULL,
  executed_at TIMESTAMP(6) NULL,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT fk_ai_pending_conversation FOREIGN KEY (conversation_id)
    REFERENCES ai_conversation (id) ON DELETE CASCADE,
  UNIQUE KEY uk_ai_action_member_idempotency (member_id, idempotency_key),
  INDEX idx_ai_action_owner_status (member_id, status, expires_at)
);

CREATE TABLE ai_message (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  role VARCHAR(24) NOT NULL,
  content_text LONGTEXT NOT NULL,
  structured_content LONGTEXT NULL,
  prompt_version VARCHAR(80) NULL,
  model VARCHAR(80) NULL,
  input_tokens INT NULL,
  output_tokens INT NULL,
  first_token_ms BIGINT NULL,
  total_latency_ms BIGINT NULL,
  error_code VARCHAR(64) NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT fk_ai_message_conversation FOREIGN KEY (conversation_id)
    REFERENCES ai_conversation (id) ON DELETE CASCADE,
  INDEX idx_ai_message_conversation_created (conversation_id, created_at)
);

CREATE TABLE ai_tool_call (
  id BIGINT NOT NULL AUTO_INCREMENT,
  message_id BIGINT NOT NULL,
  tool_name VARCHAR(80) NOT NULL,
  arguments_json LONGTEXT NOT NULL,
  result_summary_json LONGTEXT NULL,
  status VARCHAR(24) NOT NULL,
  duration_ms BIGINT NULL,
  error_code VARCHAR(64) NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT fk_ai_tool_message FOREIGN KEY (message_id)
    REFERENCES ai_message (id) ON DELETE CASCADE,
  INDEX idx_ai_tool_message (message_id, created_at)
);

CREATE TABLE ai_agent_event (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  message_id BIGINT NOT NULL,
  sequence_no BIGINT NOT NULL,
  event_type VARCHAR(64) NOT NULL,
  payload_json LONGTEXT NOT NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT fk_ai_event_conversation FOREIGN KEY (conversation_id)
    REFERENCES ai_conversation (id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_event_message FOREIGN KEY (message_id)
    REFERENCES ai_message (id) ON DELETE CASCADE,
  UNIQUE KEY uk_ai_event_message_sequence (message_id, sequence_no),
  INDEX idx_ai_event_replay (conversation_id, message_id, sequence_no)
);

CREATE TABLE ai_user_memory (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_id BIGINT NOT NULL,
  preference_key VARCHAR(80) NOT NULL,
  value_json LONGTEXT NOT NULL,
  source_message_id BIGINT NULL,
  consent_version VARCHAR(40) NOT NULL,
  expires_at TIMESTAMP(6) NULL,
  deleted_at TIMESTAMP(6) NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT fk_ai_memory_source_message FOREIGN KEY (source_message_id)
    REFERENCES ai_message (id) ON DELETE SET NULL,
  INDEX idx_ai_memory_member_active (member_id, deleted_at)
);

CREATE TABLE ai_feedback (
  id BIGINT NOT NULL AUTO_INCREMENT,
  message_id BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  rating SMALLINT NOT NULL,
  issue_tag VARCHAR(64) NULL,
  comment_text VARCHAR(500) NULL,
  evaluation_id VARCHAR(80) NULL,
  created_at TIMESTAMP(6) NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT fk_ai_feedback_message FOREIGN KEY (message_id)
    REFERENCES ai_message (id) ON DELETE CASCADE,
  UNIQUE KEY uk_ai_feedback_message_member (message_id, member_id)
);
