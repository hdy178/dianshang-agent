ALTER TABLE ec_sms_delivery
    ADD COLUMN provider_message_id VARCHAR(128) NULL AFTER status,
    ADD KEY idx_ec_sms_provider_message (provider, provider_message_id);
