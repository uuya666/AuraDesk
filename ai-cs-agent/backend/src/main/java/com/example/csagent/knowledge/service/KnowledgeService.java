package com.example.csagent.knowledge.service;

import com.example.csagent.knowledge.dto.KnowledgeSaveRequest;
import com.example.csagent.knowledge.entity.KnowledgeArticle;

import java.util.List;

/**
 * 知识库服务：文章维护与检索。
 *
 * <p>检索按 {@code app.ai.rag.mode} 走向量或关键词，语义由 {@link KnowledgeVectorService} 承担。
 */
public interface KnowledgeService {

    List<KnowledgeArticle> list(String keyword, String category);

    /** 取文章实体，不存在抛 404 */
    KnowledgeArticle require(Long id);

    KnowledgeArticle create(KnowledgeSaveRequest request);

    KnowledgeArticle update(Long id, KnowledgeSaveRequest request);

    /** 删除同时移除向量索引里的条目 */
    void delete(Long id);

    /** AI 工具入口：按问题检索最相关的 limit 篇 */
    List<KnowledgeArticle> search(String keyword, int limit);
}
