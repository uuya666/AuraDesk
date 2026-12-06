package com.example.csagent.feedback.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("feedback")
public class Feedback {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long customerId;

    private String customerName;

    private String title;

    private String content;

    /** JSON 数组字符串，例如 [" /uploads/feedback/1/a.jpg "] */
    private String images;

    /** PENDING / PROCESSING / RESOLVED / CLOSED */
    private String status;

    private String reply;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
