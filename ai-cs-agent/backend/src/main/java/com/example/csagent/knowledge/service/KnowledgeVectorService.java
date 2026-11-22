package com.example.csagent.knowledge.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 知识库向量索引与检索：启动时把启用的文章写入 VectorStore，检索取 Top-K。
 *
 * <p>索引是快照，知识库增删改后必须 {@link #refresh()}，否则检索到的还是旧内容。
 */
@Service
public class KnowledgeVectorService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeVectorService.class);

    /** 检索命中的一条知识 */
    public record Hit(String title, String content, double score) {
    }

    /** 建索引时从 PG 读出来的一行，只取拼文档需要的四列 */
    private record ArticleRow(long id, String title, String category, String content) {
    }

    private final VectorStore vectorStore;
    private final JdbcTemplate pgJdbcTemplate;
    private final int topK;
    private final double similarityThreshold;
    private final int batchSize;
    private final Set<String> indexedIds = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean ready = new AtomicBoolean(false);

    public KnowledgeVectorService(VectorStore vectorStore,
                                  @Qualifier("pgJdbcTemplate") JdbcTemplate pgJdbcTemplate,
                                  @Value("${app.ai.rag.top-k:3}") int topK,
                                  @Value("${app.ai.rag.similarity-threshold:0.35}") double similarityThreshold,
                                  @Value("${app.ai.embedding.batch-size:8}") int batchSize) {
        this.vectorStore = vectorStore;
        this.pgJdbcTemplate = pgJdbcTemplate;
        this.topK = topK;
        this.similarityThreshold = similarityThreshold;
        this.batchSize = Math.max(1, batchSize);
    }

    /** 应用起来后建索引：此时数据库连接可用，且不会拖慢启动健康检查 */
    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        try {
            refresh();
        } catch (Exception e) {
            log.error("知识库向量索引失败，检索将回退到关键词模式", e);
        }
    }

    /** 重建索引：先删旧向量再全量写入（6 篇的量，全量重建最省心） */
    public synchronized void refresh() {
        if (!indexedIds.isEmpty()) {
            vectorStore.delete(new ArrayList<>(indexedIds));
            indexedIds.clear();
        }
        // 直接走 PG 的 JdbcTemplate，而不是注入 Mapper：init() 是自调用，
        // @DS 切面不生效，用 Mapper 的话启动建索引会读到 MySQL 里的旧文章
        List<ArticleRow> articles = pgJdbcTemplate.query(
                "SELECT id, title, category, content FROM knowledge_article WHERE enabled = 1 ORDER BY id",
                (rs, i) -> new ArticleRow(rs.getLong("id"), rs.getString("title"),
                        rs.getString("category"), rs.getString("content")));
        if (articles.isEmpty()) {
            ready.set(true);
            log.info("知识库为空，向量索引跳过");
            return;
        }

        List<Document> documents = new ArrayList<>(articles.size());
        for (ArticleRow article : articles) {
            String text = article.title() + "\n" + (article.content() == null ? "" : article.content());
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("title", article.title());
            metadata.put("content", article.content() == null ? "" : article.content());
            metadata.put("category", article.category() == null ? "" : article.category());
            metadata.put("type", "KNOWLEDGE");
            metadata.put("articleId", article.id());
            documents.add(Document.builder()
                    .id(String.valueOf(article.id()))
                    .text(text)
                    .metadata(metadata)
                    .build());
        }
        // 真实 embedding 接口有条数上限，分批写更稳（详见 ProductVectorService 同样处理）
        for (int i = 0; i < documents.size(); i += batchSize) {
            List<Document> batch = documents.subList(i, Math.min(i + batchSize, documents.size()));
            vectorStore.add(batch);
            batch.forEach(doc -> indexedIds.add(doc.getId()));
        }
        ready.set(true);
        log.info("知识库向量索引完成：{} 篇，维度 {}", documents.size(), vectorStore.getClass().getSimpleName());
    }

    public boolean isReady() {
        return ready.get();
    }

    /**
     * 语义检索。
     *
     * <p>相似度阈值别设太高：哈希向量的绝对分值偏低，0.1 左右能把「沾边」的都捞出来；
     * 换成真实 embedding 时可以调到 0.6~0.7。
     */
    public List<Hit> search(String keyword) {
        if (keyword == null || keyword.isBlank() || indexedIds.isEmpty()) {
            return List.of();
        }
        List<Document> documents = vectorStore.similaritySearch(SearchRequest.builder()
                .query(keyword)
                .topK(topK)
                .similarityThreshold(similarityThreshold)
                .build());
        if (documents == null || documents.isEmpty()) {
            return List.of();
        }
        List<Hit> hits = new ArrayList<>(documents.size());
        for (Document document : documents) {
            Map<String, Object> metadata = document.getMetadata();
            String title = String.valueOf(metadata.getOrDefault("title", "未命名"));
            String content = String.valueOf(metadata.getOrDefault("content", document.getText()));
            Double score = document.getScore();
            hits.add(new Hit(title, content, score == null ? 0 : score));
        }
        return hits;
    }

    public int indexedCount() {
        return indexedIds.size();
    }
}
