-- Keep legacy rows for order history, but expose only the traceable source catalog.
UPDATE pms_product
SET publish_status = 0, new_status = 0, recommand_status = 0
WHERE id < 910000 OR id > 910035;

UPDATE pms_brand
SET show_status = 0
WHERE id < 902001 OR id > 902033;

UPDATE pms_product_category
SET show_status = 0, nav_status = 0
WHERE id < 901001 OR id > 901005;

UPDATE sms_home_new_product
SET recommend_status = 0
WHERE product_id < 910000 OR product_id > 910035;

UPDATE sms_home_recommend_product
SET recommend_status = 0
WHERE product_id < 910000 OR product_id > 910035;

UPDATE sms_home_brand
SET recommend_status = 0
WHERE brand_id < 902001 OR brand_id > 902033;

INSERT INTO sms_home_new_product (id, product_id, product_name, recommend_status, sort)
SELECT 930000 + (id - 910000), id, name, 1, 300 - (id - 910000)
FROM pms_product
WHERE id BETWEEN 910000 AND 910007
ON DUPLICATE KEY UPDATE
    product_id = VALUES(product_id),
    product_name = VALUES(product_name),
    recommend_status = 1,
    sort = VALUES(sort);

INSERT INTO sms_home_recommend_product (id, product_id, product_name, recommend_status, sort)
SELECT 931000 + (id - 910008), id, name, 1, 300 - (id - 910008)
FROM pms_product
WHERE id BETWEEN 910008 AND 910015
ON DUPLICATE KEY UPDATE
    product_id = VALUES(product_id),
    product_name = VALUES(product_name),
    recommend_status = 1,
    sort = VALUES(sort);

INSERT INTO sms_home_brand (id, brand_id, brand_name, recommend_status, sort) VALUES
    (932001, 902005, 'ASUS', 1, 300),
    (932002, 902008, 'Canon', 1, 299),
    (932003, 902017, 'Nike', 1, 298),
    (932004, 902020, 'SAMSUNG', 1, 297),
    (932005, 902004, 'ASICS', 1, 296),
    (932006, 902018, 'Patriot Memory', 1, 295)
ON DUPLICATE KEY UPDATE
    brand_id = VALUES(brand_id),
    brand_name = VALUES(brand_name),
    recommend_status = 1,
    sort = VALUES(sort);
