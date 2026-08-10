-- Early desktop catalog builds used image sequence numbers as product ids.
-- Rebind those rows to the seeded enterprise catalog so checkout remains valid.
UPDATE oms_cart_item cart
JOIN (
    SELECT 1001 legacy_id, 910000 product_id UNION ALL
    SELECT 1002, 910001 UNION ALL SELECT 1003, 910002 UNION ALL SELECT 1004, 910003 UNION ALL
    SELECT 2001, 910004 UNION ALL SELECT 2002, 910005 UNION ALL SELECT 2003, 910006 UNION ALL
    SELECT 2004, 910007 UNION ALL SELECT 3001, 910008 UNION ALL SELECT 3002, 910009 UNION ALL
    SELECT 3003, 910010 UNION ALL SELECT 3004, 910011 UNION ALL SELECT 4001, 910012 UNION ALL
    SELECT 4002, 910013 UNION ALL SELECT 5001, 910023 UNION ALL SELECT 5002, 910019 UNION ALL
    SELECT 6001, 910010 UNION ALL SELECT 6002, 910011
) legacy ON legacy.legacy_id = cart.product_id
JOIN pms_product product ON product.id = legacy.product_id
JOIN pms_sku_stock sku ON sku.product_id = product.id
SET cart.product_id = product.id,
    cart.product_sku_id = sku.id,
    cart.product_sku_code = sku.sku_code,
    cart.product_category_id = product.product_category_id,
    cart.product_name = product.name,
    cart.product_sub_title = product.sub_title,
    cart.product_brand = product.brand_name,
    cart.product_pic = product.pic,
    cart.product_sn = product.product_sn,
    cart.product_attr = sku.sp_data,
    cart.price = product.price,
    cart.modify_date = CURRENT_TIMESTAMP
WHERE cart.delete_status = 0;
