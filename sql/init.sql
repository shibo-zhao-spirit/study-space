--  校园自习室智能预约与座位调度系统  数据库初始化脚本
--  数据库：MySQL 8.0    字符集：utf8mb4
-- 执行脚本会删除并重建业务表，再写入演示数据。

CREATE DATABASE IF NOT EXISTS `study_space`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `study_space`;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS `notification`;
DROP TABLE IF EXISTS `violation`;
DROP TABLE IF EXISTS `booking`;
DROP TABLE IF EXISTS `seat`;
DROP TABLE IF EXISTS `room`;
DROP TABLE IF EXISTS `user`;

CREATE TABLE `user` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `student_no`   VARCHAR(20)  NOT NULL                COMMENT '学号，登录账号（管理员用 A0001）',
    `password`     VARCHAR(100) NOT NULL                COMMENT 'BCrypt 加密后的密码，禁止存明文',
    `nickname`     VARCHAR(50)  NOT NULL                COMMENT '昵称',
    `email`        VARCHAR(100)          DEFAULT NULL   COMMENT '邮箱，用于预约通知',
    `phone`        VARCHAR(20)           DEFAULT NULL   COMMENT '手机号，选填',
    `role`         VARCHAR(20)  NOT NULL DEFAULT 'STUDENT' COMMENT '角色：STUDENT 学生 / ADMIN 管理员',
    `credit_score` INT          NOT NULL DEFAULT 100    COMMENT '信用分，满分 100，违约一次扣 10',
    `ban_until`    DATETIME              DEFAULT NULL   COMMENT '禁止预约截止时间，信用分低于 60 时写入',
    `status`       TINYINT      NOT NULL DEFAULT 1      COMMENT '账号状态：1 正常 / 0 禁用',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_student_no` (`student_no`),
    KEY `idx_role` (`role`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='用户表（学生、管理员）';

CREATE TABLE `room` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`        VARCHAR(50)  NOT NULL                COMMENT '自习室名称',
    `building`    VARCHAR(50)  NOT NULL                COMMENT '楼栋',
    `floor`       INT          NOT NULL                COMMENT '楼层',
    `open_time`   TIME         NOT NULL DEFAULT '08:00:00' COMMENT '每日开放时间',
    `close_time`  TIME         NOT NULL DEFAULT '22:00:00' COMMENT '每日关闭时间',
    `seat_count`  INT          NOT NULL DEFAULT 0      COMMENT '座位总数（生成座位后回写）',
    `status`      VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT '状态：OPEN 开放 / CLOSED 关闭 / MAINTENANCE 维护中',
    `description` VARCHAR(255)          DEFAULT NULL   COMMENT '备注说明',
    `deleted`     TINYINT      NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_status_deleted` (`status`, `deleted`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='自习室表';

CREATE TABLE `seat` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `room_id`     BIGINT      NOT NULL                COMMENT '所属自习室 id',
    `seat_no`     VARCHAR(20) NOT NULL                COMMENT '座位号，如 A01',
    `row_no`      INT         NOT NULL                COMMENT '第几行，从 1 开始',
    `col_no`      INT         NOT NULL                COMMENT '第几列，从 1 开始',
    `seat_type`   VARCHAR(20) NOT NULL DEFAULT 'NORMAL' COMMENT '座位类型：NORMAL 普通 / WINDOW 靠窗 / POWER 带插座',
    `status`      VARCHAR(20) NOT NULL DEFAULT 'FREE' COMMENT '显示状态：FREE 空闲 / BOOKED 已预约 / IN_USE 使用中 / DISABLED 停用',
    `deleted`     TINYINT     NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 未删除 / 1 已删除',
    `create_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_room_seat_no` (`room_id`, `seat_no`),
    KEY `idx_room_status` (`room_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='座位表（status 只用于页面展示，能否预约以 booking 表为准）';

-- 判断冲突用严格不等式，允许两单首尾相接。
CREATE TABLE `booking` (
    `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `booking_no`     VARCHAR(32) NOT NULL                COMMENT '预约编号，给学生看的，如 BK20261125001',
    `user_id`        BIGINT      NOT NULL                COMMENT '预约人 id',
    `seat_id`        BIGINT      NOT NULL                COMMENT '座位 id',
    `start_time`     DATETIME    NOT NULL                COMMENT '开始时间',
    `end_time`       DATETIME    NOT NULL                COMMENT '结束时间',
    `status`         VARCHAR(20) NOT NULL DEFAULT 'PENDING_CHECKIN' COMMENT '状态：PENDING_CHECKIN / CHECKED_IN / COMPLETED / CANCELLED / NO_SHOW',
    `check_in_code`  VARCHAR(8)           DEFAULT NULL   COMMENT '签到码，4 位数字',
    `check_in_time`  DATETIME             DEFAULT NULL   COMMENT '实际签到时间',
    `check_out_time` DATETIME             DEFAULT NULL   COMMENT '实际签退时间',
    `cancel_reason`  VARCHAR(255)         DEFAULT NULL   COMMENT '取消原因',
    `create_time`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_booking_no` (`booking_no`),
    KEY `idx_seat_time` (`seat_id`, `start_time`, `end_time`),
    KEY `idx_user_time` (`user_id`, `start_time`),
    KEY `idx_status_end` (`status`, `end_time`),
    CONSTRAINT `ck_booking_time` CHECK (`start_time` < `end_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='预约表';

CREATE TABLE `violation` (
    `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`      BIGINT      NOT NULL                COMMENT '违约人 id',
    `booking_id`   BIGINT               DEFAULT NULL   COMMENT '关联预约 id，管理员手动扣分时为空',
    `type`         VARCHAR(30) NOT NULL                COMMENT '类型：NO_SHOW 超时未签到 / LATE_CANCEL 临近取消 / MANUAL 管理员手动扣分',
    `deduct_score` INT         NOT NULL DEFAULT 10     COMMENT '本次扣减信用分',
    `happen_time`  DATETIME    NOT NULL                COMMENT '违约发生时间',
    `reason`       VARCHAR(255)         DEFAULT NULL   COMMENT '说明',
    `revoked`      TINYINT     NOT NULL DEFAULT 0      COMMENT '是否已撤销：0 否 / 1 是',
    `revoke_time`  DATETIME             DEFAULT NULL   COMMENT '撤销时间',
    `operator_id`  BIGINT               DEFAULT NULL   COMMENT '操作人（撤销或手动扣分的管理员）id',
    `create_time`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user` (`user_id`),
    KEY `idx_booking` (`booking_id`),
    KEY `idx_type_time` (`type`, `happen_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='违约记录表';

CREATE TABLE `notification` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`     BIGINT       NOT NULL                COMMENT '接收人 id',
    `title`       VARCHAR(100) NOT NULL                COMMENT '标题',
    `content`     VARCHAR(500) NOT NULL                COMMENT '正文',
    `type`        VARCHAR(30)  NOT NULL DEFAULT 'SYSTEM' COMMENT '类型：BOOKING 预约 / VIOLATION 违约 / CREDIT 信用分 / SYSTEM 系统',
    `is_read`     TINYINT      NOT NULL DEFAULT 0      COMMENT '是否已读：0 未读 / 1 已读',
    `read_time`   DATETIME              DEFAULT NULL   COMMENT '阅读时间',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_read` (`user_id`, `is_read`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='通知表';

-- 以下仅用于本地演示。固定一次导入时间，避免脚本执行中日期发生变化。
SET @clock = NOW();
SET @today = DATE(@clock);
SET @tomorrow = @today + INTERVAL 1 DAY;
-- 开门时间决定前端的半小时档。第一档比导入时晚约 10 分钟，结束仍在同一天。
SET @slot = TIMESTAMP(@today, MAKETIME(HOUR(@clock), MINUTE(@clock), 0)) + INTERVAL 10 MINUTE;
SET @slot = IF(HOUR(@slot) = 23, TIMESTAMP(@tomorrow), @slot);
-- 让通常的现场操作发生在开放时段内，提前签到后立即签退也能累计占用。
SET @open = IF(TIME(@slot) >= '00:30:00', TIME(@slot - INTERVAL 30 MINUTE), TIME(@slot));
SET @using_start = LEAST(@clock, TIMESTAMP(@today, '22:59:00'));

-- 用户：1 个管理员 + 8 个学生，初始密码统一为 123456（BCrypt 加密）
INSERT INTO `user` (`id`, `student_no`, `password`, `nickname`, `email`, `phone`, `role`, `credit_score`, `ban_until`) VALUES
(1, 'A0001',       '$2a$10$oVw0RyPSt0BtXoag5OfDHuIvpiovAl3qwzez104y3wKMcjyKRbIBO', '系统管理员', 'admin@campus.edu.cn',    '13800000000', 'ADMIN',   100, NULL),
(2, '20230101001', '$2a$10$ZjD2jPtH3weLox698.9RzOf4uoHJRYM92pZhMiR7k.xa1T7rkpKSW', '张三',       'zhangsan@campus.edu.cn', '13800000001', 'STUDENT', 100, NULL),
(3, '20230101002', '$2a$10$BU1Q5Uy90ts/4aDBSEDbsOJ70kUIyhJkDO1rxs6ylWm5AKTrgRpwe', '李四',       'lisi@campus.edu.cn',     '13800000002', 'STUDENT',  90, NULL),
(4, '20230101003', '$2a$10$fUbD0QRC2R.Wan5UJHlIaOw2YZ8bO.mP66alWQxRUYb4wsP7lDAI6', '王五',       'wangwu@campus.edu.cn',   '13800000003', 'STUDENT',  50, DATE_ADD(@clock, INTERVAL 7 DAY));

-- 复制本地样例的 BCrypt 密文。三个邻座学生各自只有两笔预约。
INSERT INTO user (id,student_no,password,nickname,role,credit_score,ban_until)
SELECT 5,'20230101004',password,'新同学','STUDENT',100,NULL FROM user WHERE id=2
UNION ALL SELECT 6,'20230101005',password,'到期同学','STUDENT',50,@clock - INTERVAL 1 MINUTE FROM user WHERE id=2
UNION ALL SELECT 7,'20230101006',password,'邻座甲','STUDENT',100,NULL FROM user WHERE id=2
UNION ALL SELECT 8,'20230101007',password,'邻座乙','STUDENT',100,NULL FROM user WHERE id=2
UNION ALL SELECT 9,'20230101008',password,'邻座丙','STUDENT',100,NULL FROM user WHERE id=2;

-- 保留常规自习室，演示用房间另列。
INSERT INTO `room` (`id`, `name`, `building`, `floor`, `open_time`, `close_time`, `status`, `description`) VALUES
(1, '图书馆三楼自习室',   '图书馆',   3, '08:00:00', '22:00:00', 'OPEN',        '普通自习室，共 4 行 5 列'),
(2, '图书馆四楼静音自习室', '图书馆',  4, '08:00:00', '22:30:00', 'OPEN',        '禁止交谈，手机静音'),
(3, '教学楼B201考研自习室', '教学楼B',  2, '07:30:00', '23:00:00', 'OPEN',        '考研专用，共 4 行 6 列'),
(4, '旧馆一楼自习室',     '旧图书馆', 1, '08:00:00', '18:00:00', 'MAINTENANCE', '空调检修中，暂不开放');

INSERT INTO room (id,name,building,floor,open_time,close_time,status,description) VALUES
(5,'签到演示室','演示楼',1,@open,'23:59:00','OPEN','按导入时间生成时段，选择与预置单同一时段预约一小时'),
(6,'三座对比室','演示楼',2,'00:00:00','23:59:00','OPEN','选择明天 14:00–16:00，对比新老用户');

-- 座位按"行 × 列"批量生成，座位号形如 A01，id 显式指定便于预约单引用
-- 编号规则：id = 房间基数 + (行-1) * 列数 + 列
-- 1 号自习室：4 行 5 列 = 20 个，id 1-20
INSERT INTO `seat` (`id`, `room_id`, `seat_no`, `row_no`, `col_no`, `seat_type`)
SELECT (r.n - 1) * 5 + c.n, 1, CONCAT(CHAR(64 + r.n), LPAD(c.n, 2, '0')), r.n, c.n,
       CASE WHEN c.n = 1 THEN 'WINDOW' WHEN c.n = 5 THEN 'POWER' ELSE 'NORMAL' END
FROM (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4) r
CROSS JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) c;

-- 2 号自习室：3 行 4 列 = 12 个，id 101-112
INSERT INTO `seat` (`id`, `room_id`, `seat_no`, `row_no`, `col_no`, `seat_type`)
SELECT 100 + (r.n - 1) * 4 + c.n, 2, CONCAT(CHAR(64 + r.n), LPAD(c.n, 2, '0')), r.n, c.n,
       CASE WHEN c.n = 1 THEN 'WINDOW' WHEN c.n = 2 THEN 'POWER' ELSE 'NORMAL' END
FROM (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3) r
CROSS JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4) c;

-- 3 号自习室：4 行 6 列 = 24 个，id 201-224
INSERT INTO `seat` (`id`, `room_id`, `seat_no`, `row_no`, `col_no`, `seat_type`)
SELECT 200 + (r.n - 1) * 6 + c.n, 3, CONCAT(CHAR(64 + r.n), LPAD(c.n, 2, '0')), r.n, c.n,
       CASE WHEN c.n = 1 THEN 'WINDOW' WHEN c.n = 6 THEN 'POWER' ELSE 'NORMAL' END
FROM (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4) r
CROSS JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
            UNION ALL SELECT 5 UNION ALL SELECT 6) c;

INSERT INTO seat (id,room_id,seat_no,row_no,col_no,seat_type,status) VALUES
(301,5,'A01',1,1,'WINDOW','FREE'), (302,5,'A02',1,2,'NORMAL','FREE'),
(303,5,'A03',1,3,'POWER','FREE'), (304,5,'A04',1,4,'NORMAL','FREE'),
(305,5,'A05',1,5,'WINDOW','FREE'), (306,5,'A06',1,6,'POWER','FREE'),
(401,6,'A01',1,1,'WINDOW','FREE'), (402,6,'A02',1,2,'NORMAL','DISABLED'),
(403,6,'A03',1,3,'POWER','DISABLED'), (404,6,'B01',2,1,'WINDOW','FREE'),
(405,6,'B02',2,2,'NORMAL','DISABLED'), (406,6,'B03',2,3,'NORMAL','FREE');

-- 回写每个自习室的座位总数
UPDATE `room` r SET r.`seat_count` = (SELECT COUNT(*) FROM `seat` s WHERE s.`room_id` = r.`id` AND s.`deleted` = 0);

-- 使用相对日期生成五种状态的演示预约。
INSERT INTO `booking` (`id`, `booking_no`, `user_id`, `seat_id`, `start_time`, `end_time`, `status`, `check_in_code`, `check_in_time`, `check_out_time`, `cancel_reason`, `create_time`) VALUES
-- 已完成：张三昨天 09:00-11:00，正常签到签退
(1, 'BK20261123001', 2, 1,
    TIMESTAMP(@today - INTERVAL 1 DAY, '09:00:00'), TIMESTAMP(@today - INTERVAL 1 DAY, '11:00:00'),
    'COMPLETED', '6821', TIMESTAMP(@today - INTERVAL 1 DAY, '08:52:00'), TIMESTAMP(@today - INTERVAL 1 DAY, '11:03:00'), NULL,
    TIMESTAMP(@today - INTERVAL 2 DAY, '20:15:00')),
-- 违约：李四昨天 14:00-16:00 没来签到
(2, 'BK20261123002', 3, 12,
    TIMESTAMP(@today - INTERVAL 1 DAY, '14:00:00'), TIMESTAMP(@today - INTERVAL 1 DAY, '16:00:00'),
    'NO_SHOW', '3095', NULL, NULL, NULL,
    TIMESTAMP(@today - INTERVAL 2 DAY, '21:40:00')),
-- 新同学可以预约 A01，张三可直接使用 A02 的窗口内订单。李四在另一间房使用中。
(3, 'BK-3', 2, 302, @slot, @slot + INTERVAL 60 MINUTE,
    'PENDING_CHECKIN', '4471', NULL, NULL, NULL, @clock - INTERVAL 1 MINUTE),
(4, 'BK-4', 3, 401, @using_start, @using_start + INTERVAL 60 MINUTE,
    'CHECKED_IN', '8823', @using_start, NULL, NULL, @using_start - INTERVAL 30 MINUTE),
-- 已取消：王五明天 10:00-12:00 主动取消
(5, 'BK20261124003', 4, 20,
    TIMESTAMP(@today + INTERVAL 1 DAY, '10:00:00'), TIMESTAMP(@today + INTERVAL 1 DAY, '12:00:00'),
    'CANCELLED', '1207', NULL, NULL, '临时有事，提前取消',
    @clock - INTERVAL 1 MINUTE),
-- 以下 4 条是王五的历史违约记录（对应 violation 表），座位在 3 号考研自习室
(6, 'BK20261118001', 4, 201,
    TIMESTAMP(@today - INTERVAL 6 DAY, '09:00:00'), TIMESTAMP(@today - INTERVAL 6 DAY, '11:00:00'),
    'NO_SHOW', '5512', NULL, NULL, NULL, TIMESTAMP(@today - INTERVAL 7 DAY, '18:20:00')),
(7, 'BK20261119001', 4, 205,
    TIMESTAMP(@today - INTERVAL 5 DAY, '10:00:00'), TIMESTAMP(@today - INTERVAL 5 DAY, '12:00:00'),
    'NO_SHOW', '7340', NULL, NULL, NULL, TIMESTAMP(@today - INTERVAL 6 DAY, '19:05:00')),
(8, 'BK20261120001', 4, 211,
    TIMESTAMP(@today - INTERVAL 4 DAY, '13:00:00'), TIMESTAMP(@today - INTERVAL 4 DAY, '15:00:00'),
    'NO_SHOW', '2268', NULL, NULL, NULL, TIMESTAMP(@today - INTERVAL 5 DAY, '20:30:00')),
(9, 'BK20261121001', 4, 221,
    TIMESTAMP(@today - INTERVAL 3 DAY, '15:00:00'), TIMESTAMP(@today - INTERVAL 3 DAY, '17:00:00'),
    'NO_SHOW', '9034', NULL, NULL, NULL, TIMESTAMP(@today - INTERVAL 4 DAY, '21:00:00'));

-- 明日 14–16 时，B01、B03、A01 的右侧空档分别为 120、0、30 分钟。
INSERT INTO booking (id,booking_no,user_id,seat_id,start_time,end_time,status,check_in_code) VALUES
(10,'BK-10',7,404,TIMESTAMP(@tomorrow,'12:00'),TIMESTAMP(@tomorrow,'14:00'),'PENDING_CHECKIN','3101'),
(11,'BK-11',7,404,TIMESTAMP(@tomorrow,'18:00'),TIMESTAMP(@tomorrow,'19:00'),'PENDING_CHECKIN','3102'),
(12,'BK-12',8,406,TIMESTAMP(@tomorrow,'12:00'),TIMESTAMP(@tomorrow,'14:00'),'PENDING_CHECKIN','3201'),
(13,'BK-13',8,406,TIMESTAMP(@tomorrow,'16:00'),TIMESTAMP(@tomorrow,'17:00'),'PENDING_CHECKIN','3202'),
(14,'BK-14',9,401,TIMESTAMP(@tomorrow,'12:00'),TIMESTAMP(@tomorrow,'14:00'),'PENDING_CHECKIN','3301'),
(15,'BK-15',9,401,TIMESTAMP(@tomorrow,'16:30'),TIMESTAMP(@tomorrow,'17:30'),'PENDING_CHECKIN','3302');

-- 违约记录：李四 1 次 + 王五 4 次 + 管理员手动扣分 1 次 = 王五信用分 50
INSERT INTO `violation` (`user_id`, `booking_id`, `type`, `deduct_score`, `happen_time`, `reason`, `operator_id`) VALUES
(3, 2, 'NO_SHOW', 10, TIMESTAMP(@today - INTERVAL 1 DAY, '14:16:00'), '超过签到截止时间仍未签到，座位自动释放', NULL),
(4, 6, 'NO_SHOW', 10, TIMESTAMP(@today - INTERVAL 6 DAY, '09:16:00'), '超过签到截止时间仍未签到，座位自动释放', NULL),
(4, 7, 'NO_SHOW', 10, TIMESTAMP(@today - INTERVAL 5 DAY, '10:16:00'), '超过签到截止时间仍未签到，座位自动释放', NULL),
(4, 8, 'NO_SHOW', 10, TIMESTAMP(@today - INTERVAL 4 DAY, '13:16:00'), '超过签到截止时间仍未签到，座位自动释放', NULL),
(4, 9, 'NO_SHOW', 10, TIMESTAMP(@today - INTERVAL 3 DAY, '15:16:00'), '超过签到截止时间仍未签到，座位自动释放', NULL),
(4, NULL, 'MANUAL', 10, @clock, '多次占座不来，管理员手动扣分', 1);

-- 保留一笔已撤销的临近取消及一名刚到恢复时间的学生。
INSERT INTO booking (id,booking_no,user_id,seat_id,start_time,end_time,status,check_in_code,cancel_reason,create_time)
VALUES (16,'BK-16',3,101,TIMESTAMP(@today - INTERVAL 2 DAY,'10:00'),TIMESTAMP(@today - INTERVAL 2 DAY,'11:00'),
'CANCELLED','5620','临时有事',TIMESTAMP(@today - INTERVAL 3 DAY,'16:00'));
INSERT INTO violation (user_id,booking_id,type,deduct_score,happen_time,reason,revoked,revoke_time,operator_id) VALUES
(3,16,'LATE_CANCEL',10,TIMESTAMP(@today - INTERVAL 2 DAY,'09:50'),'临近开始取消，申诉通过',1,@clock - INTERVAL 1 DAY,1),
(6,NULL,'MANUAL',50,@clock - INTERVAL 7 DAY - INTERVAL 1 MINUTE,'模拟禁约期已满',0,NULL,1);

-- 通知
INSERT INTO `notification` (`user_id`, `title`, `content`, `type`, `is_read`, `read_time`) VALUES
(2, '预约成功', CONCAT('签到演示室 A02，开始时间 ', DATE_FORMAT(@slot,'%m-%d %H:%i'),'，签到码 4471。'), 'BOOKING', 0, NULL),
(2, '预约已完成', '您昨日 09:00-11:00 的预约已正常签退，本次使用已计入按时完成记录。', 'BOOKING', 1, TIMESTAMP(@today - INTERVAL 1 DAY, '11:05:00')),
(3, '签到成功', '您已成功签到【三座对比室 A01】，离开时请记得签退。', 'BOOKING', 1, @using_start),
(3, '违约提醒', '您昨日 14:00-16:00 的预约未签到，已记违约一次并扣 10 分，当前信用分 90。', 'VIOLATION', 0, NULL),
(4, '信用分低于限制线', '您的信用分已降至 50 分，7 天内无法预约座位，到期查询信用时恢复至 60 分。', 'CREDIT', 0, NULL);

SET FOREIGN_KEY_CHECKS = 1;

--  自检：执行完可跑这几句确认
-- SELECT COUNT(*) AS 表数量 FROM information_schema.tables WHERE table_schema = 'study_space';
-- SELECT COUNT(*) AS 用户数 FROM `user`;
-- SELECT COUNT(*) AS 座位数 FROM `seat`;
-- SELECT status, COUNT(*) FROM `booking` GROUP BY status;
SELECT @clock AS imported_at, @slot AS first_slot, @slot - INTERVAL 15 MINUTE AS check_in_opens,
       @slot + INTERVAL 15 MINUTE AS check_in_deadline, @tomorrow AS comparison_date;
