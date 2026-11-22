package com.example.csagent.ai.trace;

/**
 * 一次工具调用的轨迹记录。前端右侧「AI 决策面板」展示的就是它。
 *
 * @param tool      工具名（@Tool 的方法名）
 * @param args      入参 JSON
 * @param result    工具返回给模型的内容（可能被截断）
 * @param costMs    本次工具执行耗时
 * @param timestamp 发生时间（毫秒时间戳）
 */
public record ToolTrace(String tool, String args, String result, long costMs, long timestamp) {
}
