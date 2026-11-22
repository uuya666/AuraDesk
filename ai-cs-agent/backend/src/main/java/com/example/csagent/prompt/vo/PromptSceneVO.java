package com.example.csagent.prompt.vo;

/**
 * 场景分组，供前端做筛选标签。
 *
 * @param scene 场景标识
 * @param label 中文名
 * @param count 该场景下已发布的模板数
 */
public record PromptSceneVO(String scene, String label, int count) {
}
