package com.example.csagent.feedback.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.csagent.common.BizException;
import com.example.csagent.common.Dicts;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.common.PageParams;
import com.example.csagent.common.PageResult;
import com.example.csagent.common.storage.AvatarStorage;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.service.CustomerService;
import com.example.csagent.feedback.dto.FeedbackCreateRequest;
import com.example.csagent.feedback.dto.FeedbackHandleRequest;
import com.example.csagent.feedback.entity.Feedback;
import com.example.csagent.feedback.mapper.FeedbackMapper;
import com.example.csagent.feedback.service.FeedbackService;
import com.example.csagent.feedback.vo.FeedbackVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class FeedbackServiceImpl implements FeedbackService {

    private static final int MAX_IMAGES = 6;
    private static final TypeReference<List<String>> URLS = new TypeReference<>() {
    };

    private final FeedbackMapper feedbackMapper;
    private final CustomerService customerService;
    private final AvatarStorage avatarStorage;
    private final ObjectMapper objectMapper;

    public FeedbackServiceImpl(FeedbackMapper feedbackMapper,
                               CustomerService customerService,
                               AvatarStorage avatarStorage,
                               ObjectMapper objectMapper) {
        this.feedbackMapper = feedbackMapper;
        this.customerService = customerService;
        this.avatarStorage = avatarStorage;
        this.objectMapper = objectMapper;
    }

    @Override
    public String uploadImage(Long customerId, String originalFilename, String contentType, byte[] data) {
        return avatarStorage.storeIn("feedback", customerId, originalFilename, contentType, data);
    }

    @Override
    public FeedbackVO create(Long customerId, FeedbackCreateRequest request) {
        Customer customer = customerService.require(customerId);
        Feedback row = new Feedback();
        row.setCustomerId(customer.getId());
        row.setCustomerName(customer.getName());
        row.setTitle(request.title().trim());
        row.setContent(request.content().trim());
        row.setImages(writeImages(sanitizeImages(request.images())));
        row.setStatus("PENDING");
        row.setCreatedAt(LocalDateTime.now());
        row.setUpdatedAt(LocalDateTime.now());
        feedbackMapper.insert(row);
        return toVo(row);
    }

    @Override
    public PageResult<FeedbackVO> mine(Long customerId, int pageNum, int pageSize) {
        return query(pageNum, pageSize, null, null, customerId);
    }

    @Override
    public PageResult<FeedbackVO> page(int pageNum, int pageSize, String status, String keyword) {
        return query(pageNum, pageSize, status, keyword, null);
    }

    @Override
    public FeedbackVO detail(Long id, Long viewerId, boolean admin) {
        Feedback row = require(id);
        if (!admin && !row.getCustomerId().equals(viewerId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能查看自己提交的反馈");
        }
        return toVo(row);
    }

    @Override
    public FeedbackVO handle(Long id, FeedbackHandleRequest request) {
        Feedback row = require(id);
        String status = request.status() == null ? "" : request.status().trim().toUpperCase();
        if (!Dicts.contains(Dicts.FEEDBACK_STATUS, status)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "无效的处理状态");
        }
        row.setStatus(status);
        row.setReply(StringUtils.hasText(request.reply()) ? request.reply().trim() : null);
        row.setUpdatedAt(LocalDateTime.now());
        feedbackMapper.updateById(row);
        return toVo(row);
    }

    @Override
    public void delete(Long id) {
        require(id);
        feedbackMapper.deleteById(id);
    }

    private PageResult<FeedbackVO> query(int pageNum, int pageSize, String status, String keyword, Long customerId) {
        int safePageNum = PageParams.pageNum(pageNum);
        int safePageSize = PageParams.pageSize(pageSize);
        LambdaQueryWrapper<Feedback> wrapper = Wrappers.lambdaQuery(Feedback.class)
                .eq(customerId != null, Feedback::getCustomerId, customerId)
                .eq(StringUtils.hasText(status), Feedback::getStatus, status)
                .orderByDesc(Feedback::getCreatedAt);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(q -> q.like(Feedback::getTitle, kw)
                    .or().like(Feedback::getContent, kw)
                    .or().like(Feedback::getCustomerName, kw));
        }
        IPage<Feedback> result = feedbackMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<FeedbackVO> list = result.getRecords().stream().map(this::toVo).toList();
        return PageResult.of(list, result.getTotal(), safePageNum, safePageSize);
    }

    private Feedback require(Long id) {
        Feedback row = id == null ? null : feedbackMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "反馈不存在");
        }
        return row;
    }

    private List<String> sanitizeImages(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String item : raw) {
            if (!StringUtils.hasText(item)) {
                continue;
            }
            String url = item.trim();
            if (!(url.startsWith("/uploads/feedback/") || url.contains("/feedback/"))) {
                throw new BizException(ErrorCode.BAD_REQUEST, "图片地址无效，请重新上传");
            }
            out.add(url);
            if (out.size() > MAX_IMAGES) {
                throw new BizException(ErrorCode.BAD_REQUEST, "最多上传 " + MAX_IMAGES + " 张图片");
            }
        }
        return out;
    }

    private String writeImages(List<String> urls) {
        try {
            return objectMapper.writeValueAsString(urls);
        } catch (Exception e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "图片信息保存失败");
        }
    }

    private List<String> readImages(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            List<String> urls = objectMapper.readValue(json, URLS);
            return urls == null ? List.of() : urls;
        } catch (Exception e) {
            return List.of();
        }
    }

    private FeedbackVO toVo(Feedback row) {
        return new FeedbackVO(
                row.getId(),
                row.getCustomerId(),
                row.getCustomerName(),
                row.getTitle(),
                row.getContent(),
                readImages(row.getImages()),
                row.getStatus(),
                row.getReply(),
                row.getCreatedAt(),
                row.getUpdatedAt()
        );
    }
}
