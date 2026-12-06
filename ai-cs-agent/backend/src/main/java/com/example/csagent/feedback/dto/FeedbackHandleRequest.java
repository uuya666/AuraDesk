package com.example.csagent.feedback.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FeedbackHandleRequest(

        @NotBlank(message = "状态不能为空")
        String status,

        @Size(max = 2000, message = "回复不能超过 2000 个字")
        String reply
) {
}
