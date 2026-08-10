INSERT INTO ums_member (
    id, member_level_id, username, password, nickname, phone, status, create_time,
    icon, gender, city, job, personalized_signature, source_type, integration, growth,
    luckey_count, history_integration
) VALUES
    (900001, 1, 'aurora_owner', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '极光数码店主', '13990000001', 1, '2026-08-01 09:00:00', '/local/products/1001.jpg', 0, '上海', '商家', '认真做好每一件商品', 1, 0, 0, 0, 0),
    (900002, 1, 'home_owner', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '新橙家电店主', '13990000002', 1, '2026-08-01 09:00:00', '/local/products/2001.jpg', 0, '杭州', '商家', '可靠家电与到家服务', 1, 0, 0, 0, 0),
    (900003, 1, 'living_owner', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '云岚生活店主', '13990000003', 1, '2026-08-01 09:00:00', '/local/products/3001.jpg', 0, '苏州', '商家', '让日常生活更轻松', 1, 0, 0, 0, 0),
    (900004, 1, 'fresh_owner', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '极昼食品店主', '13990000004', 1, '2026-08-01 09:00:00', '/local/products/1.jpg', 0, '成都', '商家', '透明产地与稳定履约', 1, 0, 0, 0, 0),
    (900011, 1, 'aurora_cs_1', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '极光客服小周', '13990000011', 1, '2026-08-01 09:10:00', NULL, 0, '上海', '客服', '数码售前客服', 1, 0, 0, 0, 0),
    (900012, 1, 'aurora_cs_2', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '极光客服小林', '13990000012', 1, '2026-08-01 09:10:00', NULL, 0, '上海', '客服', '数码售后客服', 1, 0, 0, 0, 0),
    (900013, 1, 'home_cs_1', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '新橙客服小叶', '13990000013', 1, '2026-08-01 09:10:00', NULL, 0, '杭州', '客服', '家电售前客服', 1, 0, 0, 0, 0),
    (900014, 1, 'home_cs_2', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '新橙客服小吴', '13990000014', 1, '2026-08-01 09:10:00', NULL, 0, '杭州', '客服', '家电售后客服', 1, 0, 0, 0, 0),
    (900015, 1, 'living_cs_1', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '云岚客服小陈', '13990000015', 1, '2026-08-01 09:10:00', NULL, 0, '苏州', '客服', '生活用品客服', 1, 0, 0, 0, 0),
    (900016, 1, 'living_cs_2', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '云岚客服小方', '13990000016', 1, '2026-08-01 09:10:00', NULL, 0, '苏州', '客服', '家居售后客服', 1, 0, 0, 0, 0),
    (900017, 1, 'fresh_cs_1', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '极昼客服小孟', '13990000017', 1, '2026-08-01 09:10:00', NULL, 0, '成都', '客服', '食品订单客服', 1, 0, 0, 0, 0),
    (900018, 1, 'fresh_cs_2', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '极昼客服小唐', '13990000018', 1, '2026-08-01 09:10:00', NULL, 0, '成都', '客服', '食品售后客服', 1, 0, 0, 0, 0),
    (900020, 1, 'enterprise_buyer', '$2a$10$NZ5o7r2E.ayT2ZoxgjlI.eJ6OEYqjH7INR/F.mXDbjZJi9HF0YCVG', '企业演示买家', '13990000020', 1, '2026-08-01 10:00:00', NULL, 0, '北京', '采购经理', '跨店采购演示账号', 1, 2000, 500, 0, 2000)
ON DUPLICATE KEY UPDATE
    nickname = VALUES(nickname), status = VALUES(status), job = VALUES(job),
    personalized_signature = VALUES(personalized_signature);

INSERT INTO mms_merchant_application (
    id, applicant_member_id, legal_name, company_name, registration_no, contact_phone,
    status, review_note, reviewer_member_id, submitted_at, reviewed_at, version
) VALUES
    (930001, 900001, '林极', '上海极光数码有限公司', '91310000DEMO000001', '13990000001', 'APPROVED', '演示商家审核通过', 900001, '2026-08-01 09:00:00', '2026-08-01 09:30:00', 1),
    (930002, 900002, '叶橙', '杭州新橙家电有限公司', '91330000DEMO000002', '13990000002', 'APPROVED', '演示商家审核通过', 900002, '2026-08-01 09:00:00', '2026-08-01 09:30:00', 1),
    (930003, 900003, '陈岚', '苏州云岚生活有限公司', '91320000DEMO000003', '13990000003', 'APPROVED', '演示商家审核通过', 900003, '2026-08-01 09:00:00', '2026-08-01 09:30:00', 1),
    (930004, 900004, '唐昼', '成都极昼食品有限公司', '91510000DEMO000004', '13990000004', 'APPROVED', '演示商家审核通过', 900004, '2026-08-01 09:00:00', '2026-08-01 09:30:00', 1)
ON DUPLICATE KEY UPDATE status = VALUES(status), review_note = VALUES(review_note), version = VALUES(version);

INSERT INTO mms_shop (
    id, owner_member_id, merchant_application_id, name, shop_code, logo_url, banner_url,
    description, status, customer_service_status, rating, version, created_at, updated_at
) VALUES
    (920001, 900001, 930001, '极光数码旗舰店', 'AURORA-DIGITAL', '/local/products/1001.jpg', '/local/products/1002.jpg', '电脑、手机、办公与智能设备', 'ACTIVE', 'ONLINE', 4.96, 1, '2026-08-01 10:00:00', '2026-08-01 10:00:00'),
    (920002, 900002, 930002, '新橙家电旗舰店', 'ORANGE-HOME', '/local/products/2001.jpg', '/local/products/2002.jpg', '家电、厨电与送装一体服务', 'ACTIVE', 'ONLINE', 4.93, 1, '2026-08-01 10:00:00', '2026-08-01 10:00:00'),
    (920003, 900003, 930003, '云岚品质生活馆', 'CLOUD-LIVING', '/local/products/3001.jpg', '/local/products/3002.jpg', '家居、服饰与户外好物', 'ACTIVE', 'ONLINE', 4.91, 1, '2026-08-01 10:00:00', '2026-08-01 10:00:00'),
    (920004, 900004, 930004, '极昼食品生鲜店', 'POLAR-FRESH', '/local/products/1.jpg', '/local/products/2.jpg', '产地透明的食品与生鲜', 'ACTIVE', 'ONLINE', 4.95, 1, '2026-08-01 10:00:00', '2026-08-01 10:00:00')
ON DUPLICATE KEY UPDATE
    name = VALUES(name), logo_url = VALUES(logo_url), banner_url = VALUES(banner_url),
    description = VALUES(description), status = VALUES(status), rating = VALUES(rating);

INSERT INTO mms_shop_staff (id, shop_id, member_id, role, display_name, status, max_conversations) VALUES
    (940001, 920001, 900001, 'OWNER', '极光店主', 'ENABLED', 8),
    (940011, 920001, 900011, 'CUSTOMER_SERVICE', '极光客服小周', 'ENABLED', 8),
    (940012, 920001, 900012, 'CUSTOMER_SERVICE', '极光客服小林', 'ENABLED', 8),
    (940002, 920002, 900002, 'OWNER', '新橙店主', 'ENABLED', 8),
    (940013, 920002, 900013, 'CUSTOMER_SERVICE', '新橙客服小叶', 'ENABLED', 8),
    (940014, 920002, 900014, 'CUSTOMER_SERVICE', '新橙客服小吴', 'ENABLED', 8),
    (940003, 920003, 900003, 'OWNER', '云岚店主', 'ENABLED', 8),
    (940015, 920003, 900015, 'CUSTOMER_SERVICE', '云岚客服小陈', 'ENABLED', 8),
    (940016, 920003, 900016, 'CUSTOMER_SERVICE', '云岚客服小方', 'ENABLED', 8),
    (940004, 920004, 900004, 'OWNER', '极昼店主', 'ENABLED', 8),
    (940017, 920004, 900017, 'CUSTOMER_SERVICE', '极昼客服小孟', 'ENABLED', 8),
    (940018, 920004, 900018, 'CUSTOMER_SERVICE', '极昼客服小唐', 'ENABLED', 8)
ON DUPLICATE KEY UPDATE
    role = VALUES(role), display_name = VALUES(display_name), status = VALUES(status),
    max_conversations = VALUES(max_conversations);

INSERT INTO pms_brand (
    id, name, first_letter, sort, factory_status, show_status, product_count,
    product_comment_count, logo, big_pic, brand_story
) VALUES
    (900001, '光域', 'G', 100, 1, 1, 12, 3260, '/local/products/1001.jpg', '/local/products/1002.jpg', '面向工作与创造场景的原创数码品牌。'),
    (900002, '新橙', 'X', 99, 1, 1, 8, 2180, '/local/products/2001.jpg', '/local/products/2002.jpg', '提供可靠家电与透明售后服务。'),
    (900003, '云岚', 'Y', 98, 1, 1, 10, 1650, '/local/products/3001.jpg', '/local/products/3002.jpg', '专注舒适、耐用的日常生活用品。'),
    (900004, '极昼', 'J', 97, 1, 1, 6, 980, '/local/products/1.jpg', '/local/products/2.jpg', '从产地到餐桌的可追溯食品品牌。')
ON DUPLICATE KEY UPDATE
    name = VALUES(name), show_status = VALUES(show_status), product_count = VALUES(product_count),
    logo = VALUES(logo), big_pic = VALUES(big_pic), brand_story = VALUES(brand_story);

INSERT INTO pms_product_category (
    id, parent_id, name, level, product_count, product_unit, nav_status, show_status,
    sort, icon, keywords, description
) VALUES
    (900001, 2, '电脑整机', 1, 8, '台', 1, 1, 100, '/local/products/1001.jpg', '电脑 笔记本 台式机', '办公、学习和创作电脑'),
    (900002, 2, '办公设备', 1, 4, '件', 1, 1, 99, '/local/products/1004.jpg', '显示器 打印机 办公', '高效桌面办公设备'),
    (900003, 0, '运动户外', 0, 3, '件', 1, 1, 80, '/local/products/3003.jpg', '运动 户外', '运动与户外装备'),
    (900004, 900003, '运动装备', 1, 3, '件', 1, 1, 80, '/local/products/3004.jpg', '跑步 露营 骑行', '日常运动装备'),
    (900005, 0, '食品生鲜', 0, 6, '件', 1, 1, 79, '/local/products/1.jpg', '食品 生鲜', '可追溯食品生鲜'),
    (900006, 900005, '粮油零食', 1, 6, '件', 1, 1, 79, '/local/products/2.jpg', '粮油 坚果 咖啡', '家庭常备食品')
ON DUPLICATE KEY UPDATE
    name = VALUES(name), product_count = VALUES(product_count), nav_status = VALUES(nav_status),
    show_status = VALUES(show_status), icon = VALUES(icon), keywords = VALUES(keywords), description = VALUES(description);

INSERT INTO pms_product (
    id, brand_id, product_category_id, name, pic, product_sn, delete_status,
    publish_status, new_status, recommand_status, verify_status, sort, sale, price,
    promotion_price, gift_growth, gift_point, sub_title, description, original_price,
    stock, low_stock, unit, weight, preview_status, service_ids, keywords, note,
    album_pics, detail_title, detail_desc, detail_html, detail_mobile_html,
    promotion_type, brand_name, product_category_name
) VALUES
    (910000,900001,900001,'光域 Horizon Pro 14 英寸轻薄本','/local/products/1001.jpg','ENT-910000',0,1,1,1,1,100,1680,6999.00,6599.00,66,66,'2.8K 高刷屏，32GB 内存，1TB 固态硬盘','适合研发、设计与移动办公的高性能轻薄本。',7499.00,120,10,'台',1450.00,0,'1,2,3','电脑 笔记本 轻薄本 办公','企业种子商品','/local/products/1001.jpg','高性能移动工作站','三年核心部件保修','<p>高性能移动工作站，支持七天无理由退货。</p>','<p>高性能移动工作站</p>',1,'光域','电脑整机'),
    (910001,900001,900001,'光域 Horizon Air 13 便携本','/local/products/1002.jpg','ENT-910001',0,1,1,1,1,99,1320,4999.00,4699.00,47,47,'长续航轻量机身，16GB+1TB','适合差旅和校园场景的便携电脑。',5299.00,160,12,'台',1180.00,0,'1,2,3','电脑 便携本 学生','企业种子商品','/local/products/1002.jpg','全天候便携电脑','轻薄机身与长续航','<p>轻薄机身，日常办公续航充足。</p>','<p>轻薄长续航</p>',1,'光域','电脑整机'),
    (910002,900001,900001,'光域 Horizon Studio 16 创作本','/local/products/1003.jpg','ENT-910002',0,1,1,1,1,98,890,8999.00,8499.00,84,84,'专业色域屏，独立显卡','面向视频、三维和工程创作场景。',9499.00,80,8,'台',2100.00,0,'1,2,3','电脑 创作本 设计','企业种子商品','/local/products/1003.jpg','大屏创作电脑','高色准与持续性能','<p>高色准大屏和稳定性能释放。</p>','<p>专业创作大屏</p>',1,'光域','电脑整机'),
    (910003,900001,900001,'光域 Horizon Mini 迷你主机','/local/products/1004.jpg','ENT-910003',0,1,1,1,1,97,760,3599.00,3399.00,33,33,'小体积桌面主机，双屏输出','适合企业批量部署的低噪音主机。',3899.00,200,20,'台',680.00,0,'1,2,3','电脑 迷你主机 办公','企业种子商品','/local/products/1004.jpg','紧凑桌面主机','双屏与丰富接口','<p>紧凑机身，支持双屏办公。</p>','<p>紧凑双屏主机</p>',1,'光域','电脑整机'),
    (910004,900001,900001,'光域 Horizon Tower 游戏台式机','/local/products/2001.jpg','ENT-910004',0,1,0,1,1,96,640,7999.00,7599.00,75,75,'高性能显卡，侧透散热机箱','面向高帧游戏和内容创作。',8399.00,70,8,'台',8500.00,0,'1,2,3','电脑 台式机 游戏','企业种子商品','/local/products/2001.jpg','高性能桌面平台','稳定散热与扩展空间','<p>标准部件，便于后续扩展。</p>','<p>高性能游戏主机</p>',1,'光域','电脑整机'),
    (910005,900001,900001,'光域 Horizon Office 商用台式机','/local/products/2002.jpg','ENT-910005',0,1,0,1,1,95,580,4299.00,3999.00,39,39,'三年上门服务，预装正版系统','企业办公和门店收银稳定选择。',4599.00,180,15,'台',6200.00,0,'1,2,3','电脑 商用 台式机','企业种子商品','/local/products/2002.jpg','稳定商用电脑','企业批量采购支持','<p>支持企业批量采购和资产编号。</p>','<p>稳定商用台式机</p>',1,'光域','电脑整机'),
    (910006,900001,900001,'光域 Horizon Flex 二合一电脑','/local/products/2003.jpg','ENT-910006',0,1,1,1,1,94,430,6299.00,5999.00,59,59,'触控翻转屏，手写笔套装','会议演示、手写记录和轻办公。',6699.00,90,8,'台',1320.00,0,'1,2,3','电脑 二合一 触控','企业种子商品','/local/products/2003.jpg','灵活二合一形态','触控与手写输入','<p>支持帐篷、平板和笔记本形态。</p>','<p>触控二合一电脑</p>',1,'光域','电脑整机'),
    (910007,900001,900001,'光域 Horizon EDU 学习本','/local/products/2004.jpg','ENT-910007',0,1,0,1,1,93,920,3299.00,3099.00,30,30,'护眼屏与家长管理功能','适合在线课程和基础学习。',3499.00,220,20,'台',1380.00,0,'1,2,3','电脑 学习本 学生','企业种子商品','/local/products/2004.jpg','安心学习电脑','护眼与耐用设计','<p>通过耐用性测试，支持家长管理。</p>','<p>安心学习本</p>',1,'光域','电脑整机'),
    (910008,900001,900002,'光域 View 27 4K 显示器','/local/products/3001.jpg','ENT-910008',0,1,1,1,1,92,1100,1999.00,1799.00,17,17,'4K IPS，USB-C 一线连接','适合设计、办公和多任务桌面。',2199.00,260,25,'台',5900.00,0,'1,2,3','显示器 4K USB-C','企业种子商品','/local/products/3001.jpg','清晰专业显示','出厂色彩校准','<p>4K 分辨率和 USB-C 反向供电。</p>','<p>4K 专业显示器</p>',1,'光域','办公设备'),
    (910009,900001,900002,'光域 View 24 商务显示器','/local/products/3002.jpg','ENT-910009',0,1,0,1,1,91,960,899.00,799.00,7,7,'低蓝光，升降旋转支架','高性价比企业办公显示器。',999.00,340,30,'台',4200.00,0,'1,2,3','显示器 商务 护眼','企业种子商品','/local/products/3002.jpg','舒适商务显示','人体工学支架','<p>支持升降、旋转和壁挂。</p>','<p>商务护眼显示器</p>',1,'光域','办公设备'),
    (910010,900001,900002,'光域 Print M200 双面打印机','/local/products/3003.jpg','ENT-910010',0,1,0,1,1,90,520,1299.00,1199.00,11,11,'自动双面，网络打印','适合小型团队的黑白激光打印机。',1399.00,150,15,'台',7400.00,0,'1,2,3','打印机 双面 网络','企业种子商品','/local/products/3003.jpg','高效团队打印','低成本耗材方案','<p>支持有线和无线网络打印。</p>','<p>自动双面打印机</p>',1,'光域','办公设备'),
    (910011,900001,900002,'光域 Meet 4K 会议摄像头','/local/products/3004.jpg','ENT-910011',0,1,1,1,1,89,740,699.00,629.00,6,6,'4K 画质，双麦克风降噪','远程会议和直播通用摄像头。',759.00,300,25,'件',260.00,0,'1,2,3','摄像头 会议 4K','企业种子商品','/local/products/3004.jpg','清晰远程协作','自动取景与隐私盖','<p>免驱连接，支持主流会议软件。</p>','<p>4K 会议摄像头</p>',1,'光域','办公设备'),
    (910012,900002,35,'新橙 Vision 65 英寸 MiniLED 电视','/local/products/1.jpg','ENT-910012',0,1,1,1,1,88,860,5999.00,5499.00,54,54,'高分区背光，影院级音画','客厅娱乐与游戏大屏。',6499.00,85,8,'台',23000.00,0,'1,2,3','电视 MiniLED 65英寸','企业种子商品','/local/products/1.jpg','沉浸客厅大屏','送装一体服务','<p>支持高刷新率和主流 HDR 格式。</p>','<p>MiniLED 大屏电视</p>',1,'新橙','电视'),
    (910013,900002,35,'新橙 Vision 55 英寸 4K 电视','/local/products/2.jpg','ENT-910013',0,1,0,1,1,87,1180,2999.00,2699.00,26,26,'全面屏设计，语音控制','适合中小客厅的智能电视。',3299.00,120,10,'台',16000.00,0,'1,2,3','电视 4K 55英寸','企业种子商品','/local/products/2.jpg','智能 4K 电视','安装服务可预约','<p>丰富影音资源与低延迟模式。</p>','<p>4K 智能电视</p>',1,'新橙','电视'),
    (910014,900002,36,'新橙 Breeze 1.5 匹新风空调','/local/products/3.jpg','ENT-910014',0,1,1,1,1,86,990,3299.00,3099.00,30,30,'一级能效，柔风与新风模式','卧室静音新风空调。',3599.00,140,12,'套',33000.00,0,'1,2,3','空调 新风 一级能效','企业种子商品','/local/products/3.jpg','舒适节能新风','标准安装透明计价','<p>支持远程控制和用电统计。</p>','<p>一级能效新风空调</p>',1,'新橙','空调'),
    (910015,900002,36,'新橙 Breeze 3 匹立式空调','/local/products/4.jpg','ENT-910015',0,1,0,1,1,85,610,6299.00,5899.00,58,58,'大风量快速冷暖','适合大客厅和开放空间。',6699.00,70,7,'套',52000.00,0,'1,2,3','空调 立式 3匹','企业种子商品','/local/products/4.jpg','大空间快速冷暖','预约送装一体','<p>大风量循环，支持智能温控。</p>','<p>大空间立式空调</p>',1,'新橙','空调'),
    (910016,900002,37,'新橙 Clean 10kg 洗烘一体机','/local/products/5.jpg','ENT-910016',0,1,1,1,1,84,780,3599.00,3299.00,32,32,'智能投放，低温烘干','家庭日常洗烘一体解决方案。',3899.00,100,10,'台',68000.00,0,'1,2,3','洗衣机 洗烘 10kg','企业种子商品','/local/products/5.jpg','省心洗烘一体','送装与旧机回收','<p>多种洗护程序，支持远程预约。</p>','<p>10kg 洗烘一体机</p>',1,'新橙','洗衣机'),
    (910017,900002,38,'新橙 Fresh 520L 十字门冰箱','/local/products/6.jpg','ENT-910017',0,1,1,1,1,83,690,4299.00,3999.00,39,39,'双循环保鲜，超薄嵌入','大容量家庭分区储鲜。',4599.00,95,9,'台',91000.00,0,'1,2,3','冰箱 十字门 520L','企业种子商品','/local/products/6.jpg','大容量分区保鲜','送装入户服务','<p>独立双循环，减少食材串味。</p>','<p>十字门大冰箱</p>',1,'新橙','冰箱'),
    (910018,900002,39,'新橙 Chef 侧吸油烟机套装','/local/products/7.jpg','ENT-910018',0,1,0,1,1,82,560,2699.00,2499.00,24,24,'挥手控制，烟灶联动','油烟机与燃气灶组合套装。',2899.00,130,12,'套',38000.00,0,'1,2,3','烟机 灶具 套装','企业种子商品','/local/products/7.jpg','高效净烟厨房','专业安装服务','<p>大吸力和自动延时净烟。</p>','<p>烟灶联动套装</p>',1,'新橙','厨卫大电'),
    (910019,900002,40,'新橙 Steam 26L 蒸烤一体机','/local/products/8.jpg','ENT-910019',0,1,0,1,1,81,460,1999.00,1799.00,17,17,'蒸烤炸多功能，智能菜单','紧凑厨房多功能烹饪设备。',2199.00,160,15,'台',12500.00,0,'1,2,3','蒸烤箱 厨房 小家电','企业种子商品','/local/products/8.jpg','一机多用烹饪','食品级内胆','<p>多段温控和一键清洁。</p>','<p>蒸烤一体机</p>',1,'新橙','厨房小电'),
    (910020,900003,43,'云岚 Flow 恒温花洒套装','/local/products/9.jpg','ENT-910020',0,1,1,1,1,80,820,899.00,799.00,7,7,'恒温防烫，多模式出水','适合家庭升级的恒温淋浴套装。',999.00,240,20,'套',5200.00,0,'1,2,3','花洒 恒温 卫浴','企业种子商品','/local/products/9.jpg','舒适恒温淋浴','五年主体质保','<p>防烫设计与易清洁硅胶出水孔。</p>','<p>恒温花洒套装</p>',1,'云岚','厨房卫浴'),
    (910021,900003,44,'云岚 Halo 全屋吸顶灯套装','/local/products/10.jpg','ENT-910021',0,1,0,1,1,79,730,1299.00,1099.00,10,10,'无频闪调光，四室一厅组合','现代家庭全屋照明套装。',1499.00,180,15,'套',9200.00,0,'1,2,3','灯具 吸顶灯 全屋','企业种子商品','/local/products/10.jpg','柔和全屋照明','支持上门安装','<p>多档色温与亮度记忆。</p>','<p>全屋吸顶灯套装</p>',1,'云岚','灯饰照明'),
    (910022,900003,45,'云岚 Craft 120 件工具箱','/local/products/11.jpg','ENT-910022',0,1,0,1,1,78,1260,399.00,359.00,3,3,'家庭维修常用工具组合','收纳清晰的家庭工具套装。',459.00,420,35,'套',5600.00,0,'1,2,3','工具箱 家用 五金','企业种子商品','/local/products/11.jpg','家庭维修工具箱','耐用合金工具','<p>包含棘轮、螺丝批和常用测量工具。</p>','<p>120 件家庭工具箱</p>',1,'云岚','五金工具'),
    (910023,900003,41,'云岚 AirCare 空气净化器','/local/products/12.jpg','ENT-910023',0,1,1,1,1,77,670,1599.00,1399.00,13,13,'甲醛颗粒物双效过滤','卧室和客厅空气净化。',1799.00,210,18,'台',7200.00,0,'1,2,3','空气净化器 除甲醛','企业种子商品','/local/products/12.jpg','安心呼吸环境','滤芯寿命可视化','<p>低噪睡眠模式和空气质量显示。</p>','<p>双效空气净化器</p>',1,'云岚','生活电器'),
    (910024,900003,42,'云岚 Pulse 筋膜按摩仪','/local/products/1001.jpg','ENT-910024',0,1,0,1,1,76,910,499.00,429.00,4,4,'静音无刷电机，六档力度','运动放松与久坐舒缓。',559.00,380,30,'件',860.00,0,'1,2,3','按摩仪 筋膜枪 健康','企业种子商品','/local/products/1001.jpg','深层运动放松','多款按摩头','<p>轻量机身，支持长续航。</p>','<p>静音筋膜按摩仪</p>',1,'云岚','个护健康'),
    (910025,900003,7,'云岚 Shield 三合一冲锋衣','/local/products/1002.jpg','ENT-910025',0,1,1,1,1,75,1080,899.00,799.00,7,7,'防风防水，可拆卸内胆','通勤与轻户外多季节穿着。',999.00,300,25,'件',980.00,0,'1,2,3','冲锋衣 户外 防水','企业种子商品','/local/products/1002.jpg','全天候户外外套','防泼水耐磨面料','<p>三合一结构，适应多种天气。</p>','<p>三合一冲锋衣</p>',1,'云岚','外套'),
    (910026,900003,8,'云岚 Cotton 纯棉基础 T 恤','/local/products/1003.jpg','ENT-910026',0,1,0,1,1,74,1850,99.00,79.00,0,0,'精梳棉，宽松版型','日常通勤基础款短袖。',129.00,800,60,'件',230.00,0,'1,2,3','T恤 纯棉 基础款','企业种子商品','/local/products/1003.jpg','舒适纯棉基础款','多色多尺码','<p>柔软透气，支持机洗。</p>','<p>纯棉基础 T 恤</p>',1,'云岚','T恤'),
    (910027,900003,9,'云岚 Motion 弹力休闲裤','/local/products/1004.jpg','ENT-910027',0,1,0,1,1,73,1420,229.00,199.00,1,1,'四向弹力，通勤剪裁','通勤与旅行都舒适的休闲裤。',269.00,520,45,'件',410.00,0,'1,2,3','休闲裤 弹力 通勤','企业种子商品','/local/products/1004.jpg','自在弹力休闲裤','耐皱易打理','<p>四向弹力面料，久坐不紧绷。</p>','<p>弹力通勤休闲裤</p>',1,'云岚','休闲裤'),
    (910028,900003,900004,'云岚 Trail 缓震跑鞋','/local/products/2001.jpg','ENT-910028',0,1,1,1,1,72,980,499.00,439.00,4,4,'轻量缓震，耐磨大底','城市慢跑和日常步行。',559.00,420,35,'双',620.00,0,'1,2,3','跑鞋 缓震 运动','企业种子商品','/local/products/2001.jpg','轻盈稳定跑步体验','多密度缓震中底','<p>稳定包裹和透气鞋面。</p>','<p>轻量缓震跑鞋</p>',1,'云岚','运动装备'),
    (910029,900003,900004,'云岚 Camp 自动帐篷','/local/products/2002.jpg','ENT-910029',0,1,0,1,1,71,620,699.00,629.00,6,6,'四人空间，快速开合','家庭公园和轻露营使用。',759.00,230,20,'顶',4800.00,0,'1,2,3','帐篷 露营 自动','企业种子商品','/local/products/2002.jpg','轻松搭建露营空间','防泼水外帐','<p>液压支架快速开合，配收纳袋。</p>','<p>四人自动帐篷</p>',1,'云岚','运动装备'),
    (910030,900003,900004,'云岚 Ride 城市骑行头盔','/local/products/2003.jpg','ENT-910030',0,1,0,1,1,70,760,259.00,229.00,2,2,'一体成型，磁吸扣具','通勤与休闲骑行防护。',299.00,360,30,'件',310.00,0,'1,2,3','头盔 骑行 城市','企业种子商品','/local/products/2003.jpg','可靠骑行防护','多孔通风系统','<p>可调节头围，配可拆洗衬垫。</p>','<p>城市骑行头盔</p>',1,'云岚','运动装备'),
    (910031,900004,900006,'极昼 原香大米 5kg','/local/products/2004.jpg','ENT-910031',0,1,1,1,1,69,2320,89.00,79.00,0,0,'当季新米，产地可追溯','家庭日常主食大米。',99.00,1000,80,'袋',5000.00,0,'1,2,3','大米 新米 5kg','企业种子商品','/local/products/2004.jpg','当季产地新米','真空锁鲜包装','<p>批次和产地信息可追溯。</p>','<p>原香大米 5kg</p>',1,'极昼','粮油零食'),
    (910032,900004,900006,'极昼 每日坚果 30 袋','/local/products/3001.jpg','ENT-910032',0,1,1,1,1,68,1960,119.00,99.00,0,0,'独立小包装，六种果仁果干','办公室和家庭每日营养补充。',139.00,780,60,'盒',750.00,0,'1,2,3','坚果 每日坚果 零食','企业种子商品','/local/products/3001.jpg','每日独立营养包','低温烘焙坚果','<p>每日一袋，配料信息透明。</p>','<p>每日坚果 30 袋</p>',1,'极昼','粮油零食'),
    (910033,900004,900006,'极昼 山野挂耳咖啡 20 包','/local/products/3002.jpg','ENT-910033',0,1,0,1,1,67,1240,99.00,89.00,0,0,'中度烘焙，坚果巧克力风味','便捷手冲挂耳咖啡。',119.00,650,50,'盒',240.00,0,'1,2,3','咖啡 挂耳 中度烘焙','企业种子商品','/local/products/3002.jpg','随时冲一杯好咖啡','独立充氮包装','<p>建议水温 90 摄氏度分段冲泡。</p>','<p>挂耳咖啡 20 包</p>',1,'极昼','粮油零食'),
    (910034,900004,900006,'极昼 冷榨花生油 5L','/local/products/3003.jpg','ENT-910034',0,1,0,1,1,66,880,139.00,129.00,1,1,'物理压榨，浓郁花生香','家庭煎炒烹炸食用油。',159.00,540,45,'桶',5000.00,0,'1,2,3','花生油 冷榨 食用油','企业种子商品','/local/products/3003.jpg','自然花生香气','批次质检可查询','<p>物理压榨工艺，密封避光保存。</p>','<p>冷榨花生油 5L</p>',1,'极昼','粮油零食'),
    (910035,900004,900006,'极昼 全麦吐司 600g','/local/products/3004.jpg','ENT-910035',0,1,1,1,1,65,1680,29.90,25.90,0,0,'高含量全麦粉，短保新鲜','早餐和轻食搭配面包。',35.90,360,30,'袋',600.00,0,'1,2,3','吐司 全麦 早餐','企业种子商品','/local/products/3004.jpg','新鲜短保全麦吐司','每日排产发货','<p>开封后请密封并尽快食用。</p>','<p>全麦吐司 600g</p>',1,'极昼','粮油零食')
ON DUPLICATE KEY UPDATE
    brand_id = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.brand_id, VALUES(brand_id)),
    product_category_id = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.product_category_id, VALUES(product_category_id)),
    name = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.name, VALUES(name)),
    pic = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.pic, VALUES(pic)),
    product_sn = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.product_sn, VALUES(product_sn)),
    delete_status = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.delete_status, VALUES(delete_status)),
    publish_status = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.publish_status, VALUES(publish_status)),
    new_status = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.new_status, VALUES(new_status)),
    recommand_status = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.recommand_status, VALUES(recommand_status)),
    verify_status = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.verify_status, VALUES(verify_status)),
    sort = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.sort, VALUES(sort)),
    sale = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.sale, VALUES(sale)),
    price = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.price, VALUES(price)),
    promotion_price = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.promotion_price, VALUES(promotion_price)),
    sub_title = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.sub_title, VALUES(sub_title)),
    description = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.description, VALUES(description)),
    original_price = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.original_price, VALUES(original_price)),
    stock = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.stock, VALUES(stock)),
    low_stock = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.low_stock, VALUES(low_stock)),
    service_ids = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.service_ids, VALUES(service_ids)),
    keywords = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.keywords, VALUES(keywords)),
    album_pics = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.album_pics, VALUES(album_pics)),
    detail_title = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.detail_title, VALUES(detail_title)),
    detail_desc = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.detail_desc, VALUES(detail_desc)),
    detail_html = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.detail_html, VALUES(detail_html)),
    detail_mobile_html = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.detail_mobile_html, VALUES(detail_mobile_html)),
    promotion_type = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.promotion_type, VALUES(promotion_type)),
    brand_name = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.brand_name, VALUES(brand_name)),
    product_category_name = IF(pms_product.id BETWEEN 910000 AND 910035, pms_product.product_category_name, VALUES(product_category_name));

INSERT INTO pms_sku_stock (
    id, product_id, sku_code, price, stock, low_stock, pic, sale, promotion_price,
    lock_stock, sp_data
)
SELECT
    product.id + 1000,
    product.id,
    CONCAT('SKU-', product.product_sn, '-STD'),
    product.price,
    product.stock,
    product.low_stock,
    product.pic,
    product.sale,
    product.promotion_price,
    0,
    '[{"key":"规格","value":"标准版"}]'
FROM pms_product product
WHERE product.id BETWEEN 910000 AND 910035
ON DUPLICATE KEY UPDATE
    product_id = VALUES(product_id), sku_code = VALUES(sku_code), price = VALUES(price),
    stock = VALUES(stock), low_stock = VALUES(low_stock), pic = VALUES(pic),
    sale = VALUES(sale), promotion_price = VALUES(promotion_price), lock_stock = VALUES(lock_stock),
    sp_data = VALUES(sp_data);

INSERT INTO mms_product_ownership (
    product_id, shop_id, merchant_sku, listing_status, created_at, updated_at
)
SELECT
    product.id,
    CASE
        WHEN product.id BETWEEN 910000 AND 910011 THEN 920001
        WHEN product.id BETWEEN 910012 AND 910025 THEN 920003
        WHEN product.id BETWEEN 910026 AND 910031 THEN 920004
        ELSE 920003
    END,
    product.product_sn,
    'PUBLISHED',
    '2026-08-01 12:00:00',
    '2026-08-01 12:00:00'
FROM pms_product product
WHERE product.id BETWEEN 910000 AND 910035
ON DUPLICATE KEY UPDATE
    shop_id = VALUES(shop_id), merchant_sku = VALUES(merchant_sku),
    listing_status = VALUES(listing_status), updated_at = VALUES(updated_at);

INSERT INTO mms_inventory_ledger (
    id, shop_id, product_id, sku_id, change_type, quantity_delta, quantity_after,
    reference_type, reference_id, idempotency_key, created_at
)
SELECT
    product.id + 2000,
    ownership.shop_id,
    product.id,
    product.id + 1000,
    'INITIAL',
    product.stock,
    product.stock,
    'SEED',
    product.product_sn,
    CONCAT('seed-inventory-', product.id),
    '2026-08-01 12:10:00'
FROM pms_product product
JOIN mms_product_ownership ownership ON ownership.product_id = product.id
WHERE product.id BETWEEN 910000 AND 910035
ON DUPLICATE KEY UPDATE
    quantity_after = VALUES(quantity_after), reference_id = VALUES(reference_id);

INSERT INTO ums_member_receive_address (
    id, member_id, name, phone_number, default_status, post_code, province, city,
    region, detail_address
) VALUES
    (950001, 900020, '企业演示买家', '13990000020', 1, '100000', '北京市', '北京市', '朝阳区', '创新路 88 号 8 层')
ON DUPLICATE KEY UPDATE
    member_id = VALUES(member_id), name = VALUES(name), phone_number = VALUES(phone_number),
    default_status = VALUES(default_status), province = VALUES(province), city = VALUES(city),
    region = VALUES(region), detail_address = VALUES(detail_address);

INSERT INTO sms_coupon (
    id, type, name, platform, count, amount, per_limit, min_point, start_time,
    end_time, use_type, note, publish_count, use_count, receive_count, enable_time,
    code, member_level
) VALUES
    (960001, 0, '企业商城满 500 减 50', 2, 10000, 50.00, 3, 500.00, '2026-01-01 00:00:00', '2030-12-31 23:59:59', 0, '全平台演示优惠券', 10000, 0, 1, '2026-01-01 00:00:00', 'ENTERPRISE50', 0),
    (960002, 0, '新用户满 100 减 20', 0, 10000, 20.00, 1, 100.00, '2026-01-01 00:00:00', '2030-12-31 23:59:59', 0, '新用户演示优惠券', 10000, 0, 1, '2026-01-01 00:00:00', 'WELCOME20', 0)
ON DUPLICATE KEY UPDATE
    name = VALUES(name), platform = VALUES(platform), count = VALUES(count),
    amount = VALUES(amount), min_point = VALUES(min_point), end_time = VALUES(end_time),
    note = VALUES(note), code = VALUES(code);

INSERT INTO sms_coupon_history (
    id, coupon_id, member_id, coupon_code, member_nickname, get_type, create_time,
    use_status, use_time, order_id, order_sn
) VALUES
    (960101, 960001, 900020, 'ENTERPRISE50-DEMO', '企业演示买家', 0, '2026-08-01 13:00:00', 0, NULL, NULL, NULL),
    (960102, 960002, 900020, 'WELCOME20-DEMO', '企业演示买家', 0, '2026-08-01 13:00:00', 0, NULL, NULL, NULL)
ON DUPLICATE KEY UPDATE
    member_id = VALUES(member_id), coupon_code = VALUES(coupon_code), use_status = VALUES(use_status);

INSERT INTO oms_order (
    id, member_id, coupon_id, order_sn, create_time, member_username, total_amount,
    pay_amount, freight_amount, promotion_amount, integration_amount, coupon_amount,
    discount_amount, pay_type, source_type, status, order_type, delivery_company,
    delivery_sn, auto_confirm_day, integration, growth, promotion_info, bill_type,
    receiver_name, receiver_phone, receiver_post_code, receiver_province, receiver_city,
    receiver_region, receiver_detail_address, note, confirm_status, delete_status,
    use_integration, payment_time, delivery_time, receive_time, modify_time
) VALUES
    (970001,900020,NULL,'ENT202608010001','2026-08-01 14:00:00','enterprise_buyer',6999.00,6999.00,0.00,0.00,0.00,0.00,0.00,2,0,3,0,'沙箱快递','SBOX970001',7,66,66,'企业演示订单',0,'企业演示买家','13990000020','100000','北京市','北京市','朝阳区','创新路 88 号 8 层','极光数码样例订单',0,0,0,'2026-08-01 14:01:00','2026-08-01 15:00:00',NULL,'2026-08-01 15:00:00'),
    (970002,900020,NULL,'ENT202608010002','2026-08-01 14:05:00','enterprise_buyer',3299.00,3299.00,0.00,0.00,0.00,0.00,0.00,2,0,2,0,'沙箱快递','SBOX970002',7,30,30,'企业演示订单',0,'企业演示买家','13990000020','100000','北京市','北京市','朝阳区','创新路 88 号 8 层','新橙家电样例订单',0,0,0,'2026-08-01 14:06:00','2026-08-01 16:00:00',NULL,'2026-08-01 16:00:00'),
    (970003,900020,NULL,'ENT202608010003','2026-08-01 14:10:00','enterprise_buyer',899.00,899.00,0.00,0.00,0.00,0.00,0.00,2,0,1,0,NULL,NULL,7,7,7,'企业演示订单',0,'企业演示买家','13990000020','100000','北京市','北京市','朝阳区','创新路 88 号 8 层','云岚生活样例订单',0,0,0,'2026-08-01 14:11:00',NULL,NULL,'2026-08-01 14:11:00'),
    (970004,900020,NULL,'ENT202608010004','2026-08-01 14:15:00','enterprise_buyer',119.00,119.00,0.00,0.00,0.00,0.00,0.00,2,0,0,0,NULL,NULL,7,0,0,'企业演示订单',0,'企业演示买家','13990000020','100000','北京市','北京市','朝阳区','创新路 88 号 8 层','极昼食品样例订单',0,0,0,NULL,NULL,NULL,'2026-08-01 14:15:00')
ON DUPLICATE KEY UPDATE
    status = VALUES(status), delivery_company = VALUES(delivery_company),
    delivery_sn = VALUES(delivery_sn), modify_time = VALUES(modify_time);

INSERT INTO oms_order_item (
    id, order_id, order_sn, product_id, product_pic, product_name, product_brand,
    product_sn, product_price, product_quantity, product_sku_id, product_sku_code,
    product_category_id, promotion_name, promotion_amount, coupon_amount,
    integration_amount, real_amount, gift_integration, gift_growth, product_attr
) VALUES
    (971001,970001,'ENT202608010001',910000,'/local/products/1001.jpg','光域 Horizon Pro 14 英寸轻薄本','光域','ENT-910000',6999.00,1,911000,'SKU-ENT-910000-STD',900001,NULL,0.00,0.00,0.00,6999.00,66,66,'[{"key":"规格","value":"标准版"}]'),
    (971002,970002,'ENT202608010002',910014,'/local/products/3.jpg','新橙 Breeze 1.5 匹新风空调','新橙','ENT-910014',3299.00,1,911014,'SKU-ENT-910014-STD',36,NULL,0.00,0.00,0.00,3299.00,30,30,'[{"key":"规格","value":"标准版"}]'),
    (971003,970003,'ENT202608010003',910020,'/local/products/9.jpg','云岚 Flow 恒温花洒套装','云岚','ENT-910020',899.00,1,911020,'SKU-ENT-910020-STD',43,NULL,0.00,0.00,0.00,899.00,7,7,'[{"key":"规格","value":"标准版"}]'),
    (971004,970004,'ENT202608010004',910032,'/local/products/3001.jpg','极昼 每日坚果 30 袋','极昼','ENT-910032',119.00,1,911032,'SKU-ENT-910032-STD',900006,NULL,0.00,0.00,0.00,119.00,0,0,'[{"key":"规格","value":"标准版"}]')
ON DUPLICATE KEY UPDATE
    product_name = VALUES(product_name), product_pic = VALUES(product_pic),
    product_price = VALUES(product_price), product_quantity = VALUES(product_quantity),
    product_sku_id = VALUES(product_sku_id), real_amount = VALUES(real_amount);

INSERT INTO mms_order_shop (
    id, order_id, shop_id, parent_checkout_no, fulfillment_status, merchant_note,
    version, created_at, updated_at
) VALUES
    (972001,970001,920001,'CHK-DEMO-001','COMPLETED','极光数码样例子订单',1,'2026-08-01 14:00:00','2026-08-01 15:00:00'),
    (972002,970002,920002,'CHK-DEMO-001','SHIPPED','新橙家电样例子订单',1,'2026-08-01 14:05:00','2026-08-01 16:00:00'),
    (972003,970003,920003,'CHK-DEMO-001','PAID','云岚生活样例子订单',1,'2026-08-01 14:10:00','2026-08-01 14:11:00'),
    (972004,970004,920004,'CHK-DEMO-001','PENDING_PAYMENT','极昼食品样例子订单',0,'2026-08-01 14:15:00','2026-08-01 14:15:00')
ON DUPLICATE KEY UPDATE
    shop_id = VALUES(shop_id), fulfillment_status = VALUES(fulfillment_status),
    merchant_note = VALUES(merchant_note), version = VALUES(version), updated_at = VALUES(updated_at);

INSERT INTO mms_statement (
    id, shop_id, statement_no, period_start, period_end, gross_amount,
    commission_amount, refund_amount, settlement_amount, status, settled_at, created_at
) VALUES
    (980001,920001,'STM-2026-08-001','2026-08-01','2026-08-31',6999.00,349.95,0.00,6649.05,'CONFIRMED',NULL,'2026-08-01 18:00:00'),
    (980002,920002,'STM-2026-08-002','2026-08-01','2026-08-31',3299.00,164.95,0.00,3134.05,'OPEN',NULL,'2026-08-01 18:00:00'),
    (980003,920003,'STM-2026-08-003','2026-08-01','2026-08-31',899.00,44.95,0.00,854.05,'OPEN',NULL,'2026-08-01 18:00:00'),
    (980004,920004,'STM-2026-08-004','2026-08-01','2026-08-31',0.00,0.00,0.00,0.00,'OPEN',NULL,'2026-08-01 18:00:00')
ON DUPLICATE KEY UPDATE
    gross_amount = VALUES(gross_amount), commission_amount = VALUES(commission_amount),
    refund_amount = VALUES(refund_amount), settlement_amount = VALUES(settlement_amount),
    status = VALUES(status);

INSERT INTO mms_statement_item (id, statement_id, order_id, item_type, amount, created_at) VALUES
    (981001,980001,970001,'SALE',6999.00,'2026-08-01 18:00:00'),
    (981002,980001,970001,'COMMISSION',-349.95,'2026-08-01 18:00:00'),
    (981003,980002,970002,'SALE',3299.00,'2026-08-01 18:00:00'),
    (981004,980002,970002,'COMMISSION',-164.95,'2026-08-01 18:00:00'),
    (981005,980003,970003,'SALE',899.00,'2026-08-01 18:00:00'),
    (981006,980003,970003,'COMMISSION',-44.95,'2026-08-01 18:00:00')
ON DUPLICATE KEY UPDATE amount = VALUES(amount);

INSERT INTO cs_conversation (
    id, shop_id, member_id, source_type, source_id, channel, status, priority,
    subject, agent_summary, queued_at, accepted_at, closed_at, version, created_at, updated_at
) VALUES
    (990001,920001,900020,'PRODUCT',910000,'AGENT','QUEUED',80,'轻薄本配置与企业采购','用户关注 32GB 内存、发票和批量采购价格。','2026-08-01 16:00:00',NULL,NULL,0,'2026-08-01 16:00:00','2026-08-01 16:00:00'),
    (990002,920002,900020,'ORDER',970002,'WEB','ACTIVE',70,'空调安装进度','订单已发货，用户咨询预约安装时段。','2026-08-01 16:05:00','2026-08-01 16:06:00',NULL,1,'2026-08-01 16:05:00','2026-08-01 16:06:00'),
    (990003,920003,900020,'PRODUCT',910020,'WEB','QUEUED',60,'花洒安装条件','用户需要确认旧房水压与接口尺寸。','2026-08-01 16:10:00',NULL,NULL,0,'2026-08-01 16:10:00','2026-08-01 16:10:00'),
    (990004,920004,900020,'ORDER',970004,'AGENT','QUEUED',90,'修改食品订单地址','Agent 已收集新地址，等待店铺人工确认。','2026-08-01 16:15:00',NULL,NULL,0,'2026-08-01 16:15:00','2026-08-01 16:15:00')
ON DUPLICATE KEY UPDATE
    subject = VALUES(subject), agent_summary = VALUES(agent_summary), priority = VALUES(priority);

INSERT INTO cs_message (
    id, conversation_id, sender_type, sender_member_id, content_type, content,
    attachment_url, client_message_id, created_at
) VALUES
    (991001,990001,'CUSTOMER',900020,'TEXT','32GB 版本支持企业批量采购和增值税发票吗？',NULL,'seed-msg-990001-1','2026-08-01 16:00:00'),
    (991002,990001,'AGENT',NULL,'SYSTEM','已为您转接极光数码旗舰店人工客服，并附上商品与需求摘要。',NULL,'seed-msg-990001-2','2026-08-01 16:00:05'),
    (991003,990002,'CUSTOMER',900020,'ORDER','订单已经发货，什么时候可以预约安装？',NULL,'seed-msg-990002-1','2026-08-01 16:05:00'),
    (991004,990002,'STAFF',900013,'TEXT','已为您登记，物流签收后可在订单页选择明天或后天的安装时段。',NULL,'seed-msg-990002-2','2026-08-01 16:06:00'),
    (991005,990003,'CUSTOMER',900020,'TEXT','旧房水压偏低，这套花洒能安装吗？',NULL,'seed-msg-990003-1','2026-08-01 16:10:00'),
    (991006,990004,'AGENT',NULL,'SYSTEM','用户要求修改待付款订单地址，已转交极昼食品生鲜店人工客服。',NULL,'seed-msg-990004-1','2026-08-01 16:15:00')
ON DUPLICATE KEY UPDATE content = VALUES(content), content_type = VALUES(content_type);

INSERT INTO cs_assignment (
    id, conversation_id, shop_id, staff_id, status, assigned_at, accepted_at,
    ended_at, transfer_from_assignment_id
) VALUES
    (992001,990002,920002,940013,'ACCEPTED','2026-08-01 16:05:30','2026-08-01 16:06:00',NULL,NULL)
ON DUPLICATE KEY UPDATE status = VALUES(status), accepted_at = VALUES(accepted_at);

INSERT INTO cs_queue_event (
    id, conversation_id, shop_id, event_type, actor_member_id, detail_json, created_at
) VALUES
    (993001,990001,920001,'AGENT_HANDOFF',900020,JSON_OBJECT('productId',910000,'reason','enterprise_purchase'),'2026-08-01 16:00:05'),
    (993002,990002,920002,'STAFF_ACCEPTED',900013,JSON_OBJECT('staffId',940013),'2026-08-01 16:06:00'),
    (993003,990003,920003,'ENQUEUED',900020,JSON_OBJECT('productId',910020),'2026-08-01 16:10:00'),
    (993004,990004,920004,'AGENT_HANDOFF',900020,JSON_OBJECT('orderId',970004,'reason','address_change'),'2026-08-01 16:15:00')
ON DUPLICATE KEY UPDATE detail_json = VALUES(detail_json);
