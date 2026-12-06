package com.example.csagent.feedback.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record FeedbackCreateRequest(

        @NotBlank(message = "标题不能为空")
        @Size(max = 120, message = "标题不能超过 120 个字")
        String title,

        @NotBlank(message = "内容不能为空")
        @Size(max = 4000, message = "内容不能超过 4000 个字")
        String content,

        List<String> images
) {
}
