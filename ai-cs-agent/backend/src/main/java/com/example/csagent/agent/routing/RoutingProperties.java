package com.example.csagent.agent.routing;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 路由配置：默认 Agent + 规则列表。
 *
 * <p>用可变 POJO 而不是 record 绑定：YAML 里没写 {@code enabled} 时要是 true，
 * record 无法表达「缺省值」，会静默把规则全变成停用。
 */
@Component
@ConfigurationProperties(prefix = "app.agent.routing")
public class RoutingProperties {

    /** 所有规则都不命中时交给谁 */
    private String defaultAgent = "chat";

    /** 是否把请求里的 params / context 一起纳入关键词匹配 */
    private boolean matchParamsAndContext = true;

    private List<Rule> rules = new ArrayList<>();

    public String getDefaultAgent() {
        return defaultAgent;
    }

    public void setDefaultAgent(String defaultAgent) {
        this.defaultAgent = defaultAgent;
    }

    public boolean isMatchParamsAndContext() {
        return matchParamsAndContext;
    }

    public void setMatchParamsAndContext(boolean matchParamsAndContext) {
        this.matchParamsAndContext = matchParamsAndContext;
    }

    public List<Rule> getRules() {
        return rules;
    }

    public void setRules(List<Rule> rules) {
        this.rules = rules == null ? new ArrayList<>() : rules;
    }

    /** YAML 里的一条规则 */
    public static class Rule {
        private String id;
        private String name;
        private String target;
        private int priority = 50;
        private boolean enabled = true;
        private List<String> keywords = new ArrayList<>();
        private String regex;
        private String description;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getTarget() {
            return target;
        }

        public void setTarget(String target) {
            this.target = target;
        }

        public int getPriority() {
            return priority;
        }

        public void setPriority(int priority) {
            this.priority = priority;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public List<String> getKeywords() {
            return keywords;
        }

        public void setKeywords(List<String> keywords) {
            this.keywords = keywords == null ? new ArrayList<>() : keywords;
        }

        public String getRegex() {
            return regex;
        }

        public void setRegex(String regex) {
            this.regex = regex;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }
    }
}
