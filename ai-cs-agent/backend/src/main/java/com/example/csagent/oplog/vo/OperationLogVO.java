package com.example.csagent.oplog.vo;

import java.time.LocalDateTime;

/**
 * 操作日志展示对象。detail 是原始 JSON 字符串，前端做单行摘要 + 悬停看全文。
 */
public record OperationLogVO(
        Long id,
        Long operatorId,
        String operatorName,
        String operatorLevel,
        String module,
        String action,
        String detail,
        String uri,
        String httpMethod,
        String ip,
        String userAgent,
        Integer success,
        String errorMsg,
        Integer costMs,
        LocalDateTime createdAt
) {
}
