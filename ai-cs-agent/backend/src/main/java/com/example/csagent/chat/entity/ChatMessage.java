package com.example.csagent.chat.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话消息（落库版本，用于历史回放；AI 的上下文记忆由 ChatMemory 维护）
 */
@Data
@TableName("chat_message")
public class ChatMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String conversationId;

    /** user / assistant */
    private String role;

    private String content;

    private String traceId;

    /** 本轮发生的工具调用次数（落库时由 AgentServiceImpl 统计 traceStore 大小写入） */
    private Integer toolCalls;

    /**
     * 本轮调用过的工具方法名，按实际调用顺序用英文逗号拼接，重复调用保留。
     * 右侧「会话指标统计」的「工具调用」列表靠它聚合出「用了哪些工具」；老消息为空。
     */
    private String toolNames;

    private Integer costMs;

    /** 本轮 Prompt 消耗的 token（模型没返回 usage 时为空） */
    private Integer promptTokens;

    /** 本轮回答消耗的 token */
    private Integer completionTokens;

    /** 本轮总 token */
    private Integer totalTokens;

    private LocalDateTime createdAt;
}
