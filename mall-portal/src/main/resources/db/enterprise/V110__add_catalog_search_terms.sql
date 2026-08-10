UPDATE pms_product
SET keywords = CONCAT_WS(' ', keywords,
    CASE product_category_id
        WHEN 901001 THEN '数码 电脑 笔记本 台式机 显示器 相机 耳机 键盘 智能手表 固态硬盘'
        WHEN 901002 THEN '家居 家电 家具 办公椅 台灯 床品 厨房'
        WHEN 901003 THEN '运动 户外 跑鞋 露营 健身 滑雪'
        WHEN 901004 THEN '食品 饮料 咖啡 零食 茶'
        WHEN 901005 THEN '服饰 鞋包 女装 男装 跑鞋'
        ELSE NULL
    END)
WHERE id BETWEEN 910000 AND 910035;
