-- =====================================================================
-- 知识库独立库（PostgreSQL 16 + pgvector）
--
-- 定位：业务主数据仍在 MySQL（cs_agent），只有「知识库文章 + 向量」放这里。
-- 用法（本机实例 G:\develop\16，端口 5432）：
--   psql -h 127.0.0.1 -U postgres -d cs_agent_kb -f sql/04-knowledge-pg.sql
--
-- 与 MySQL 版的差异：
--   AUTO_INCREMENT      → BIGSERIAL
--   TINYINT             → SMALLINT（PG 没有 tinyint）
--   DATETIME ON UPDATE  → 触发器（PG 不支持列级 ON UPDATE）
--   utf8mb4             → 库级 UTF8（建库时指定，表不用再写）
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS vector;

-- ---------------------------------------------------------------------
-- 1. 知识库文章
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS knowledge_article
(
    id         BIGSERIAL    PRIMARY KEY,
    title      VARCHAR(120) NOT NULL,
    category   VARCHAR(30)  NOT NULL,
    content    TEXT         NOT NULL,
    keywords   VARCHAR(255),
    enabled    SMALLINT     NOT NULL DEFAULT 1,
    created_at TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at TIMESTAMP    NOT NULL DEFAULT now()
);

COMMENT ON TABLE knowledge_article IS '知识库文章（AI 检索后作为上下文注入）';
COMMENT ON COLUMN knowledge_article.category IS 'AFTER_SALE 售后 / LOGISTICS 物流 / INVOICE 发票 / MEMBER 会员 / PRODUCT 产品';
COMMENT ON COLUMN knowledge_article.enabled IS '1 启用 / 0 停用';

CREATE INDEX IF NOT EXISTS idx_knowledge_category ON knowledge_article (category);

-- updated_at 自动刷新：MySQL 靠 ON UPDATE CURRENT_TIMESTAMP，PG 只能上触发器
CREATE OR REPLACE FUNCTION touch_updated_at() RETURNS trigger AS
$$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_knowledge_updated_at ON knowledge_article;
CREATE TRIGGER trg_knowledge_updated_at
    BEFORE UPDATE
    ON knowledge_article
    FOR EACH ROW
EXECUTE FUNCTION touch_updated_at();

-- ---------------------------------------------------------------------
-- 2. 向量表
--
-- 这两张表由 Spring AI 的 PgVectorStore 在启动时自动创建（initializeSchema=true），
-- 这里写出来只是让结构可见，手工建也能用（表名与 application.yml 的配置要一致）：
--
--   CREATE TABLE IF NOT EXISTS knowledge_vector_store
--   (
--       id        uuid PRIMARY KEY DEFAULT gen_random_uuid(),
--       content   text,
--       metadata  jsonb,
--       embedding vector(384)
--   );
--   CREATE INDEX IF NOT EXISTS knowledge_vector_store_embedding_idx
--       ON knowledge_vector_store USING hnsw (embedding vector_cosine_ops);
--
-- 维度 384 与 LocalEmbeddingModel 对齐；换成 1024 维的真实 embedding 时，
-- 同步改 app.ai.rag.dimensions 并重建这两张表。
-- ---------------------------------------------------------------------

-- ---------------------------------------------------------------------
-- 3. 现有 MySQL 数据迁移
--
-- 迁移脚本见 tools/migrate-knowledge-to-pg.py（读 MySQL、写 PG，
-- 保持 id 不变，序列会自动对齐到 max(id)）。
-- ---------------------------------------------------------------------
