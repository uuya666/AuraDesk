package com.example.csagent.agent.core;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

/**
 * 统一入参：所有 Agent 都只认这一个结构。
 *
 * <p>为什么既有 {@code input} 又有 {@code params}：<br>
 * 自然语言入口只填 input；后台按钮（「生成本周售货报表」）可以直接传
 * {@code params={startDate, endDate}}，不用让用户去写一句话，也不用为这类调用另开一套接口。
 *
 * @param input          用户原话 / 指令，必填
 * @param sessionId      会话标识，对话类 Agent 用来接上下文（可为空，空则视为一次性调用）
 * @param preferredAgent 指定 Agent，填了就跳过路由（调试、A/B、后台直达用）
 * @param params         结构化参数，优先级高于从 input 里解析出来的值
 * @param context        只读上下文：渠道、页面、用户等级等，Agent 不该修改它
 */
public record AgentRequest(

        @NotBlank(message = "input 不能为空")
        @Size(max = 2000, message = "input 长度不能超过 2000 个字符")
        String input,

        String sessionId,
        String preferredAgent,
        Map<String, Object> params,
        Map<String, Object> context
) {

    public AgentRequest {
        params = params == null ? Map.of() : Map.copyOf(params);
        context = context == null ? Map.of() : Map.copyOf(context);
    }

    /** 最简用法：只给一句话 */
    public static AgentRequest of(String input) {
        return new AgentRequest(input, null, null, Map.of(), Map.of());
    }

    public static AgentRequest of(String input, String sessionId) {
        return new AgentRequest(input, sessionId, null, Map.of(), Map.of());
    }

    public String text() {
        return input == null ? "" : input.trim();
    }

    public String param(String key) {
        Object value = params.get(key);
        return value == null ? null : String.valueOf(value);
    }

    public List<String> paramList(String key) {
        Object value = params.get(key);
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
