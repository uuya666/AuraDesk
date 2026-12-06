package com.example.csagent.feedback.controller;

import com.example.csagent.auth.support.LoginSession;
import com.example.csagent.common.PageResult;
import com.example.csagent.common.R;
import com.example.csagent.feedback.dto.FeedbackCreateRequest;
import com.example.csagent.feedback.dto.FeedbackHandleRequest;
import com.example.csagent.feedback.service.FeedbackService;
import com.example.csagent.feedback.vo.FeedbackImageVO;
import com.example.csagent.feedback.vo.FeedbackVO;
import com.example.csagent.oplog.support.OpLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@Tag(name = "意见反馈", description = "用户提交反馈与后台处理")
@RestController
@RequestMapping("/api/feedback")
public class FeedbackController {

    private final FeedbackService feedbackService;
    private final LoginSession loginSession;

    public FeedbackController(FeedbackService feedbackService, LoginSession loginSession) {
        this.feedbackService = feedbackService;
        this.loginSession = loginSession;
    }

    @Operation(summary = "上传反馈图片")
    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<FeedbackImageVO> upload(@RequestParam("file") MultipartFile file, HttpSession session)
            throws IOException {
        String url = feedbackService.uploadImage(
                loginSession.customerId(session),
                file.getOriginalFilename(),
                file.getContentType(),
                file.getBytes());
        return R.ok(new FeedbackImageVO(url));
    }

    @Operation(summary = "提交意见反馈")
    @PostMapping
    public R<FeedbackVO> create(@Valid @RequestBody FeedbackCreateRequest request, HttpSession session) {
        return R.ok(feedbackService.create(loginSession.customerId(session), request));
    }

    @Operation(summary = "我提交的反馈")
    @GetMapping("/mine")
    public R<PageResult<FeedbackVO>> mine(
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "pageSize", defaultValue = "10") int pageSize,
            HttpSession session) {
        return R.ok(feedbackService.mine(loginSession.customerId(session), pageNum, pageSize));
    }

    @Operation(summary = "反馈管理列表")
    @GetMapping
    public R<PageResult<FeedbackVO>> page(
            @RequestParam(name = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(name = "pageSize", defaultValue = "10") int pageSize,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "keyword", required = false) String keyword) {
        return R.ok(feedbackService.page(pageNum, pageSize, status, keyword));
    }

    @Operation(summary = "反馈详情")
    @GetMapping("/{id}")
    public R<FeedbackVO> detail(@PathVariable("id") Long id, HttpSession session) {
        return R.ok(feedbackService.detail(id, loginSession.customerId(session), true));
    }

    @Operation(summary = "处理反馈")
    @PutMapping("/{id}")
    @OpLog(module = "FEEDBACK", action = "HANDLE")
    public R<FeedbackVO> handle(@PathVariable("id") Long id,
                                @Valid @RequestBody FeedbackHandleRequest request) {
        return R.ok(feedbackService.handle(id, request));
    }

    @Operation(summary = "删除反馈")
    @DeleteMapping("/{id}")
    @OpLog(module = "FEEDBACK", action = "DELETE")
    public R<Void> delete(@PathVariable("id") Long id) {
        feedbackService.delete(id);
        return R.ok();
    }
}
