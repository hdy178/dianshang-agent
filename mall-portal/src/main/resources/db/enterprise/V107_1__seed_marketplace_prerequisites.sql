-- V108 imports products into these shops before the repeatable catalog seed runs.
-- Keep the prerequisite rows idempotent; R__seed_enterprise_catalog refreshes the full fixture later.
INSERT INTO ums_member (
    id, member_level_id, username, password, nickname, phone, status, create_time,
    source_type, integration, growth, luckey_count, history_integration
) VALUES
    (900001, 1, 'aurora_owner', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', 'Aurora owner', '13990000001', 1, '2026-08-01 09:00:00', 1, 0, 0, 0, 0),
    (900002, 1, 'home_owner', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', 'Home owner', '13990000002', 1, '2026-08-01 09:00:00', 1, 0, 0, 0, 0),
    (900003, 1, 'living_owner', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', 'Living owner', '13990000003', 1, '2026-08-01 09:00:00', 1, 0, 0, 0, 0),
    (900004, 1, 'fresh_owner', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', 'Fresh owner', '13990000004', 1, '2026-08-01 09:00:00', 1, 0, 0, 0, 0)
ON DUPLICATE KEY UPDATE id = VALUES(id);

INSERT INTO mms_merchant_application (
    id, applicant_member_id, legal_name, company_name, registration_no, contact_phone,
    status, review_note, reviewer_member_id, submitted_at, reviewed_at, version
) VALUES
    (930001, 900001, 'Aurora Digital', 'Aurora Digital Co., Ltd.', '91310000DEMO000001', '13990000001', 'APPROVED', 'CI fixture', 900001, '2026-08-01 09:00:00', '2026-08-01 09:30:00', 1),
    (930002, 900002, 'Orange Home', 'Orange Home Co., Ltd.', '91330000DEMO000002', '13990000002', 'APPROVED', 'CI fixture', 900002, '2026-08-01 09:00:00', '2026-08-01 09:30:00', 1),
    (930003, 900003, 'Cloud Living', 'Cloud Living Co., Ltd.', '91320000DEMO000003', '13990000003', 'APPROVED', 'CI fixture', 900003, '2026-08-01 09:00:00', '2026-08-01 09:30:00', 1),
    (930004, 900004, 'Polar Fresh', 'Polar Fresh Co., Ltd.', '91510000DEMO000004', '13990000004', 'APPROVED', 'CI fixture', 900004, '2026-08-01 09:00:00', '2026-08-01 09:30:00', 1)
ON DUPLICATE KEY UPDATE id = VALUES(id);

INSERT INTO mms_shop (
    id, owner_member_id, merchant_application_id, name, shop_code, logo_url, banner_url,
    description, status, customer_service_status, rating, version, created_at, updated_at
) VALUES
    (920001, 900001, 930001, 'Aurora Digital', 'AURORA-DIGITAL', '/local/products/1001.jpg', '/local/products/1002.jpg', 'Digital products', 'ACTIVE', 'ONLINE', 4.96, 1, '2026-08-01 10:00:00', '2026-08-01 10:00:00'),
    (920002, 900002, 930002, 'Orange Home', 'ORANGE-HOME', '/local/products/2001.jpg', '/local/products/2002.jpg', 'Home products', 'ACTIVE', 'ONLINE', 4.93, 1, '2026-08-01 10:00:00', '2026-08-01 10:00:00'),
    (920003, 900003, 930003, 'Cloud Living', 'CLOUD-LIVING', '/local/products/3001.jpg', '/local/products/3002.jpg', 'Living products', 'ACTIVE', 'ONLINE', 4.91, 1, '2026-08-01 10:00:00', '2026-08-01 10:00:00'),
    (920004, 900004, 930004, 'Polar Fresh', 'POLAR-FRESH', '/local/products/1.jpg', '/local/products/2.jpg', 'Fresh products', 'ACTIVE', 'ONLINE', 4.95, 1, '2026-08-01 10:00:00', '2026-08-01 10:00:00')
ON DUPLICATE KEY UPDATE id = VALUES(id);
