package com.example.csagent.prompt.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 提示词模板。
 *
 * <p>一行 = 一个模板的当前生效版本；{@code content} 里用 <code>{{name}}</code> 占位，
 * {@code variables} 存变量定义（JSON 数组）。渲染只做替换，不做条件与循环。
 */
@Data
@TableName("prompt_template")
public class PromptTemplate {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 唯一标识，如 product-advisor.recommend */
    private String promptKey;

    private String name;

    /** 适用场景 / 智能体：product-advisor / knowledge-qa / chat … */
    private String scene;

    /** chat / api / all */
    private String channel;

    private String description;

    /** 提示词正文，变量写 {{name}} */
    private String content;

    /** 变量定义 JSON：[{"name","label","required","example"}] */
    private String variables;

    private String outputSpec;

    private String constraints;

    private String version;

    /** DRAFT / PUBLISHED / ARCHIVED */
    private String status;

    private Integer sortNo;

    private Integer useCount;

    private String changeNote;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
