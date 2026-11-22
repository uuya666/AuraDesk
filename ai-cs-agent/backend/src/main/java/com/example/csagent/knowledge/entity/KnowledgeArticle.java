package com.example.csagent.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 知识库文章
 */
@Data
@TableName("knowledge_article")
public class KnowledgeArticle {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    /** AFTER_SALE / LOGISTICS / INVOICE / MEMBER / PRODUCT */
    private String category;

    private String content;

    /** 逗号分隔，供简单关键词检索使用 */
    private String keywords;

    /** 1 启用 / 0 停用 */
    private Integer enabled;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
