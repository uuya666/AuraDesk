package com.example.csagent.agent.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 新增路由规则的请求体。
 *
 * <p>与内部模型 {@code RoutingRule} 分开，是为了让 {@code enabled} / {@code priority}
 * 有默认值——前端只想「加一条规则」时不用关心这两个字段该填什么。
 */
public record RoutingRuleRequest(

        @NotBlank(message = "id 不能为空")
        @Size(max = 64, message = "id 最长 64 字符")
        String id,

        @Size(max = 64, message = "name 最长 64 字符")
        String name,

        @NotBlank(message = "targetAgent 不能为空")
        String targetAgent,

        @Min(value = 0, message = "priority 不能为负")
        @Max(value = 1000, message = "priority 最大 1000")
        Integer priority,

        Boolean enabled,

        List<String> keywords,

        String regex,

        @Size(max = 200, message = "description 最长 200 字符")
        String description
) {

    public Integer priorityOrDefault() {
        return priority == null ? 50 : priority;
    }

    public boolean enabledOrDefault() {
        return enabled == null || enabled;
    }
}
