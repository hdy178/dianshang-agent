CREATE TABLE ums_member_level (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(100),
  growth_point INT,
  default_status INT,
  free_freight_point DECIMAL(10, 2),
  comment_growth_point INT,
  priviledge_free_freight INT,
  priviledge_sign_in INT,
  priviledge_comment INT,
  priviledge_promotion INT,
  priviledge_member_price INT,
  priviledge_birthday INT,
  note VARCHAR(200),
  PRIMARY KEY (id)
);

CREATE TABLE ums_member (
  id BIGINT NOT NULL AUTO_INCREMENT,
  member_level_id BIGINT,
  username VARCHAR(64),
  password VARCHAR(64),
  nickname VARCHAR(64),
  phone VARCHAR(64),
  status INT,
  create_time TIMESTAMP,
  icon VARCHAR(500),
  gender INT,
  birthday DATE,
  city VARCHAR(64),
  job VARCHAR(100),
  personalized_signature VARCHAR(200),
  source_type INT,
  integration INT,
  growth INT,
  luckey_count INT,
  history_integration INT,
  PRIMARY KEY (id),
  UNIQUE (username),
  UNIQUE (phone)
);

INSERT INTO ums_member_level
  (id, name, growth_point, default_status, free_freight_point,
   comment_growth_point, priviledge_free_freight, priviledge_sign_in,
   priviledge_comment, priviledge_promotion, priviledge_member_price,
   priviledge_birthday, note)
VALUES (1, '普通会员', 1, 1, 199.00, 20, 1, 1, 1, 1, 0, 0, '本地开发默认等级');
