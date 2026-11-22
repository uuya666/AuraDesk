package com.example.csagent.ai.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 工具执行的超时与重试包装。
 *
 * <p>超时不抛异常而是伪造一条工具返回，避免中断整轮对话；
 * 写工具不重试，防止重复落库。
 */
public class ResilientToolCallingManager implements ToolCallingManager {

    private static final Logger log = LoggerFactory.getLogger(ResilientToolCallingManager.class);

    /** 超时/失败后回给模型的内容：让它自己组织话术，而不是把技术异常甩给客户 */
    private static final String BUSY = "系统繁忙，本次操作超时未完成，请稍后再试或转人工客服。";

    /** 有副作用的工具：失败或超时都不重试，避免重复建单 */
    private static final Set<String> NON_IDEMPOTENT = Set.of("createTicket");

    private static final int MAX_ATTEMPTS = 2;

    private final ToolCallingManager delegate;
    private final long timeoutMs;
    private final ExecutorService executor;

    public ResilientToolCallingManager(ToolCallingManager delegate, long timeoutMs) {
        this.delegate = delegate;
        this.timeoutMs = timeoutMs;
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "tool-exec");
            thread.setDaemon(true);
            return thread;
        };
        this.executor = Executors.newCachedThreadPool(factory);
    }

    @Override
    public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions chatOptions) {
        return delegate.resolveToolDefinitions(chatOptions);
    }

    @Override
    public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse chatResponse) {
        boolean retryable = isRetryable(chatResponse);

        for (int attempt = 1; attempt <= (retryable ? MAX_ATTEMPTS : 1); attempt++) {
            Future<ToolExecutionResult> future =
                    executor.submit(() -> delegate.executeToolCalls(prompt, chatResponse));
            try {
                return future.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                future.cancel(true);
                log.warn("工具执行超时（{}ms，第 {} 次），降级为「系统繁忙」", timeoutMs, attempt);
                return busyResult(prompt, chatResponse);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                log.warn("工具执行失败（第 {} 次）: {}", attempt, cause.getMessage());
                if (attempt == (retryable ? MAX_ATTEMPTS : 1)) {
                    return busyResult(prompt, chatResponse);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return busyResult(prompt, chatResponse);
            }
        }
        return busyResult(prompt, chatResponse);
    }

    /** 本轮只要有一个写工具，就整体不做重试（一次超时可能就是一次已经生效的写入） */
    private boolean isRetryable(ChatResponse chatResponse) {
        return chatResponse.getResults().stream()
                .map(Generation::getOutput)
                .filter(output -> output != null && !output.getToolCalls().isEmpty())
                .flatMap(output -> output.getToolCalls().stream())
                .noneMatch(call -> NON_IDEMPOTENT.contains(call.name()));
    }

    /**
     * 伪造工具返回：把每个 tool_call 都答成「系统繁忙」，让模型接着往下说。
     *
     * <p>格式必须和真实执行结果一致（assistant 的 tool_calls 后面紧跟一条 tool 消息），
     * 否则下一轮请求会被模型服务端以「tool 消息没有对应的 tool_calls」拒掉。
     */
    private ToolExecutionResult busyResult(Prompt prompt, ChatResponse chatResponse) {
        AssistantMessage assistantMessage = chatResponse.getResults().stream()
                .filter(g -> g.getOutput() != null && !g.getOutput().getToolCalls().isEmpty())
                .findFirst()
                .map(Generation::getOutput)
                .orElseThrow(() -> new IllegalStateException("No tool call requested by the chat model"));

        List<ToolResponseMessage.ToolResponse> responses = assistantMessage.getToolCalls().stream()
                .map(call -> new ToolResponseMessage.ToolResponse(call.id(), call.name(), BUSY))
                .toList();

        List<Message> history = new ArrayList<>(prompt.getInstructions());
        history.add(assistantMessage);
        history.add(ToolResponseMessage.builder().responses(responses).build());

        return ToolExecutionResult.builder().conversationHistory(history).build();
    }
}
