package com.example.csagent.chat.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.csagent.ai.vo.TokenUsageVO;
import com.example.csagent.chat.entity.ChatMessage;
import com.example.csagent.chat.entity.Conversation;
import com.example.csagent.chat.mapper.ChatMessageMapper;
import com.example.csagent.chat.mapper.ConversationMapper;
import com.example.csagent.chat.service.ConversationService;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.service.CustomerService;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.UUID;

/**
 * 会话与消息：ChatMemory 决定模型记得多少，chat_message 决定页面能翻多久。
 */
@Service
public class ConversationServiceImpl implements ConversationService {

    private final ConversationMapper conversationMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final CustomerService customerService;
    private final ChatMemory chatMemory;

    public ConversationServiceImpl(ConversationMapper conversationMapper,
                                   ChatMessageMapper chatMessageMapper,
                                   CustomerService customerService,
                                   ChatMemory chatMemory) {
        this.conversationMapper = conversationMapper;
        this.chatMessageMapper = chatMessageMapper;
        this.customerService = customerService;
        this.chatMemory = chatMemory;
    }

    /**
     * 拿到（或创建）会话。
     *
     * @param customerId     客户ID，必须存在
     * @param conversationId 前端传的会话ID，为空则新建
     * @param firstMessage   用于生成会话标题
     */
    @Override
    public Conversation ensure(Long customerId, String conversationId, String firstMessage) {
        Customer customer = customerService.require(customerId);

        if (!StringUtils.hasText(conversationId)) {
            Conversation conversation = new Conversation();
            conversation.setConversationId("conv-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
            conversation.setCustomerId(customerId);
            conversation.setTitle(buildTitle(firstMessage, customer.getName()));
            conversation.setStatus("ACTIVE");
            conversationMapper.insert(conversation);
            return conversationMapper.selectById(conversation.getId());
        }

        Conversation exists = findByConversationId(conversationId);
        if (exists == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在: " + conversationId);
        }
        if (!exists.getCustomerId().equals(customerId)) {
            // 不暴露「这个会话属于别人」，统一按不存在处理
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在: " + conversationId);
        }
        return exists;
    }

    @Override
    public Conversation findByConversationId(String conversationId) {
        if (!StringUtils.hasText(conversationId)) {
            return null;
        }
        return conversationMapper.selectOne(Wrappers.lambdaQuery(Conversation.class)
                .eq(Conversation::getConversationId, conversationId)
                .last("LIMIT 1"));
    }

    @Override
    public List<Conversation> listByCustomer(Long customerId) {
        return conversationMapper.selectList(Wrappers.lambdaQuery(Conversation.class)
                .eq(Conversation::getCustomerId, customerId)
                .orderByDesc(Conversation::getUpdatedAt)
                .orderByDesc(Conversation::getId));
    }

    @Override
    public List<ChatMessage> messages(String conversationId) {
        return chatMessageMapper.selectList(Wrappers.lambdaQuery(ChatMessage.class)
                .eq(ChatMessage::getConversationId, conversationId)
                .orderByAsc(ChatMessage::getId));
    }

    @Override
    public void saveMessage(String conversationId, String role, String content, String traceId, Integer costMs) {
        saveMessage(conversationId, role, content, traceId, costMs, null);
    }

    @Override
    public void saveMessage(String conversationId, String role, String content, String traceId,
                            Integer costMs, TokenUsageVO usage) {
        saveMessage(conversationId, role, content, traceId, costMs, usage, 0);
    }

    @Override
    public void saveMessage(String conversationId, String role, String content, String traceId,
                            Integer costMs, TokenUsageVO usage, int toolCalls) {
        saveMessage(conversationId, role, content, traceId, costMs, usage, toolCalls, null);
    }

    @Override
    public void saveMessage(String conversationId, String role, String content, String traceId,
                            Integer costMs, TokenUsageVO usage, int toolCalls, String toolNames) {
        ChatMessage message = new ChatMessage();
        message.setConversationId(conversationId);
        message.setRole(role);
        message.setContent(content);
        message.setTraceId(traceId);
        message.setCostMs(costMs);
        message.setToolCalls(toolCalls);
        message.setToolNames(toolNames != null && !toolNames.isBlank() ? toolNames : null);
        if (usage != null) {
            message.setPromptTokens(usage.promptTokens());
            message.setCompletionTokens(usage.completionTokens());
            message.setTotalTokens(usage.totalTokens());
        }
        chatMessageMapper.insert(message);
    }

    /**
     * 删除会话：同时清理落库消息与模型记忆，否则下次用同一个 conversationId
     * 还能「想起」已经删掉的对话（初学者最容易踩的坑）。
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void clear(String conversationId) {
        if (findByConversationId(conversationId) == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "会话不存在: " + conversationId);
        }
        chatMessageMapper.delete(Wrappers.lambdaQuery(ChatMessage.class)
                .eq(ChatMessage::getConversationId, conversationId));
        conversationMapper.delete(Wrappers.lambdaQuery(Conversation.class)
                .eq(Conversation::getConversationId, conversationId));
        chatMemory.clear(conversationId);
    }

    /**
     * 清空某个客户的全部会话。
     *
     * <p>只按 customerId 限定作用域，避免误删其他客户数据；会话消息、
     * conversation 记录与 ChatMemory 必须在同一事务中一起删除。
     *
     * @return 实际删除的会话数量
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int clearAllByCustomer(Long customerId) {
        customerService.require(customerId);

        List<Conversation> conversations = listByCustomer(customerId);
        if (conversations.isEmpty()) {
            return 0;
        }

        List<String> conversationIds = conversations.stream()
                .map(Conversation::getConversationId)
                .toList();

        chatMessageMapper.delete(Wrappers.lambdaQuery(ChatMessage.class)
                .in(ChatMessage::getConversationId, conversationIds));
        conversationMapper.delete(Wrappers.lambdaQuery(Conversation.class)
                .eq(Conversation::getCustomerId, customerId));
        conversationIds.forEach(chatMemory::clear);

        return conversationIds.size();
    }

    private String buildTitle(String firstMessage, String customerName) {
        if (!StringUtils.hasText(firstMessage)) {
            return customerName + " 的会话";
        }
        String cleaned = firstMessage.trim().replaceAll("\\s+", " ");
        return cleaned.length() <= 20 ? cleaned : cleaned.substring(0, 20) + "…";
    }
}
