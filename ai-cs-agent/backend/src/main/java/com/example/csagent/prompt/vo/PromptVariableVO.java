package com.example.csagent.prompt.vo;

/**
 * 提示词变量定义。
 *
 * @param name     占位符名，对应正文里的 {{name}}
 * @param label    给人看的字段名
 * @param required 是否必填；选填留空时渲染成空串
 * @param example  输入框的占位提示
 */
public record PromptVariableVO(String name, String label, Boolean required, String example) {

    public boolean isRequired() {
        return required == null || required;
    }

    public String labelOrName() {
        return label == null || label.isBlank() ? name : label;
    }
}
