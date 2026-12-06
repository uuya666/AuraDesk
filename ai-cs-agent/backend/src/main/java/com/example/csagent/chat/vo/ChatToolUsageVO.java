package com.example.csagent.chat.vo;

/**
 * 「用了哪些工具」列表的一行：工具方法名 + 该区间内的调用次数。
 *
 * <p>次数按实际调用累计（同一轮里调两次算两次），所以所有行加起来等于
 * 指标卡里的「工具调用」总数。占比由前端按总数算，避免两端各算一遍。
 *
 * @param name  工具方法名（@Tool 的方法名，如 searchKnowledge）
 * @param calls 区间内调用次数
 */
public record ChatToolUsageVO(String name, long calls) {
}
