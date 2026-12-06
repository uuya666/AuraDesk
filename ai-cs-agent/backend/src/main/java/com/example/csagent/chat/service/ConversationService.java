package com.example.csagent.chat.service;

import com.example.csagent.ai.vo.TokenUsageVO;
import com.example.csagent.chat.entity.ChatMessage;
import com.example.csagent.chat.entity.Conversation;

import java.util.List;

/**
 * 会话服务：会话创建/查询、消息落库与清空。
 *
 * <p>会话表存摘要（标题、最后一条消息、条数），全文在 chat_message；
 * 清空会话时同步清 Spring AI 的 ChatMemory，避免模型还记得已删的上下文。
 */
public interface ConversationService {

    /** 按 conversationId 取会话，没有就按客户与首句建一个 */
    Conversation ensure(Long customerId, String conversationId, String firstMessage);

    Conversation findByConversationId(String conversationId);

    List<Conversation> listByCustomer(Long customerId);

    List<ChatMessage> messages(String conversationId);

    void saveMessage(String conversationId, String role, String content, String traceId, Integer costMs);

    void saveMessage(String conversationId, String role, String content, String traceId,
                     Integer costMs, TokenUsageVO usage);

    void saveMessage(String conversationId, String role, String content, String traceId,
                     Integer costMs, TokenUsageVO usage, int toolCalls);

    /**
     * 落库一条消息，并带上本轮调用过的工具方法名（「工具调用」列表的数据源）。
     *
     * @param toolNames 方法名按调用顺序、英文逗号拼接（重复调用保留）；没有工具调用时传 null
     */
    void saveMessage(String conversationId, String role, String content, String traceId,
                     Integer costMs, TokenUsageVO usage, int toolCalls, String toolNames);

    void clear(String conversationId);

    int clearAllByCustomer(Long customerId);
}
