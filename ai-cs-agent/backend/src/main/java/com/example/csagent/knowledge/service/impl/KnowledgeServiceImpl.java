package com.example.csagent.knowledge.service.impl;

import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.csagent.common.BizException;
import com.example.csagent.common.Dicts;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.config.PostgresConfig;
import com.example.csagent.knowledge.dto.KnowledgeSaveRequest;
import com.example.csagent.knowledge.entity.KnowledgeArticle;
import com.example.csagent.knowledge.mapper.KnowledgeArticleMapper;
import com.example.csagent.knowledge.service.KnowledgeService;
import com.example.csagent.knowledge.service.KnowledgeVectorService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识库服务实现：增删改后同步刷新向量索引。
 *
 * <p>类上的 {@code @DS("pg")} 让这个业务域整体跑在 PostgreSQL 上：
 * Mapper 还是原来那套 MyBatis-Plus 写法，SQL 由 dynamic-datasource 路由到 PG，
 * 其他模块（订单、商品、会话）继续走默认的 MySQL，互不影响。
 */
@Service
@DS(PostgresConfig.PG_DATASOURCE)
public class KnowledgeServiceImpl implements KnowledgeService {

    private final KnowledgeArticleMapper knowledgeArticleMapper;
    private final KnowledgeVectorService knowledgeVectorService;

    public KnowledgeServiceImpl(KnowledgeArticleMapper knowledgeArticleMapper,
                                KnowledgeVectorService knowledgeVectorService) {
        this.knowledgeArticleMapper = knowledgeArticleMapper;
        this.knowledgeVectorService = knowledgeVectorService;
    }

    /** 后台列表：支持关键词与分类筛选 */
    @Override
    public List<KnowledgeArticle> list(String keyword, String category) {
        LambdaQueryWrapper<KnowledgeArticle> wrapper = Wrappers.lambdaQuery(KnowledgeArticle.class)
                .eq(StringUtils.hasText(category), KnowledgeArticle::getCategory, category)
                .orderByDesc(KnowledgeArticle::getUpdatedAt);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(q -> q.like(KnowledgeArticle::getTitle, keyword)
                    .or().like(KnowledgeArticle::getKeywords, keyword)
                    .or().like(KnowledgeArticle::getContent, keyword));
        }
        return knowledgeArticleMapper.selectList(wrapper);
    }

    @Override
    public KnowledgeArticle require(Long id) {
        KnowledgeArticle article = id == null ? null : knowledgeArticleMapper.selectById(id);
        if (article == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库文章不存在: " + id);
        }
        return article;
    }

    @Override
    public KnowledgeArticle create(KnowledgeSaveRequest request) {
        checkCategory(request.category());
        KnowledgeArticle article = new KnowledgeArticle();
        article.setTitle(request.title().trim());
        article.setCategory(request.category());
        article.setContent(request.content());
        article.setKeywords(request.keywords());
        article.setEnabled(request.enabled() == null ? 1 : request.enabled());
        knowledgeArticleMapper.insert(article);
        knowledgeVectorService.refresh();   // 向量索引是快照，改完要重建，否则 AI 还在引用旧内容
        return knowledgeArticleMapper.selectById(article.getId());
    }

    @Override
    public KnowledgeArticle update(Long id, KnowledgeSaveRequest request) {
        require(id);
        checkCategory(request.category());
        KnowledgeArticle article = new KnowledgeArticle();
        article.setId(id);
        article.setTitle(request.title().trim());
        article.setCategory(request.category());
        article.setContent(request.content());
        article.setKeywords(request.keywords());
        article.setEnabled(request.enabled() == null ? 1 : request.enabled());
        knowledgeArticleMapper.updateById(article);
        knowledgeVectorService.refresh();
        return knowledgeArticleMapper.selectById(id);
    }

    @Override
    public void delete(Long id) {
        require(id);
        knowledgeArticleMapper.deleteById(id);
        knowledgeVectorService.refresh();
    }

    /**
     * 关键词检索：把用户问题拆成若干关键词，命中标题/关键词/正文任意一处即算相关。
     *
     * @param keyword 检索词，可以是「退货 运费」这样的多词组合
     * @param limit   最多返回几条，建议 3
     */
    @Override
    public List<KnowledgeArticle> search(String keyword, int limit) {
        if (!StringUtils.hasText(keyword)) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        for (String token : keyword.trim().split("[\\s,，;；、]+")) {
            if (StringUtils.hasText(token)) {
                tokens.add(token.trim());
            }
        }
        if (tokens.isEmpty()) {
            return List.of();
        }

        LambdaQueryWrapper<KnowledgeArticle> wrapper = Wrappers.lambdaQuery(KnowledgeArticle.class)
                .eq(KnowledgeArticle::getEnabled, 1);

        wrapper.and(q -> {
            for (int i = 0; i < tokens.size(); i++) {
                if (i > 0) {
                    q.or();
                }
                String token = tokens.get(i);
                q.like(KnowledgeArticle::getTitle, token)
                        .or().like(KnowledgeArticle::getKeywords, token)
                        .or().like(KnowledgeArticle::getContent, token);
            }
        });

        int safeLimit = Math.max(1, Math.min(limit, 10));
        wrapper.last("LIMIT " + safeLimit);
        return knowledgeArticleMapper.selectList(wrapper);
    }

    private void checkCategory(String category) {
        if (!Dicts.contains(Dicts.KNOWLEDGE_CATEGORY, category)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法的知识库分类: " + category);
        }
    }
}
