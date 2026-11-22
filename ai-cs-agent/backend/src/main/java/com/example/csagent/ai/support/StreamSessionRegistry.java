package com.example.csagent.ai.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 正在生成中的流式会话登记簿，供「停止生成」按 traceId 取消订阅。
 *
 * <p>只放内存；完成、异常、超时都必须 remove，否则 Map 只增不减。
 */
@Component
public class StreamSessionRegistry {

    private static final Logger log = LoggerFactory.getLogger(StreamSessionRegistry.class);

    /**
     * @param emitter  该轮的 SSE 连接，用于给前端补一条 canceled 事件
     * @param disposable 上游订阅句柄，dispose 后不再有 delta
     * @param onCancel 取消后的收尾动作（落库已生成的部分、关流）
     */
    public record StreamSession(SseEmitter emitter, Disposable disposable, Runnable onCancel) {
    }

    private final Map<String, StreamSession> sessions = new ConcurrentHashMap<>();

    public void register(String traceId, StreamSession session) {
        sessions.put(traceId, session);
    }

    public void remove(String traceId) {
        sessions.remove(traceId);
    }

    /**
     * 取消某轮流式生成。
     *
     * @return true 表示确实有这一轮在跑并已停止；false 表示它已经结束了（或 traceId 不对）
     */
    public boolean cancel(String traceId) {
        if (traceId == null) {
            return false;
        }
        StreamSession session = sessions.remove(traceId);
        if (session == null) {
            log.debug("取消时没找到正在生成的流, traceId={}, 当前在跑 {} 条：{}", traceId, sessions.size(), sessions.keySet());
            return false;
        }
        try {
            session.disposable().dispose();
        } catch (Exception e) {
            log.debug("停止上游订阅时出错（可能已结束）: {}", e.getMessage());
        }
        try {
            session.onCancel().run();
        } catch (Exception e) {
            log.warn("取消后的收尾动作失败, traceId={}", traceId, e);
        }
        return true;
    }

    /** 当前正在生成的流数量，调试用 */
    public int activeCount() {
        return sessions.size();
    }
}
