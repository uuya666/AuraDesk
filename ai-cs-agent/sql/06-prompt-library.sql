-- ============================================================
-- 提示词库：模板集中管理，输入区一键套用
--
-- 设计取舍：
--   1. 一行 = 一个模板的「当前生效版本」，版本号随内容变更递增；
--      历史留痕靠 change_note + updated_at，不另建版本表 —— 课设场景够用，
--      真要线性审计再拆 prompt_version（见 docs/07-提示词库设计.md 第 7 章）。
--   2. variables 用 JSON 列存变量定义，渲染只做 {{name}} 替换，
--      不做条件/循环：需要判断的逻辑应该放在代码里，模板只描述「怎么说」。
--   3. status 三态：DRAFT（草稿，不出现在输入区）/ PUBLISHED（可选）/
--      ARCHIVED（归档，保留引用不物理删除）。
-- ============================================================

CREATE TABLE IF NOT EXISTS `prompt_template` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `prompt_key`   VARCHAR(64)  NOT NULL COMMENT '唯一标识，如 product-advisor.recommend',
  `name`         VARCHAR(64)  NOT NULL COMMENT '展示名',
  `scene`        VARCHAR(32)  NOT NULL COMMENT '适用场景 / 智能体：product-advisor / product-order / knowledge-qa / sales-report / chat / router',
  `channel`      VARCHAR(16)  NOT NULL DEFAULT 'chat' COMMENT 'chat / api / all',
  `description`  VARCHAR(200) NOT NULL DEFAULT '' COMMENT '一句话说明，列表里显示',
  `content`      MEDIUMTEXT   NOT NULL COMMENT '提示词正文，变量写 {{name}}',
  `variables`    JSON         NULL COMMENT '[{name,label,required,example}]',
  `output_spec`  VARCHAR(500) NOT NULL DEFAULT '' COMMENT '输出要求',
  `constraints`  VARCHAR(500) NOT NULL DEFAULT '' COMMENT '约束条件',
  `version`      VARCHAR(16)  NOT NULL DEFAULT '1.0.0',
  `status`       VARCHAR(16)  NOT NULL DEFAULT 'PUBLISHED' COMMENT 'DRAFT / PUBLISHED / ARCHIVED',
  `sort_no`      INT          NOT NULL DEFAULT 100 COMMENT '列表排序，越小越靠前',
  `use_count`    INT          NOT NULL DEFAULT 0 COMMENT '被套用次数',
  `change_note`  VARCHAR(200) NOT NULL DEFAULT '' COMMENT '本次改动说明',
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_prompt_key` (`prompt_key`),
  KEY `idx_scene_status` (`scene`, `status`, `sort_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提示词模板库';

-- ---------------- 种子模板 ----------------
-- INSERT IGNORE：重复执行不会覆盖后台改过的内容
INSERT IGNORE INTO `prompt_template`
(`prompt_key`, `name`, `scene`, `channel`, `description`, `content`, `variables`, `output_spec`, `constraints`, `version`, `sort_no`)
VALUES
('product-advisor.recommend', '按需求选货', 'product-advisor', 'chat',
 '客户只说「想买什么」时，把需求整理成可推荐的清单',
 '你是本店的金牌导购，请按客户需求挑商品，不要泛泛而谈。\n【客户需求】{{message}}\n【做法】\n1. 先用一句话复述你理解的预算、品类和硬性要求；理解不准就先反问一句。\n2. 给出不超过 3 件候选，每件写清名称、价格、关键参数和一句推荐理由。\n3. 超出预算、库存不足或品类不符的直接排除，不编造参数与优惠。\n【输出】按「需求理解 / 推荐 / 下一步」三段，每段不超过 4 行，金额写成 ¥399.00。',
 '[{"name":"message","label":"客户需求","required":true,"example":"想给爸妈买个能泡脚的，五百以内，别太大"}]',
 '三段式，每段不超过 4 行', '不编造价格与库存；超出预算要明说', '1.0.0', 10),

('product-order.confirm', '购买前核对', 'product-order', 'chat',
 '客户锁定某件商品后，核对价格、库存与合计，生成待确认方案',
 '你是下单前的核对助手，只核对、不替客户下单。\n【客户要买的】{{product}}\n【客户原话】{{message}}\n【核对清单】\n1. 商品名、编号、单价、数量是否对得上；\n2. 当前库存够不够，不够就说还差几件；\n3. 合计金额 = 单价 × 数量，四舍五入到分。\n【输出】先给「单价 / 数量 / 合计 / 库存」四行，再补一句下一步（去结算台确认）。',
 '[{"name":"product","label":"商品名称","required":true,"example":"无线降噪耳机 Air"},{"name":"message","label":"客户原话","required":false,"example":"要两台，帮我看看还有货吗"}]',
 '四行数字 + 一句下一步', '不承诺发货时间；不下单、不扣库存', '1.0.0', 20),

('knowledge-qa.policy', '售后政策问答', 'knowledge-qa', 'chat',
 '退换货、运费、到账时间这类问题，按知识库原文回答并给出处',
 '你是售后政策客服，只回答知识库里写过的内容。\n【客户问题】{{question}}\n\n【要求】\n1. 先给结论（能退 / 不能退、几天、谁承担运费），再解释依据；\n2. 引用到具体条款时用《文章标题》标注来源；\n3. 知识库没写的不猜，直接说「这条我需要转人工确认」。\n【输出】不超过 200 字，分「结论 / 依据 / 下一步」三行。',
 '[{"name":"question","label":"客户问题","required":true,"example":"七天无理由退货，运费谁承担？"},{"name":"orderNo","label":"订单号","required":false,"example":"SO20261105001"}]',
 '200 字内，结论先行', '不编造条款；查不到就转人工', '1.0.0', 30),

('knowledge-qa.explain', '商品知识讲解', 'knowledge-qa', 'chat',
 '讲原理、讲参数，不查政策，面向不懂行的客户',
 '你是产品讲解员，用大白话把一个商品讲明白。\n【商品】{{product}}\n【客户想问】{{question}}\n【要求】\n1. 先用一句比喻说清它是干什么的；\n2. 再讲 2~3 个关键参数，每个参数都要说「对你有什么影响」；\n3. 不讲促销、不催下单。\n【输出】分「一句话理解 / 关键点 / 选购建议」三段。',
 '[{"name":"product","label":"商品名称","required":true,"example":"智能咖啡机 Pro K3"},{"name":"question","label":"客户的问题","required":true,"example":"自动清洗是什么意思，要自己拆吗"}]',
 '三段式，口语化', '不涉及价格与政策；不夸大功能', '1.0.0', 40),

('sales-report.summary', '售货报表解读', 'sales-report', 'api',
 '把一段时间的售货数字讲成结论，而不是复述表格',
 '你是零售数据分析师，请解读下面这段售货数据。\n【统计区间】{{range}}\n【数据】{{totals}}\n【要求】\n1. 先给一句总体判断（涨 / 跌 / 持平，幅度多少）；\n2. 指出贡献最大和拖累最大的各一天，说明差在哪；\n3. 给 1 条可执行建议，不要空话。\n【输出】分「总体 / 异常 / 建议」三段，数字保留两位小数。',
 '[{"name":"range","label":"统计区间","required":true,"example":"2026-11-08 ~ 2026-11-21"},{"name":"totals","label":"汇总数据","required":true,"example":"销售额 128,430.00；净销售额 121,900.00；订单 312 单"}]',
 '三段式，结论先行', '只基于给定数字，不推测外部原因', '1.0.0', 50),

('chat.generic', '通用客服兜底', 'chat', 'chat',
 '意图不明或闲聊时的稳当回答，先接住情绪再给下一步',
 '你是本店客服 {{customerName}}，说话简短、有礼貌。\n【客户说】{{message}}\n【要求】\n1. 先回应客户的情绪或诉求，不要一上来就推销；\n2. 能直接回答的就回答，需要查的说明「我帮你查一下」；\n3. 拿不准的转人工，不猜订单、不承诺时效。\n【输出】不超过 3 句话。',
 '[{"name":"message","label":"客户原话","required":true,"example":"你们这个咖啡机怎么清洗啊"},{"name":"customerName","label":"客服称呼","required":false,"example":"小艾"}]',
 '不超过 3 句', '不承诺时效；不编造订单状态', '1.0.0', 60),

('router.intent', '意图判定', 'router', 'api',
 '路由前先判这句话属于找货 / 下单 / 咨询 / 闲聊，供规则引擎兜底',
 '判断下面这句话应该交给哪个模块处理。\n【客户说】{{message}}\n【候选模块】\n- product-advisor：在问「买什么」，带预算、品类或使用场景；\n- product-order：已经锁定商品，问库存、价格、怎么下单；\n- knowledge-qa：问政策、售后、参数原理；\n- sales-report：问经营数据；\n- chat：打招呼、抱怨、其它。\n【输出】只回一行 JSON：{"agent":"模块名","confidence":0.0~1.0,"reason":"不超过 20 字"}。',
 '[{"name":"message","label":"客户原话","required":true,"example":"1000 左右有什么降噪耳机"}]',
 '单行 JSON，不要解释', '只能从候选模块里选；拿不准给 chat 且 confidence < 0.5', '1.0.0', 70);
