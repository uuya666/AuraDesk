package com.example.csagent.feedback.service;

import com.example.csagent.common.PageResult;
import com.example.csagent.feedback.dto.FeedbackCreateRequest;
import com.example.csagent.feedback.dto.FeedbackHandleRequest;
import com.example.csagent.feedback.vo.FeedbackVO;

public interface FeedbackService {

    String uploadImage(Long customerId, String originalFilename, String contentType, byte[] data);

    FeedbackVO create(Long customerId, FeedbackCreateRequest request);

    PageResult<FeedbackVO> mine(Long customerId, int pageNum, int pageSize);

    PageResult<FeedbackVO> page(int pageNum, int pageSize, String status, String keyword);

    FeedbackVO detail(Long id, Long viewerId, boolean admin);

    FeedbackVO handle(Long id, FeedbackHandleRequest request);

    void delete(Long id);
}
