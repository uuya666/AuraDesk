-- =====================================================================
--  AuraDesk 演示数据
--  数据设计原则：覆盖「能自动解决」和「必须转人工」两类场景，
--  方便你演示 Agent 的工具调用与升级（escalation）逻辑
-- =====================================================================
USE `cs_agent`;

-- 客户（同时是登录账号：手机号 + 口令）
-- 口令都是 123456，密码列存的是 salt$sha256(salt+'123456')，不同用户盐不同
-- 口令均为 123456（salt$sha256(salt + 明文)）；account 是选填的登录账号，与手机号二选一
INSERT INTO `customer` (`id`, `name`, `phone`, `account`, `level`, `remark`, `password`)
VALUES (1, '张伟', '13800000001', 'zhangwei', 'VIP', '购买过咖啡机，关注会员权益',
        '9f2c7a1d4b6e8035$9096d16763ac38e4160e37cbca5b771c579055e6230b9dd5b62c7927e1fd8115'),
       (2, '李娜', '13800000002', 'lina', 'NORMAL', '价格敏感，历史有一次退款',
        '3ad91c5b7e2f4608$6c5adbf6f5237ae94c87f01195a4485285b7a21ee4033a55c32b177538c7f1be'),
       (3, '王强', '13800000003', 'wangqiang', 'NORMAL', '刚下单电热水壶',
        'c58e13a97d02b64f$2dd19e6d9cc7a3b191cf18177e32383278bb5ca8b7ace2f2c6864ae7a0af1cdc');

-- 商品分类：4 个一级 + 6 个二级 + 3 个三级（三级用来演示多级展开）
-- 手写 id 是因为下面的商品、订单明细要靠它引用（没有外键，靠约定）
INSERT INTO `product_category` (`id`, `name`, `parent_id`, `sort_no`, `enabled`)
VALUES (1, '厨房电器', 0, 10, 1),
       (2, '影音数码', 0, 20, 1),
       (3, '智能穿戴', 0, 30, 1),
       (4, '生活电器', 0, 40, 1),
       (5, '咖啡机', 1, 10, 1),
       (6, '料理小家电', 1, 20, 1),
       (7, '耳机音箱', 2, 10, 1),
       (8, '智能手环', 3, 10, 1),
       (9, '空气净化', 4, 10, 1),
       (10, '电热水壶', 4, 20, 1),
       (11, '全自动咖啡机', 5, 10, 1),
       (12, '胶囊咖啡机', 5, 20, 1),
       (13, '真无线耳机', 7, 10, 1);

-- 商品：前 5 个与下面订单里的商品同名同价，方便对照
-- 恒温电热水壶故意设为 OFF_SHELF：既能演示「上架」，又因为它被订单引用，删除时必定 409
-- 咖啡机 / 耳机挂在三级分类上，用来演示「选一级分类也能筛出整棵子树」
INSERT INTO `product` (`id`, `product_no`, `name`, `category_id`, `price`, `stock`, `unit`, `status`, `description`)
VALUES (1, 'SP20261101001', '智能咖啡机 Pro K3', 11, 1299.00, 32, '台', 'ON_SALE', '19 bar 泵压，一键美式/意式，支持 App 预约'),
       (2, 'SP20261101002', '无线降噪耳机 Air', 13, 899.00, 58, '副', 'ON_SALE', '主动降噪 42dB，单次续航 8 小时'),
       (3, 'SP20261101003', '智能手环 S5', 8, 349.00, 120, '只', 'ON_SALE', '心率/血氧/睡眠监测，14 天续航'),
       (4, 'SP20261101004', '桌面空气净化器', 9, 599.00, 26, '台', 'ON_SALE', 'CADR 200m³/h，适合 20㎡ 卧室'),
       (5, 'SP20261101005', '恒温电热水壶', 10, 259.00, 45, '台', 'OFF_SHELF', '±1℃ 精准控温，1.5L 容量（已下架，用于演示下架态）'),
       (6, 'SP20261101006', '陶瓷马克杯 350ml', 6, 39.00, 200, '只', 'ON_SALE', '釉下彩工艺，可微波炉加热');

-- 订单（含物流）
INSERT INTO `orders` (`order_no`, `customer_id`, `product_name`, `amount`, `status`, `pay_time`,
                      `logistics_company`, `tracking_no`, `logistics_status`, `logistics_info`)
VALUES ('SO20261105001', 1, '智能咖啡机 Pro K3', 1299.00, 'SHIPPED', '2026-11-05 10:12:00',
        '顺丰速运', 'SF1234567890', 'IN_TRANSIT',
        '快件已到达【杭州转运中心】，预计明日 18:00 前送达'),
       ('SO20261028002', 1, '无线降噪耳机 Air', 899.00, 'DELIVERED', '2026-10-28 21:04:00',
        '京东物流', 'JD0099887766', 'DELIVERED',
        '快件已由本人签收，签收时间 2026-11-02 14:26'),
       ('SO20261112003', 2, '智能手环 S5', 349.00, 'PAID', '2026-11-12 09:30:00',
        NULL, NULL, 'PENDING', NULL),
       ('SO20261108004', 2, '桌面空气净化器', 599.00, 'COMPLETED', '2026-11-08 16:45:00',
        '中通快递', 'ZT5566778899', 'DELIVERED',
        '快件已签收，签收时间 2026-11-10 11:02'),
       ('SO20261115005', 3, '恒温电热水壶', 259.00, 'REFUNDING', '2026-11-15 08:20:00',
        '圆通速递', 'YT1122334455', 'RETURNING',
        '退回件已揽收，正在返回仓库途中');

-- 第 6 笔订单：一单多件（客户 3，恒温电热水壶 259×1 + 陶瓷马克杯 39×2 = 337.00）
-- product_name 只写主商品摘要，完整明细看 order_item
INSERT INTO `orders` (`order_no`, `customer_id`, `product_name`, `amount`, `status`, `pay_time`,
                      `logistics_company`, `tracking_no`, `logistics_status`, `logistics_info`)
VALUES ('SO20261118006', 3, '恒温电热水壶 等 2 件', 337.00, 'PAID', '2026-11-18 20:15:00',
        NULL, NULL, 'PENDING', NULL);

-- 订单明细：前 5 笔历史单各 1 条，第 6 笔 2 条
-- 用 INSERT ... SELECT 按订单号反查 id，避免手写自增主键（orders 的 id 会随插入顺序变化）
INSERT INTO `order_item` (`order_id`, `product_id`, `product_name`, `price`, `quantity`, `subtotal`)
SELECT o.id, 1, '智能咖啡机 Pro K3', 1299.00, 1, 1299.00 FROM `orders` o WHERE o.order_no = 'SO20261105001'
UNION ALL
SELECT o.id, 2, '无线降噪耳机 Air', 899.00, 1, 899.00 FROM `orders` o WHERE o.order_no = 'SO20261028002'
UNION ALL
SELECT o.id, 3, '智能手环 S5', 349.00, 1, 349.00 FROM `orders` o WHERE o.order_no = 'SO20261112003'
UNION ALL
SELECT o.id, 4, '桌面空气净化器', 599.00, 1, 599.00 FROM `orders` o WHERE o.order_no = 'SO20261108004'
UNION ALL
SELECT o.id, 5, '恒温电热水壶', 259.00, 1, 259.00 FROM `orders` o WHERE o.order_no = 'SO20261115005'
UNION ALL
SELECT o.id, 5, '恒温电热水壶', 259.00, 1, 259.00 FROM `orders` o WHERE o.order_no = 'SO20261118006'
UNION ALL
SELECT o.id, 6, '陶瓷马克杯 350ml', 39.00, 2, 78.00 FROM `orders` o WHERE o.order_no = 'SO20261118006';

-- 知识库：AI 只能用这里的内容回答业务规则类问题
INSERT INTO `knowledge_article` (`title`, `category`, `keywords`, `content`)
VALUES ('七天无理由退换货政策', 'AFTER_SALE', '退货,换货,七天,无理由,退换',
        '自签收之日起 7 天内，商品未使用、包装完好、配件齐全的，支持无理由退货。定制类商品、已激活的数码产品、贴身衣物不支持无理由退货。退货运费由客户承担，若为商品质量问题则由我方承担往返运费。申请入口：我的订单 - 申请售后 - 退货退款。'),
       ('退款到账时间说明', 'AFTER_SALE', '退款,到账,几天,退款进度',
        '仓库收到退货并质检通过后 1 个工作日内发起退款。原路退回：微信/支付宝 1-3 个工作日到账，银行卡 3-7 个工作日到账。若超过 7 个工作日仍未到账，请提供订单号由人工客服核查。'),
       ('物流时效与发货规则', 'LOGISTICS', '物流,发货,时效,几天到,快递',
        '现货商品在付款后 48 小时内发货，预售商品以商品页标注时间为准。默认使用顺丰/京东物流，偏远地区（新疆、西藏、内蒙古部分区域）需额外 2-3 天。发货后可在订单详情查看运单号与实时轨迹。'),
       ('发票开具规则', 'INVOICE', '发票,开票,增值税,专票,电子发票',
        '支持开具电子普通发票与增值税专用发票。电子普票在订单完成后 24 小时内自动开具并发送至预留邮箱；专票需提供公司名称、税号、开户行及账号，1-3 个工作日内开具。发票金额为实付金额，不含运费优惠券部分。'),
       ('会员权益说明', 'MEMBER', '会员,VIP,权益,积分,折扣',
        'VIP 会员享 95 折、专属客服通道、每月 2 张免运费券、生日双倍积分。积分按实付金额 1 元 = 1 分累计，100 分可抵 1 元，积分有效期为获得之日起 12 个月。'),
       ('商品保修政策', 'PRODUCT', '保修,质保,维修,坏了,故障',
        '整机保修 12 个月，主要部件（电机、压缩机、加热模块）保修 24 个月，自签收之日起计算。人为损坏、进水、私自拆机不在保修范围内。保修期内非人为故障提供免费维修，往返运费由我方承担。');

-- 会话与历史消息
INSERT INTO `conversation` (`conversation_id`, `customer_id`, `title`, `status`)
VALUES ('conv-demo-0001', 1, '咖啡机什么时候能到', 'ACTIVE');

INSERT INTO `chat_message` (`conversation_id`, `role`, `content`)
VALUES ('conv-demo-0001', 'user', '我买的咖啡机什么时候能到？订单号是 SO20261105001'),
       ('conv-demo-0001', 'assistant',
        '您好张先生，您的订单 SO20261105001（智能咖啡机 Pro K3）已于 11 月 5 日发出，目前由顺丰速运运输中，快件已到达杭州转运中心，预计明天 18:00 前送达，请保持电话畅通～');

-- 工单：覆盖待处理 / 处理中 / 已解决三种状态
INSERT INTO `ticket` (`ticket_no`, `conversation_id`, `customer_id`, `customer_name`, `title`, `content`,
                      `category`, `priority`, `status`, `ai_summary`, `assignee`)
VALUES ('TK20261114001', 'conv-demo-0001', 1, '张伟', '咖啡机出水有异味',
        '客户反馈新买的智能咖啡机 Pro K3 首次使用出水有塑料味，已指导清洗一次仍未改善，要求换货。订单号 SO20261105001。',
        'PRODUCT', 'HIGH', 'PROCESSING', '新机首次使用出水异味，已指导清洗未解决，客户要求换货。', '客服-小林'),
       ('TK20261113002', NULL, 2, '李娜', '退款 5 天未到账',
        '客户订单 SO20261108004 于 11-08 申请退款，仓库 11-11 已签收退回件，但至今未收到退款，情绪较激动。',
        'REFUND', 'URGENT', 'PENDING', '退货已签收但退款未发起，需财务核查退款单状态。', NULL),
       ('TK20261110003', NULL, 3, '王强', '发票抬头开错',
        '客户需要将已开具的电子普票抬头由个人改为公司，咨询如何处理。',
        'OTHER', 'LOW', 'RESOLVED', '发票抬头需作废重开，已告知客户提交流程。', '客服-小周');
