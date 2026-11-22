-- 05 · 重建向量表（换 embedding 模型时执行）
--
-- 背景：pgvector 的 embedding 列类型是 vector(N)，N 在建表时就固定了。
-- 从本地哈希向量（384）换到 text-embedding-v4（1024）后，旧表的列放不下新向量，
-- PgVectorStore 的 initializeSchema 只会「建表」，不会「改列」，因此必须先把旧表删掉，
-- 下次启动由 PgVectorStore 按 app.ai.rag.dimensions 重新建表，再全量重建索引。
--
-- 执行：
--   psql -h 127.0.0.1 -U postgres -d cs_agent_kb -f sql/05-rebuild-vector-tables.sql
--
-- 注意：这会丢掉两张表里的全部向量，但业务数据不受影响——
-- 知识库文章在 knowledge_article，商品在 MySQL 的 product，
-- 服务启动时（ApplicationReadyEvent）会重新向量化，几十条数据秒级完成。

DROP TABLE IF EXISTS knowledge_vector_store;
DROP TABLE IF EXISTS product_vector_store;

-- 校验：执行完这里应返回 0 行，启动服务后再查会看到 vector(1024) 的新表
SELECT tablename
FROM pg_tables
WHERE schemaname = 'public'
  AND tablename IN ('knowledge_vector_store', 'product_vector_store');
