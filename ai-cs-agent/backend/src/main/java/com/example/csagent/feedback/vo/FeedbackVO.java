package com.example.csagent.feedback.vo;

import java.time.LocalDateTime;
import java.util.List;

public record FeedbackVO(
        Long id,
        Long customerId,
        String customerName,
        String title,
        String content,
        List<String> images,
        String status,
        String reply,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
