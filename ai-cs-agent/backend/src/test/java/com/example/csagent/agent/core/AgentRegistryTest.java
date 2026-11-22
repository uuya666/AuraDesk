package com.example.csagent.agent.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.csagent.agent.AgentTestFixtures.agent;
import static com.example.csagent.agent.AgentTestFixtures.registry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 注册表：发现、去重、排序、查找。
 *
 * <p>这里最要紧的是「id 重复直接启动失败」——静默覆盖会让请求打到别的实现上，
 * 上线后基本查不出来。
 */
class AgentRegistryTest {

    @Test
    @DisplayName("按 descriptor.order 排序，order 小的在前")
    void sortsByOrder() {
        AgentRegistry registry = registry(agent("chat", 90), agent("knowledge-qa", 10), agent("router", 0));

        assertThat(registry.all()).extracting(a -> a.descriptor().id())
                .containsExactly("router", "knowledge-qa", "chat");
        assertThat(registry.size()).isEqualTo(3);
    }

    @Test
    @DisplayName("id 重复：构造即失败，不做静默覆盖")
    void duplicateIdFailsFast() {
        assertThatThrownBy(() -> registry(agent("chat", 1), agent("chat", 2)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Agent id 重复");
    }

    @Test
    @DisplayName("require 找不到时抛 NOT_SUPPORTED，而不是 NPE")
    void requireUnknownAgent() {
        AgentRegistry registry = registry(agent("chat", 90));

        assertThat(registry.contains("chat")).isTrue();
        assertThat(registry.find("nope")).isEmpty();
        assertThatThrownBy(() -> registry.require("nope"))
                .isInstanceOf(AgentException.class)
                .satisfies(e -> assertThat(((AgentException) e).errorCode())
                        .isEqualTo(AgentErrorCode.NOT_SUPPORTED));
    }

    @Test
    @DisplayName("supporting 过滤掉明确拒绝的 Agent，异常视为拒绝")
    void supportingFiltersAndSwallowsErrors() {
        Agent broken = new Agent() {
            @Override
            public AgentDescriptor descriptor() {
                return new AgentDescriptor("broken", "broken", "", List.of(), 5);
            }

            @Override
            public boolean supports(AgentRequest request) {
                throw new IllegalStateException("boom");
            }

            @Override
            public AgentResponse invoke(AgentRequest request, AgentContext context) {
                return null;
            }
        };

        AgentRegistry registry = registry(agent("yes", 20), agent("no", 10, false), broken);
        List<Agent> supporting = registry.supporting(AgentRequest.of("随便"));

        assertThat(supporting).extracting(a -> a.descriptor().id()).containsExactly("yes");
    }
}
