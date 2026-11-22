package com.example.csagent.ai.trace;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工具调用轨迹的内存存储（按 traceId 分组），供前端展示 Agent 的决策过程。
 */
@Component
public class ToolTraceStore {

    private static final Logger log = LoggerFactory.getLogger(ToolTraceStore.class);

    /** 最多保留多少条链路，防止内存无限增长 */
    private static final int MAX_TRACE_IDS = 500;

    private final Map<String, List<ToolTrace>> store = new ConcurrentHashMap<>();

    public void record(String traceId, String tool, String args, String result, long costMs) {
        if (traceId == null || traceId.isBlank()) {
            log.debug("没有 traceId，跳过轨迹记录: tool={}", tool);
            return;
        }
        if (store.size() > MAX_TRACE_IDS) {
            log.warn("工具轨迹缓存超过 {} 条链路，清空重建（演示实现，生产请用持久化存储）", MAX_TRACE_IDS);
            store.clear();
        }
        store.computeIfAbsent(traceId, k -> Collections.synchronizedList(new ArrayList<>()))
                .add(new ToolTrace(tool, args, result, costMs, System.currentTimeMillis()));
    }

    /** 返回不可变副本，避免调用方边遍历边被工具线程修改 */
    public List<ToolTrace> get(String traceId) {
        List<ToolTrace> traces = store.get(traceId);
        if (traces == null) {
            return List.of();
        }
        synchronized (traces) {
            return List.copyOf(traces);
        }
    }

    public void clear(String traceId) {
        if (traceId != null) {
            store.remove(traceId);
        }
    }
}
