package com.example.csagent.ai.vo;

/**
 * 模型连通性检查结果
 *
 * @param status    UP 正常 / DOWN 异常
 * @param model     当前使用的模型名
 * @param latencyMs 一次最小请求的往返耗时
 * @param message   补充说明（失败时是错误原因）
 */
public record AiHealthVO(String status, String model, long latencyMs, String message) {
}
