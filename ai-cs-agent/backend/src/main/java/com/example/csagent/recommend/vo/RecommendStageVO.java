package com.example.csagent.recommend.vo;

/**
 * 智能体的执行轨迹：一条链路一行，方便运营看懂「为什么只剩这几个」。
 *
 * @param name       阶段名，如「需求解析」「严格匹配」「放宽预算」
 * @param candidates 本阶段拿到的候选数
 * @param kept       通过约束保留的数量
 * @param note       人话说明，失败时写原因
 */
public record RecommendStageVO(String name, int candidates, int kept, String note) {
}
